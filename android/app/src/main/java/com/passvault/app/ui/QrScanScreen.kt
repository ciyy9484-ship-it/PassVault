package com.passvault.app.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.passvault.app.App
import com.passvault.app.Screen
import com.passvault.app.data.KdbxVault
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.concurrent.Executors

/**
 * 2FA 扫码页：对准二维码 → 解析 otpauth://（或裸 Base32）→ 回填到编辑中的条目。
 * 解码用 ZXing（纯本地，不联网）。
 */
@Composable
fun QrScanScreen() {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var torch by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<androidx.camera.core.Camera?>(null) }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    // 当前这帧之前被拒绝过的码：同一个无效码只提示一次，不要每解出一帧就弹 toast
    var lastRejected by remember { mutableStateOf<String?>(null) }
    // 相机提供者是异步拿到的：用户可能在上一步返回前就退出了扫码页，拿到后不能再绑
    val active = remember { java.util.concurrent.atomic.AtomicBoolean(true) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { hasPermission = it }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    BackHandler(enabled = true) { App.screen = Screen.EDIT }

    val previewView = remember { PreviewView(ctx) }
    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val reader = remember { MultiFormatReader().apply {
        setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
    } }

    DisposableEffect(Unit) {
        onDispose {
            active.set(false)
            // 相机绑定的是 Activity 生命周期，离开扫码页不会自动解开。
            // 只关 executor 不解绑的话摄像头会一直开着（别的应用也用不了，指示灯常亮）
            runCatching { cameraProvider?.unbindAll() }
            cameraProvider = null
            camera = null
            analyzerExecutor.shutdown()
        }
    }

    fun onDecoded(raw: String) {
        // 结果回到主线程时页面可能已经切走，或同一个码连着解出好几帧：只处理第一次
        if (App.screen != Screen.QR_SCAN) return
        val secret = KdbxVault.otpauthToSecret(raw.trim())
        // 任意二维码文本不能当密钥：必须是 otpauth/steam 或合法 Base32，否则扫错码会得到错误验证码
        if (KdbxVault.isPlausibleTotpSecret(secret)) {
            // 只交给编辑页草稿，未点保存前不写真实条目
            App.pendingTotpSecret = secret.replace(" ", "")
            App.toast("已获取 2FA 密钥")
            App.screen = Screen.EDIT
        } else if (raw != lastRejected) {
            // 无效的码留在扫码页继续扫，不把用户踢回编辑页
            lastRejected = raw
            App.toast("不是有效的 2FA 二维码")
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Black),
    ) {
        if (hasPermission) {
            AndroidView(
                factory = {
                    previewView.apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            LaunchedEffect(Unit) {
                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                providerFuture.addListener({
                    try {
                        val provider = providerFuture.get()
                        if (!active.get()) return@addListener
                        val preview = Preview.Builder().build().also {
                            it.setSurfaceProvider(previewView.surfaceProvider)
                        }
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                        analysis.setAnalyzer(analyzerExecutor) { proxy ->
                            val text = decodeFrame(reader, proxy)
                            proxy.close()
                            if (text != null) {
                                ContextCompat.getMainExecutor(ctx).execute { onDecoded(text) }
                            }
                        }
                        provider.unbindAll()
                        camera = provider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            analysis,
                        )
                        cameraProvider = provider
                    } catch (_: Exception) {
                        App.toast("相机启动失败")
                    }
                }, ContextCompat.getMainExecutor(ctx))
            }
            // 取景框
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(250.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(androidx.compose.ui.graphics.Color.Transparent),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Card(modifier = Modifier.padding(horizontal = 30.dp)) {
                    Text(
                        "对准 2FA 二维码\n（Bitwarden / Google Authenticator 导出的 otpauth 码均可）",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            // 顶部操作
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 40.dp, start = 10.dp),
            ) {
                IconButton(onClick = { App.screen = Screen.EDIT }) { Text("←", fontSize = 20.sp, color = androidx.compose.ui.graphics.Color.White) }
            }
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 40.dp, end = 10.dp),
            ) {
                IconButton(onClick = {
                    torch = !torch
                    camera?.cameraControl?.enableTorch(torch)
                }) { Text(if (torch) "🔆" else "🔅", fontSize = 18.sp) }
            }
        } else {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("📷", fontSize = 40.sp)
                Text(
                    "需要相机权限才能扫码",
                    fontSize = 14.sp,
                    color = androidx.compose.ui.graphics.Color.White,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Card(modifier = Modifier.padding(top = 16.dp)) {
                    Text(
                        "授予权限",
                        fontSize = 14.sp,
                        modifier = Modifier
                            .padding(14.dp)
                            .clickable { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    )
                }
            }
        }
    }
}

/** YUV 帧 → ZXing 解码（只找 QR） */
private fun decodeFrame(reader: MultiFormatReader, proxy: ImageProxy): String? {
    return try {
        val plane = proxy.planes[0]
        val buffer = plane.buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val source = PlanarYUVLuminanceSource(
            bytes,
            plane.rowStride,
            proxy.height,
            0,
            0,
            proxy.width,
            proxy.height,
            false,
        )
        val result = reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
        val text = result.text
        reader.reset()
        text
    } catch (_: Exception) {
        try { reader.reset() } catch (_: Exception) {}
        null
    }
}

package com.passvault.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.passvault.app.App
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 随机密码生成器底部弹层（照「账号本子」）：
 * 标题 + 刷新、绿色密码、长度滑杆、五项开关、底部「复制并填入」。
 *
 * onUse 为空时（密码页入口，没有待填字段）按钮显示「复制」。
 */
@Composable
fun PasswordGeneratorSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    onUse: ((String) -> Unit)? = null,
) {
    if (!show) return

    var len by remember { mutableIntStateOf(16) }
    var upper by remember { mutableStateOf(true) }
    var lower by remember { mutableStateOf(true) }
    var digits by remember { mutableStateOf(true) }
    var symbols by remember { mutableStateOf(false) }
    var confusable by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf(PwGen.gen(16, PwGen.Opt())) }

    var shown by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    fun close() {
        if (!closing) {
            closing = true
            shown = false
        }
    }
    LaunchedEffect(closing) {
        if (closing) {
            delay(240)
            onDismiss()
        }
    }
    BackHandler(enabled = !closing) { close() }

    fun regen(
        length: Int = len,
        u: Boolean = upper,
        l: Boolean = lower,
        d: Boolean = digits,
        s: Boolean = symbols,
        c: Boolean = confusable,
    ) {
        current = PwGen.gen(length, PwGen.Opt(u, l, d, s, c))
    }

    val context = androidx.compose.ui.platform.LocalContext.current

    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = shown,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.matchParentSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000))
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                    ) { close() },
            )
        }

        AnimatedVisibility(
            visible = shown,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .background(MiuixTheme.colorScheme.surface)
                    .navigationBarsPadding(),
            ) {
                // 标题 + 刷新
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    Text(
                        "随机密码生成器",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.align(Alignment.Center),
                    )
                    Text(
                        "刷新",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() },
                            ) { regen() }
                            .padding(vertical = 4.dp),
                    )
                }

                // 生成的密码
                Text(
                    current,
                    fontSize = 22.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.5.sp,
                    textAlign = TextAlign.Center,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                )

                DividerLine()

                // 长度
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "长度：$len",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Slider(
                        value = len.toFloat(),
                        onValueChange = { v ->
                            len = v.roundToInt().coerceIn(6, 64)
                            regen(length = len)
                        },
                        valueRange = 6f..64f,
                        steps = 57,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 14.dp),
                    )
                }

                DividerLine()

                // 字符集开关
                Column(Modifier.padding(horizontal = 20.dp, vertical = 2.dp)) {
                    SuperSwitch(
                        title = "大写字母（A → Z）",
                        checked = upper,
                        onCheckedChange = { v ->
                            if (!v && !(lower || digits || symbols)) {
                                App.toast("至少保留一种字符")
                            } else {
                                upper = v
                                regen(u = v)
                            }
                        },
                    )
                    SuperSwitch(
                        title = "小写字母（a → z）",
                        checked = lower,
                        onCheckedChange = { v ->
                            if (!v && !(upper || digits || symbols)) {
                                App.toast("至少保留一种字符")
                            } else {
                                lower = v
                                regen(l = v)
                            }
                        },
                    )
                    SuperSwitch(
                        title = "常用数字（2 → 9）",
                        checked = digits,
                        onCheckedChange = { v ->
                            if (!v && !(upper || lower || symbols)) {
                                App.toast("至少保留一种字符")
                            } else {
                                digits = v
                                regen(d = v)
                            }
                        },
                    )
                    SuperSwitch(
                        title = "特殊符号（\$%&^*()[]@#_!）",
                        checked = symbols,
                        onCheckedChange = { v ->
                            if (!v && !(upper || lower || digits)) {
                                App.toast("至少保留一种字符")
                            } else {
                                symbols = v
                                regen(s = v)
                            }
                        },
                    )
                    SuperSwitch(
                        title = "易混字符（10iollOL）",
                        checked = confusable,
                        onCheckedChange = { v ->
                            confusable = v
                            regen(c = v)
                        },
                    )
                }

                Button(
                    onClick = {
                        copySensitive(context, current)
                        App.toast(if (onUse != null) "已复制并填入" else "已复制")
                        onUse?.invoke(current)
                        close()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(if (onUse != null) "复制并填入" else "复制", fontSize = 16.sp)
                }
            }
        }
    }
}

@Composable
private fun DividerLine() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .height(0.5.dp)
            .background(MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.16f)),
    )
}

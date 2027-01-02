import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.compose")
}

/** 发布签名参数：优先读 Gradle 属性（~/.gradle/gradle.properties 或 -P），其次读环境变量 */
fun signingValue(name: String): String? =
    (providers.gradleProperty(name).orNull ?: providers.environmentVariable(name).orNull)?.takeIf { it.isNotBlank() }

android {
    namespace = "com.passvault.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.passvault.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 180
        versionName = "1.17.102"
    }

    signingConfigs {
        // 发布签名：密钥库路径 / 密码 / 别名由 signingValue 提供（CI 上来自仓库 Secrets）。
        // 四项都没配置时 release 退回 debug 签名，方便本机自测；只配了一部分直接报错，不能悄悄退回——
        // 签名一变，用户就必须卸载重装。
        val required = listOf(
            "PV_KEYSTORE_FILE" to signingValue("PV_KEYSTORE_FILE"),
            "PV_KEYSTORE_PASSWORD" to signingValue("PV_KEYSTORE_PASSWORD"),
            "PV_KEY_ALIAS" to signingValue("PV_KEY_ALIAS"),
            "PV_KEY_PASSWORD" to signingValue("PV_KEY_PASSWORD"),
        )
        if (required.any { it.second != null }) {
            val missing = required.filter { it.second == null }.map { it.first }
            if (missing.isNotEmpty()) {
                throw GradleException("发布签名配置不完整，缺少：${missing.joinToString()}；不用发布签名就四项全部不配（退回 debug 签名）")
            }
            val keystorePath = required[0].second!!
            if (!file(keystorePath).isFile) throw GradleException("发布密钥库不存在：$keystorePath")
            create("release") {
                storeFile = file(keystorePath)
                storePassword = required[1].second
                storeType = "PKCS12"
                keyAlias = required[2].second
                keyPassword = required[3].second
                // v3 签名给以后留轮换密钥的余地（钥匙泄露后换钥匙也能覆盖安装）；v2 照常带上
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // 没有发布密钥时退回 debug 签名：只是本机自测包，不能覆盖安装正式包
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    testOptions {
        // App 单例在类初始化时读 SystemClock：JVM 单测里返回 0 而不是抛 not-mocked
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(compose.foundation)
    implementation(compose.ui)
    implementation(compose.runtime)
    implementation("sh.calvin.reorderable:reorderable:3.1.0")

    implementation("top.yukonga.miuix.kmp:miuix-android:0.8.8")

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.12.0")
    implementation("androidx.autofill:autofill:1.1.0")

    implementation("androidx.fragment:fragment-ktx:1.8.6")
    implementation("androidx.biometric:biometric:1.1.0")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // KDBX（KeePass）读写：WebDAV 同步文件与多格式导入导出
    implementation("app.keemobile:kotpass:0.13.0")
    implementation("com.squareup.okio:okio:3.15.0")

    // 2FA 扫码：CameraX 预览 + ZXing 本地解码
    implementation("androidx.camera:camera-core:1.3.4")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("com.google.zxing:core:3.5.3")

    // 单元测试：BwCrypto 向量对拍 + Bitwarden 拉取流程（MockWebServer）
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}

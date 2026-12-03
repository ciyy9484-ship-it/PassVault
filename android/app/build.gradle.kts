import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.compose")
}

android {
    namespace = "com.passvault.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.passvault.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 31
        versionName = "1.7.13"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // 自用包：直接用 debug 签名，装完即用；正式发布请换成自己的签名
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }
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

    // 通行密钥：Credential Manager 的提供方（PasskeyProviderService / PublicKeyCredentialEntry）
    implementation("androidx.credentials:credentials:1.6.0")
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

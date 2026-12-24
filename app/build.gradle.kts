plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("signing/breezy-test.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    namespace = "app.breezy.test"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.breezy.test"
        minSdk = 26
        // 34 for this sideloaded test: newer targets change how apps control DND
        targetSdk = 34
        ndk { abiFilters += "arm64-v8a" }
        versionCode = 26
        versionName = "0.26"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    // Downloaded by the build workflow
    implementation(files("libs/sherpa-onnx.aar"))
    implementation("com.google.mediapipe:tasks-genai:0.10.24")
}

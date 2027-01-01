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
    // The Play upload key. It lives in GitHub secrets, never in the code.
    val uploadKey = System.getenv("UPLOAD_KEYSTORE")
    if (uploadKey != null) signingConfigs.create("upload") {
        storeFile = file(uploadKey)
        storePassword = System.getenv("UPLOAD_PASSWORD")
        keyAlias = "upload"
        keyPassword = System.getenv("UPLOAD_PASSWORD")
    }
    buildTypes {
        getByName("release") { signingConfig = signingConfigs.findByName("upload") }
    }
    namespace = "app.breezy.test"
    compileSdk = 36
    defaultConfig {
        applicationId = "app.breezy.test"
        minSdk = 26
        targetSdk = 36
        ndk { abiFilters += "arm64-v8a" }
        versionCode = 52
        versionName = "0.52"
    }
    // Two builds of the same app. Standard has no accessibility service, so Play Protect lets it install.
    flavorDimensions += "hands"
    productFlavors {
        create("standard") {
            dimension = "hands"
            resValue("bool", "app_control", "false")
            resValue("string", "app_name", "Breezy Assistant")
        }
        create("full") {
            dimension = "hands"
            // Its own ID, so it can sit next to the standard app
            applicationIdSuffix = ".lab"
            resValue("bool", "app_control", "true")
            resValue("string", "app_name", "Breezy Assistant Canary")
        }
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
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    // QR scanning (Apache 2.0), only in the normal app
    "standardImplementation"("com.journeyapps:zxing-android-embedded:4.3.0")
    // The scanner needs this and does not bring it along; without it, opening the camera crashed
    "standardImplementation"("androidx.core:core:1.13.1")
}

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "ir.fanavaran.payamyar"
    compileSdk = 34

    defaultConfig {
        applicationId = "ir.fanavaran.payamyar"
        minSdk = 26
        targetSdk = 34
        versionCode = 4
        versionName = "0.4-test"
    }

    // کلید امضای ثابت، تا نسخه‌های بعدی روی نسخه قبلی نصب شوند و اطلاعات پاک نشود
    signingConfigs {
        getByName("debug") {
            storeFile = file("keystore/payamyar.jks")
            storePassword = "payamyar-local"
            keyAlias = "payamyar"
            keyPassword = "payamyar-local"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

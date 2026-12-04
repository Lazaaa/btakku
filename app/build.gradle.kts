plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "hu.sajat.btakku"
    compileSdk = 34

    defaultConfig {
        applicationId = "hu.sajat.btakku"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "1.1"
    }

    // Állandó aláírókulcs: így az új verziók a régire telepíthetők
    signingConfigs {
        create("sajat") {
            storeFile = file("btakku.keystore")
            storePassword = "btakku123"
            keyAlias = "btakku"
            keyPassword = "btakku123"
        }
    }

    buildTypes {
        debug { signingConfig = signingConfigs.getByName("sajat") }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("sajat")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

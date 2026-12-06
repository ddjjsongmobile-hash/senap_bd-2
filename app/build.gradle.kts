plugins {
    id("com.android.application")
}

android {
    namespace = "bd.senap.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "bd.senap.app"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

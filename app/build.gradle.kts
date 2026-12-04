plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.twsvn.satools"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.twsvn.satools"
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

    kotlinOptions {
        jvmTarget = "17"
    }

    androidResources {
        noCompress += listOf("mp3", "mp4", "ttf", "png", "jpg", "txt", "html")
    }
}

dependencies {
    implementation("androidx.webkit:webkit:1.11.0")
}

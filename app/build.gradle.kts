plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val hasPrivateSigningKey = file("release-key.jks").exists() &&
    !System.getenv("ANDROID_KEYSTORE_PASSWORD").isNullOrBlank() &&
    !System.getenv("ANDROID_KEY_ALIAS").isNullOrBlank() &&
    !System.getenv("ANDROID_KEY_PASSWORD").isNullOrBlank()

android {
    namespace = "com.yohanan.fastpairwidget"
    compileSdk = 35
    buildFeatures { buildConfig = true }
    defaultConfig {
        applicationId = "com.yohanan.fastpairwidget"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "1.2"
    }
    if (hasPrivateSigningKey) {
        signingConfigs {
            create("privateRelease") {
                storeFile = file("release-key.jks")
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        debug {
            if (hasPrivateSigningKey) signingConfig = signingConfigs.getByName("privateRelease")
        }
        release {
            isMinifyEnabled = false
            if (hasPrivateSigningKey) signingConfig = signingConfigs.getByName("privateRelease")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
}

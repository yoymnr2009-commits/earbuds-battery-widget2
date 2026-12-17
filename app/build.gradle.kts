plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.yohanan.fastpairwidget"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.yohanan.fastpairwidget"
        minSdk = 26
        targetSdk = 35
        versionCode = 6
        versionName = "1.5"
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".diagnostic"
            versionNameSuffix = "-diagnostic"
        }
        release { isMinifyEnabled = false }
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

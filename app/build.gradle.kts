plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "dev.rahul.glasskeyboard"
    compileSdk = 35
    defaultConfig {
        applicationId = "dev.rahul.glasskeyboard"
        minSdk = 26
        targetSdk = 35
        versionCode = 11
        versionName = "1.2.0"
    }
    buildTypes {
        release { isMinifyEnabled = true; isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt")) }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
// No dependencies: only the Android framework and Kotlin.

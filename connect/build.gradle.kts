plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "kr.chae.connect"
    compileSdk = 35
    defaultConfig {
        applicationId = "kr.chae.connect"
        minSdk = 31
        targetSdk = 35
        versionCode = 10
        versionName = "1.0.0"
    }
}

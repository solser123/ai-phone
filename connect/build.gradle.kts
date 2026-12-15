plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
kotlin { jvmToolchain(17) }
android {
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    namespace = "kr.chae.connect"
    compileSdk = 35
    defaultConfig {
        applicationId = "kr.chae.connect.lab"
        minSdk = 31
        targetSdk = 35
        versionCode = 15
        versionName = "1.5.0"
    }
}

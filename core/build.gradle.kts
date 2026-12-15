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
    namespace = "kr.chae.korean"
    compileSdk = 35
    defaultConfig {
        applicationId = "kr.chae.korean.lab"
        minSdk = 31
        targetSdk = 35
        versionCode = 16
        versionName = "1.6.0"
    }
}
dependencies { implementation("com.google.ai.edge.litertlm:litertlm-android:0.16.1") }
dependencies { implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0") }

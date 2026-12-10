
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.akbar.blackmidiplayer"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.akbar.blackmidiplayer"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "5.0"
    }
}

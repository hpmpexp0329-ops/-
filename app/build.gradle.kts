plugins {
    id("com.android.application")
}

android {
    namespace = "com.chunsik.snowguide"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.chunsik.snowguide"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
}

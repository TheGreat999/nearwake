plugins {
    id("com.android.application")
}

android {
    namespace = "dev.thegreat.nearwake"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.thegreat.nearwake"
        minSdk = 33
        targetSdk = 37
        versionCode = 1
        versionName = "0.1"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

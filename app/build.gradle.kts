// SPDX-License-Identifier: GPL-3.0-or-later
plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
}

android {
    namespace = "org.freeelite.app"
    compileSdk = 34
    defaultConfig {
        applicationId = "org.freeelite.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 3
        versionName = "0.0.3"
    }
    signingConfigs {
        // Shared debug key, so a newer CI build installs over an older one and keeps projects.
        // It is public and must never sign a release.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    sourceSets["main"].assets.srcDir("../preset-spec/examples")
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":core-engine"))
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
}

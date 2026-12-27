// SPDX-License-Identifier: GPL-3.0-or-later
plugins {
    id("com.android.library")
    kotlin("android")
}

android {
    namespace = "org.freeelite.engine"
    compileSdk = 34
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // contributor shaders are packaged straight from the top-level folder
    sourceSets["main"].assets.srcDir("../shaders")
}

kotlin { jvmToolchain(17) }

dependencies {
    api(project(":core-model"))
}

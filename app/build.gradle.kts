// SPDX-License-Identifier: GPL-3.0-or-later
plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
}

val syncRepoAssets by tasks.registering(Sync::class) {
    from(rootProject.layout.projectDirectory.dir("shaders")) {
        into("shaders")
    }
    from(rootProject.layout.projectDirectory.dir("preset-spec/examples")) {
        into("examples")
    }
    into(layout.buildDirectory.dir("generated/repoAssets"))
}

tasks.matching {
    (it.name.startsWith("merge") || it.name.startsWith("generate")) && it.name.endsWith("Assets")
}.configureEach {
    dependsOn(syncRepoAssets)
}

android {
    namespace = "org.freeelite.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "org.freeelite.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-alpha"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/repoAssets"))

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(project(":core-model"))
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation(kotlin("test"))
}

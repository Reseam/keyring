// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

plugins {
    alias(libs.plugins.android.application)
}

val keyringVersion = providers.gradleProperty("keyringVersion").get().removePrefix("v")

android {
    namespace = "app.reseam.keyring"
    compileSdk {
        version = release(libs.versions.android.compileSdk.get().toInt()) { minorApiLevel = 0 }
    }

    defaultConfig {
        applicationId = "app.reseam.keyring"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = keyringVersion.split('.').map(String::toInt).let { (major, minor, patch) -> major * 10_000 + minor * 100 + patch }
        versionName = keyringVersion
    }
    dependenciesInfo {
        includeInApk = false
    }
    packaging {
        resources.excludes += setOf("/META-INF/**", "/kotlin/**", "DebugProbesKt.bin", "kotlin-tooling-metadata.json")
    }
    val keystore = providers.environmentVariable("RESEAM_KEYSTORE").orNull
    if (keystore != null) {
        signingConfigs.create("release") {
            storeFile = file(keystore)
            storePassword = providers.environmentVariable("RESEAM_KEYSTORE_PASSWORD").get()
            keyAlias = providers.environmentVariable("RESEAM_KEY_ALIAS").get()
            keyPassword = providers.environmentVariable("RESEAM_KEY_PASSWORD").get()
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }
}

val stageRelease by tasks.registering(Copy::class) {
    dependsOn("assembleRelease")
    from(layout.buildDirectory.file("outputs/apk/release/app-release.apk"))
    rename { "reseam-keyring.apk" }
    into(layout.buildDirectory.dir("release"))
}

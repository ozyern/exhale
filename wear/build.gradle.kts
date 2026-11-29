import java.util.Properties

// Exhale for Wear OS: now playing, controls and lyrics on the watch, for the song playing on the
// phone (or the PC it is linked to), and the watch as a speaker the phone streams to. It talks to the phone over the Wear OS Data Layer, so it pairs with the phone's GMS build.
// The Data Layer only connects apps with the same application id and signing key as the phone app.

val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use(::load)
}
val versionProps = Properties().apply {
    load(rootProject.file("version.properties").inputStream())
}
val appVersionMajor = versionProps.getProperty("VERSION_MAJOR").toInt()
val appVersionMinor = versionProps.getProperty("VERSION_MINOR").toInt()
val appVersionPatch = versionProps.getProperty("VERSION_PATCH").toInt()

plugins {
    id("com.android.application")
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.ozyern.exhale.wear"
    compileSdk = 37

    defaultConfig {
        // The phone app's id: the Data Layer pairs the two by package name and signature.
        applicationId = "com.ozyern.exhale"
        minSdk = 30
        targetSdk = 36
        versionCode = appVersionMajor * 10_000 + appVersionMinor * 100 + appVersionPatch
        versionName = "$appVersionMajor.$appVersionMinor.$appVersionPatch"
    }

    signingConfigs {
        create("release") {
            // The phone app's release key, from the same environment it reads (see app/build.gradle.kts).
            storeFile = rootProject.file("app/keystore/release.keystore")
            storePassword = localProperties.getProperty("STORE_PASSWORD") ?: System.getenv("STORE_PASSWORD")
            keyAlias = localProperties.getProperty("KEY_ALIAS") ?: System.getenv("KEY_ALIAS")
            keyPassword = localProperties.getProperty("KEY_PASSWORD") ?: System.getenv("KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (rootProject.file("app/keystore/release.keystore").exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            // Matches the phone's debug build, so the two find each other when run from source.
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    kotlin {
        jvmToolchain(21)
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":wear-link"))
    implementation(libs.activity)
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.wear.compose.foundation)
    implementation(libs.play.services.wearable)
    implementation(libs.coroutines.play.services)
    implementation(libs.kotlinx.coroutines.core)
    // The watch as the speaker: a player reading from the phone, in a session so it plays on
    // with the screen off.
    implementation(libs.media3)
    implementation(libs.media3.session)
}

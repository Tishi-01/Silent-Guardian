plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.svt.testapplication"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.svt.testapplication"
        minSdk = 24
        targetSdk = 34
        versionCode = 2
        versionName = "1.1.0"
    }

    // --- Release signing (point to your existing keystore) ---
    signingConfigs {
        create("release") {
            // Path to the keystore you created earlier:
            storeFile = file("keystore/release-key.jks")

            // ⚠️ Replace with your actual passwords (or read from ~/.gradle/gradle.properties)
            storePassword = "Apekshu232"
            keyAlias = "release_key"
            keyPassword = "Apekshu232"

            enableV1Signing = true   // legacy installers
            enableV2Signing = true   // Android 7+
        }
    }

    buildTypes {
        getByName("debug") {
            // auto-signed with Android debug keystore; don't distribute debug
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    // Optional (if you’re using ViewBinding in layouts)
    buildFeatures { viewBinding = true }

    // Toolchains (Java 17 is standard for recent AGP)
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("com.google.android.gms:play-services-location:21.3.0")
}
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.svt.testapplication"   // ← must match your package
    compileSdk = 34

    defaultConfig {
        applicationId = "com.svt.testapplication"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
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
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")

    // Location for GPS
    implementation("com.google.android.gms:play-services-location:21.0.1")
}

android {
    signingConfigs {
        create("release") {
            storeFile = file(project.findProperty("MYAPP_KEYSTORE") as String)
            storePassword = project.findProperty("MYAPP_KEYSTORE_PASSWORD") as String
            keyAlias = project.findProperty("MYAPP_KEY_ALIAS") as String
            keyPassword = project.findProperty("MYAPP_KEY_PASSWORD") as String
            storeType = project.findProperty("MYAPP_KEYSTORE_TYPE") as String // PKCS12
        }
    }
    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            isShrinkResources = false
        }
        // debug stays as-is
    }
}
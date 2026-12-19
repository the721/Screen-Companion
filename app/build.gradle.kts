plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.screencompanions.app"
    compileSdk = 35

    val ciRunNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()
    val permanentKeystoreFile = file("signing-key.jks")
    val hasPermanentKeystore = permanentKeystoreFile.exists()

    defaultConfig {
        applicationId = "com.screencompanions.app"
        minSdk = 29
        targetSdk = 35
        versionCode = (ciRunNumber ?: 1) + 40
        versionName = if (ciRunNumber != null) "4.0.$ciRunNumber" else "4.0.0"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    androidResources {
        noCompress += listOf("glb", "ktx")
    }

    signingConfigs {
        if (hasPermanentKeystore) {
            val storePass = System.getenv("SIGNING_STORE_PASSWORD")
                ?.takeIf { it.isNotBlank() } ?: "companionsKey2026"
            val aliasName = System.getenv("SIGNING_KEY_ALIAS")
                ?.takeIf { it.isNotBlank() } ?: "companions"
            val keyPass = System.getenv("SIGNING_KEY_PASSWORD")
                ?.takeIf { it.isNotBlank() } ?: storePass

            create("permanent") {
                storeFile = permanentKeystoreFile
                storePassword = storePass
                keyAlias = aliasName
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            if (hasPermanentKeystore) {
                signingConfig = signingConfigs.getByName("permanent")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasPermanentKeystore) {
                signingConfigs.getByName("permanent")
            } else {
                signingConfigs.getByName("debug")
            }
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
        buildConfig = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Google Filament 1.70.0 real-time 3D PBR + glTF 2.0 runtime (compileSdk 35 compatible!)
    implementation("com.google.android.filament:filament-android:1.70.0")
    implementation("com.google.android.filament:gltfio-android:1.70.0")
    implementation("com.google.android.filament:filament-utils-android:1.70.0")
}

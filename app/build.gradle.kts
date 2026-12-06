plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// CI passes the keystore in; without it the release build falls back to the debug key.
val keystore: String? = System.getenv("DIECUT_KEYSTORE")

android {
    namespace = "app.diecut"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.diecut"
        minSdk = 31
        targetSdk = 36
        // Each CI run installs over the last one: the run number only goes up.
        // If the numbering ever starts again (a renamed workflow, a new repo),
        // DIECUT_VERSION_OFFSET (a repository variable) keeps the code above the last.
        val run = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = (System.getenv("DIECUT_VERSION_OFFSET")?.toIntOrNull() ?: 0) + run
        // A v* tag names its release ("v1.2.0" is 1.2.0); other builds say which run they are.
        val tag = System.getenv("GITHUB_REF_NAME")?.takeIf { System.getenv("GITHUB_REF_TYPE") == "tag" && it.startsWith("v") }
        versionName = tag?.removePrefix("v") ?: "1.0.0-dev.$run"
    }

    signingConfigs {
        create("release") {
            if (keystore != null) {
                storeFile = file(keystore)
                storeType = "pkcs12"
                storePassword = System.getenv("DIECUT_KEYSTORE_PASSWORD")
                keyAlias = "diecut"
                keyPassword = System.getenv("DIECUT_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        // For debugging on the phone: readable stack traces. Same app id and, in CI, the same
        // permanent key as the release, so whichever build is installed updates in place.
        debug {
            manifestPlaceholders["appLabel"] = "Diecut"
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
        }
        release {
            manifestPlaceholders["appLabel"] = "Diecut"
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (keystore != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        jvmToolchain(17)
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2025.06.00")
    implementation(bom)
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    testImplementation("junit:junit:4.13.2")
}

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Signing comes from the environment so the key never sits in the repository. Without it, builds are
// signed with the machine's own debug key and cannot update an app signed with the real one.
val keystorePath: String? = System.getenv("TVCOMP_KEYSTORE")

// -PtestBuild gives the app its own id and name, so it installs next to the real one.
val testBuild = providers.gradleProperty("testBuild").isPresent

android {
    namespace = "com.example.tvremote"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.example.tvremote"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "0.1.3"
        // The Remote Desktop engine is 32-bit ARM only. Without this, small 64-bit library files make
        // a 64-bit TV install the app in 64-bit mode, where the engine can never load.
        ndk { abiFilters += "armeabi-v7a" }
        if (testBuild) applicationIdSuffix = ".test"
        manifestPlaceholders["appLabel"] = if (testBuild) "TVComp Test" else "TVComp"
    }
    signingConfigs {
        if (keystorePath != null) {
            create("tvcomp") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("TVCOMP_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("TVCOMP_KEY_ALIAS")
                keyPassword = System.getenv("TVCOMP_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        // Ship this one: unlike a debug build, other tools cannot attach to it or read its data over adb.
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("tvcomp") ?: signingConfigs.getByName("debug")
        }
    }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation(platform("androidx.compose:compose-bom:2025.01.00"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    debugImplementation("androidx.compose.ui:ui-tooling")
}

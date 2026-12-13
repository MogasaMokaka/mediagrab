import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.chaquopy)
}

// Host Python used by Chaquopy at build time. It must be Python 3.13 (same as the app).
// Set it in local.properties (not committed):  chaquopy.buildPython=C:/path/to/python.exe
// or with the environment variable CHAQUOPY_BUILD_PYTHON. Otherwise Chaquopy searches PATH / py launcher.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val hostPython: String? = localProps.getProperty("chaquopy.buildPython")
    ?: System.getenv("CHAQUOPY_BUILD_PYTHON")

android {
    namespace = "com.mediagrab.app"
    // Latest stable platform at the time of writing: Android 37.2 (API 37, minor 2).
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.mediagrab.app"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

chaquopy {
    defaultConfig {
        version = "3.13"
        if (hostPython != null) buildPython(hostPython)
        pip {
            install("yt-dlp")
            install("gallery-dl")
            // Optional yt-dlp extras; results are recorded in docs/ENGINE_NOTES.md.
            install("brotli")
            install("pycryptodomex")
            install("mutagen")
            install("websockets")
            install("yt-dlp-ejs")
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
}

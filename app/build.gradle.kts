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
// Release signing. The keystore lives outside the repository and is never committed.
val keysDir = File(System.getenv("MEDIAGRAB_KEYS") ?: "${System.getProperty("user.home")}/mediagrab-keys")
val keyProps = Properties().apply {
    val f = File(keysDir, "keystore.properties")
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
        versionCode = 5
        versionName = "0.3.2"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        if (keyProps.containsKey("storeFile")) {
            create("release") {
                storeFile = File(keysDir, keyProps.getProperty("storeFile"))
                storePassword = keyProps.getProperty("storePassword")
                keyAlias = keyProps.getProperty("keyAlias")
                keyPassword = keyProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug" // installs beside the signed app instead of replacing it
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        jniLibs {
            // Sets extractNativeLibs=true: libqjs.so is a program and must exist as a real file to be run.
            useLegacyPackaging = true
            keepDebugSymbols += "**/libqjs.so" // already stripped; keep the recorded SHA-256 valid
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

chaquopy {
    defaultConfig {
        version = "3.13"
        if (hostPython != null) buildPython(hostPython)
        pip {
            // Pinned so a rebuild never changes the engine by surprise.
            install("yt-dlp==2026.12.12")
            install("yt-dlp-ejs==0.9.0")
            install("requests==2.34.2")
            install("certifi==2026.11.20")
            install("urllib3==2.8.0")
            install("idna==3.22")
            install("charset-normalizer==3.5.3")
            // Optional yt-dlp extras; results are recorded in docs/ENGINE_NOTES.md.
            install("brotli==1.1.0")
            install("pycryptodomex==3.21.0")
            install("mutagen==1.48.1")
            install("websockets==17.4")
            // gallery-dl (GPL-2.0-only) must not be bundled: engine_loader.py fetches it on the device.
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

// Runs the Python unit tests on the computer as part of "gradlew test".
val pythonTest by tasks.registering(Exec::class) {
    group = "verification"
    description = "Runs the engine's Python unit tests"
    workingDir = file("src/test/python")
    environment("PYTHONPATH", file("src/main/python").absolutePath)
    environment("PYTHONDONTWRITEBYTECODE", "1")
    commandLine(hostPython ?: "python", "-m", "unittest")
}
tasks.matching { it.name == "test" }.configureEach { dependsOn(pythonTest) }

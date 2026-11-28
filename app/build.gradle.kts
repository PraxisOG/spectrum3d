import java.util.Properties

plugins {
    id("com.android.application")
}

// Release signing is configured from an untracked file so no keystore or password ever reaches
// the repo. Create keystore.properties (gitignored) next to settings.gradle.kts with:
//
//   storeFile=/absolute/path/to/spectrum3d-release.jks
//   storePassword=...
//   keyAlias=spectrum3d
//   keyPassword=...
//
// Without it, assembleRelease still builds; it just produces an unsigned APK, which is the right
// behaviour for CI and for anyone cloning this repo.
val keystoreProperties = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val hasReleaseKeystore = keystoreProperties.getProperty("storeFile")?.let { File(it).exists() } == true

android {
    namespace = "org.praxisog.spectrum3d"
    compileSdk = 37

    defaultConfig {
        applicationId = "org.praxisog.spectrum3d"
        // Camera photos go through MediaStore and photo picking through the Storage Access
        // Framework, both of which are permission-free from API 29 up. Nothing lower is
        // installed in this household, so there is no reason to carry the legacy code.
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = File(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = if (hasReleaseKeystore) signingConfigs.getByName("release") else null
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = false
    }

    testOptions {
        unitTests.isIncludeAndroidResources = false
        unitTests.all {
            it.testLogging {
                events("passed", "failed", "skipped")
            }
        }
    }

    lint {
        // Lint suggests folding mipmap-anydpi-v26 into mipmap-anydpi now that minSdk is 29. Tried it:
        // the build then failed to find @mipmap/ic_launcher at all, and the adaptive icon needs that
        // qualifier anyway to keep old devices from loading adaptive-icon XML. The suggestion is
        // harmless to decline, so it is declined here in the open rather than left as a warning that
        // reads like an oversight.
        disable += "ObsoleteSdkInt"
    }
}

// No AndroidX, no Compose, no third-party libraries in the app itself: the whole UI is framework
// APIs plus one custom View. That keeps the APK small, the build fast, and there is nothing to rot.
// JUnit is test-only, so it never reaches the device.
dependencies {
    testImplementation("junit:junit:4.13.2")
}

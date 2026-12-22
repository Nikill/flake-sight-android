import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Secrets kept out of the repository, in local.properties: the Maps key and the upload key.
val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

// A secret from local.properties on a developer's machine, or from the environment in the Play upload workflow.
fun secret(name: String): String? = localProperties.getProperty(name) ?: System.getenv(name)?.takeIf { it.isNotEmpty() }

android {
    namespace = "com.tanukee.flakesight"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // Permanent once the app is on Google Play.
        applicationId = "com.tanukee.flakesight"
        minSdk = 29
        targetSdk = 36
        versionCode = 2
        versionName = "1.7"

        // `MAPS_API_KEY=...` in local.properties. Without it the build still works and the map has no tiles.
        manifestPlaceholders["MAPS_API_KEY"] = secret("MAPS_API_KEY") ?: ""

        // The Play upload workflow passes `VERSION_CODE` so every upload gets a higher one than the last.
        System.getenv("VERSION_CODE")?.takeIf { it.isNotEmpty() }?.let { versionCode = it.toInt() }
    }

    // The upload key Google Play checks; Play then signs the app with its own key.
    // `UPLOAD_STORE_FILE`, `UPLOAD_STORE_PASSWORD`, `UPLOAD_KEY_ALIAS` and `UPLOAD_KEY_PASSWORD` in
    // local.properties (or the environment, in the Play upload workflow). Without them the release build is left
    // unsigned.
    val uploadStoreFile = secret("UPLOAD_STORE_FILE")
    signingConfigs {
        if (uploadStoreFile != null) {
            create("upload") {
                storeFile = file(uploadStoreFile)
                storePassword = secret("UPLOAD_STORE_PASSWORD")
                keyAlias = secret("UPLOAD_KEY_ALIAS")
                keyPassword = secret("UPLOAD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("upload")
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // The native libraries' symbols go into the bundle, so Play Console can read native crashes and ANRs
            // (the libraries come from dependencies such as Maps). The R8 mapping file is included on its own.
            ndk { debugSymbolLevel = "SYMBOL_TABLE" }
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

dependencies {
    implementation(project(":core"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.window)
    implementation(libs.maps.compose)
    implementation(libs.maps3d)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

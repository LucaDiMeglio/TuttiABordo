import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// La chiave Maps viene letta da local.properties (mai versionato).
// Se assente, si usa un placeholder: la build non si blocca e la mappa mostrerà
// semplicemente riquadri grigi finché la chiave non viene configurata.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}
val mapsApiKey: String = localProperties.getProperty("MAPS_API_KEY", "").trim()
val mapsKeyConfigured = mapsApiKey.isNotEmpty()
val apiBaseUrl: String = localProperties.getProperty("API_BASE_URL", "").trim().trimEnd('/')
val remoteBackendEnabled = apiBaseUrl.isNotEmpty()

android {
    namespace = "com.example.tuttiabordo"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.tuttiabordo"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        manifestPlaceholders["MAPS_API_KEY"] =
            if (mapsKeyConfigured) mapsApiKey else "MISSING_MAPS_API_KEY"
        buildConfigField("boolean", "MAPS_KEY_CONFIGURED", mapsKeyConfigured.toString())
        val escapedMapsKey = mapsApiKey.replace("\\", "\\\\").replace("\"", "\\\"")
        buildConfigField("String", "MAPS_API_KEY", "\"$escapedMapsKey\"")
        buildConfigField("boolean", "REMOTE_BACKEND_ENABLED", remoteBackendEnabled.toString())
        val escapedApiBaseUrl = apiBaseUrl.replace("\\", "\\\\").replace("\"", "\\\"")
        buildConfigField("String", "API_BASE_URL", "\"$escapedApiBaseUrl\"")
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.appcompat)
    implementation(libs.activity)
    implementation(libs.recyclerview)
    implementation(libs.material)
    implementation(libs.play.services.maps)
    implementation(libs.play.services.location)
    implementation(libs.okhttp)
    implementation(libs.okhttp.sse)
    implementation(libs.gson)
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}

import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// storeFile, storePassword, keyAlias, keyPassword. Never committed.
val key = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { f -> Properties().apply { f.inputStream().use(::load) } }

android {
    signingConfigs {
        if (key != null) create("release") {
            storeFile = rootProject.file(key.getProperty("storeFile"))
            storePassword = key.getProperty("storePassword")
            keyAlias = key.getProperty("keyAlias")
            keyPassword = key.getProperty("keyPassword")
        }
    }
    namespace = "app.tirgo"
    // CI may use the stable target SDK when API 37 is unavailable on the runner.
    compileSdk = providers.gradleProperty("tirgoCompileSdk").orNull?.toInt() ?: 37
    defaultConfig {
        applicationId = "app.tirgo"
        minSdk = 31
        targetSdk = 36
        versionCode = 3
        versionName = "0.3.0-lowram-" + (providers.gradleProperty("tirgoQualityVariant").orNull ?: "generic")
        ndk { abiFilters += "arm64-v8a" }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
}

dependencies {
    val composeBom = providers.gradleProperty("tirgoComposeBom").orNull ?: "2026.09.00"
    implementation(platform("androidx.compose:compose-bom:$composeBom"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")
}

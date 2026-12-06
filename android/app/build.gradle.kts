import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Release signing from environment variables (CI) or keystore.properties (local); unsigned otherwise.
val signing = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
    System.getenv("KVICK_KEYSTORE")?.let { put("storeFile", it) }
    System.getenv("KVICK_KEYSTORE_PASSWORD")?.let { put("storePassword", it) }
    System.getenv("KVICK_KEY_ALIAS")?.let { put("keyAlias", it) }
    System.getenv("KVICK_KEY_PASSWORD")?.let { put("keyPassword", it) }
}

android {
    namespace = "io.github.hexagon.kvick"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // The app id, registered in the Android Developer Console: never change it. The code's package (namespace)
        // is separate and may stay io.github.hexagon.kvick.
        applicationId = "guru.k56.kvick"
        minSdk = 29 // Android 10: RoleManager, to see whether Kvick is the assistant
        targetSdk = 37
        versionCode = (findProperty("kvick.versionCode") as String?)?.toInt() ?: 1
        versionName = (findProperty("kvick.versionName") as String?) ?: "0.1.0-dev"
    }

    signingConfigs {
        if (signing.getProperty("storeFile") != null) {
            create("release") {
                storeFile = file(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    // play: Gemini Nano through ML Kit (Google Play services) as the on-device model.
    // foss: no proprietary dependencies, for F-Droid; no model yet (a LiteRT-LM model the user downloads is planned).
    flavorDimensions += "dist"
    productFlavors {
        create("play") { dimension = "dist" }
        create("foss") { dimension = "dist"; versionNameSuffix = "-foss" }
    }

    // The default rules: the packs synced from Hexagon/kvick-rules (scripts/sync-rules.sh).
    sourceSets["main"].assets.directories.add(rootProject.file("rules").path)

    buildFeatures { compose = true; resValues = true }

    dependenciesInfo {
        // F-Droid and IzzyOnDroid reject the encrypted dependency block Google adds to APKs.
        includeInApk = false
        includeInBundle = false
    }
}

// The authority of SuggestionProvider, for res/xml/searchable.xml: the app id differs in debug builds.
androidComponents {
    onVariants { variant ->
        variant.resValues.put(
            variant.makeResValueKey("string", "suggest_authority"),
            com.android.build.api.variant.ResValue(variant.applicationId.get() + ".suggest"),
        )
    }
}

kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.activity.compose)
    implementation(libs.kotlinx.coroutines.android)
    "playImplementation"(libs.mlkit.genai.prompt)
}

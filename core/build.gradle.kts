// The rule engine: pure Kotlin, no platform code. JVM for the Android app and tests; JS for the site's playground
// and, later, the browser extension.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)
    jvm()
    js {
        browser()
        binaries.library()
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.tomlkt)
            api(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

tasks.withType<Test>().configureEach {
    // So that ExamplesTest finds rules/ and can be pointed at a kvick-rules checkout.
    workingDir = projectDir
    environment("KVICK_RULES_DIR", System.getenv("KVICK_RULES_DIR") ?: "")
    testLogging { events("failed"); showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

// Kvick for Windows (and, without a global shortcut, Linux): a tray app with a configurable global shortcut that
// opens the same input box as on Android, with the same engine (core), packs and rules.toml.
//
// Build:   ./gradlew :desktop:run                          (run from source, any OS)
//          ./gradlew :desktop:packageReleaseDistributionForCurrentOS   (MSI on Windows; jpackage cannot cross-build)
//          ./gradlew :desktop:createReleaseDistributable  (an app folder with Kvick.exe and its own Java runtime)
// The release workflow builds both on windows-latest: the portable zip and the MSI.
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin { jvmToolchain(21) }

/** The app version, as for Android: -Pkvick.versionName=0.1.0-beta.5 in the release workflow. */
val versionName = (findProperty("kvick.versionName") as String?) ?: "0.1.0-dev"

fun msiVersion(v: String): String {
    val m = Regex("""^(\d+)\.(\d+)\.(\d+)(?:-[a-z]+\.(\d+))?""").find(v) ?: return "0.1.0"
    val (major, minor, patch, pre) = m.destructured
    return "$major.$minor.${patch.toInt() * 100 + (pre.toIntOrNull() ?: 99)}"
}

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.jna.platform)
    testImplementation(kotlin("test"))
}

// The default packs, as on Android: rules/ (synced from Hexagon/kvick-rules) on the classpath, with an index of the
// pack files, since a jar cannot be listed.
val packIndex = tasks.register("packIndex") {
    val rules = rootProject.layout.projectDirectory.dir("rules")
    val out = layout.buildDirectory.dir("generated/packs")
    inputs.dir(rules.dir("packs"))
    outputs.dir(out)
    doLast {
        val names = rules.dir("packs").asFile.listFiles { f -> f.name.endsWith(".toml") }.orEmpty().map { it.name }.sorted()
        val dir = out.get().asFile.resolve("packs").apply { mkdirs() }
        dir.resolve("index.txt").writeText(names.joinToString("\n") + "\n")
    }
}

sourceSets.main {
    resources.srcDir(rootProject.layout.projectDirectory.dir("rules"))
    resources.srcDir(packIndex)
}

tasks.processResources {
    val v = versionName
    inputs.property("version", v)
    filesMatching("kvick-version.txt") { expand("version" to v) }
}

compose.desktop {
    application {
        mainClass = "io.github.hexagon.kvick.desktop.MainKt"
        jvmArgs += listOf("-Xmx256m", "-XX:+UseSerialGC", "-Dsun.java2d.uiScale.enabled=true")
        buildTypes.release.proguard { isEnabled.set(false) }
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "Kvick"
            // MSI needs a plain MAJOR.MINOR.BUILD that grows with each release: BUILD = patch × 100 + the beta number,
            // or + 99 for the final release. 0.1.0-beta.5 → 0.1.5, 0.1.0 → 0.1.99, 0.1.1-beta.1 → 0.1.101.
            packageVersion = msiVersion(versionName)
            description = "Command launcher"
            vendor = "Hexagon"
            copyright = "GPL-3.0-or-later"
            licenseFile.set(project.file("LICENSE"))
            // jdk.accessibility: Java Access Bridge, which NVDA and JAWS read Java apps through on Windows.
            modules("java.net.http", "jdk.crypto.ec", "java.naming", "jdk.accessibility")
            windows {
                iconFile.set(project.file("icons/kvick.ico"))
                menuGroup = "Kvick"
                perUserInstall = true
                shortcut = true
                dirChooser = false
                // Keep this id: Windows uses it to upgrade an installed Kvick instead of installing it twice.
                upgradeUuid = "6f3d2c8e-5b1a-4c7e-9a42-0d8b7e1f6a35"
            }
            linux { iconFile.set(project.file("icons/kvick.png")) }
        }
    }
}

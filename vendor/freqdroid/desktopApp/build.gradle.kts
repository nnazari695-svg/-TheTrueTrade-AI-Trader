import com.codeskraps.freqdroid.ConfigData
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The desktop app: macOS, Windows and Linux on the JVM (Compose Desktop). `./gradlew
// :desktopApp:run` starts it from here; packaging is phase 4 of docs/plan-desktop.md.
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
    // Hands the Compose config to Conveyor (conveyor.conf at the repo root).
    alias(libs.plugins.conveyor)
}

// Conveyor reads the app's version from the project's.
version = ConfigData.versionName

kotlin {
    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.fromTarget(ConfigData.jvmTargetVersion))
        }
    }

    sourceSets {
        getByName("desktopMain").dependencies {
            implementation(project(":domain"))
            implementation(project(":core:local"))
            implementation(project(":core:remote"))
            implementation(project(":core:notifications"))
            implementation(project(":core:analytics"))
            implementation(project(":feature:common"))
            implementation(project(":feature:dashboard"))
            implementation(project(":feature:bot"))
            implementation(project(":feature:trade"))
            implementation(project(":feature:backtest"))
            implementation(compose.desktop.currentOs)
            implementation(libs.compose.runtime)
            implementation(libs.compose.ui)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            // Dispatchers.Main on the AWT event thread, for ViewModels and App lock
            implementation(libs.kotlinx.coroutines.swing)
            implementation(libs.koin.core)
            implementation(libs.napier)
            // The ntfy stream's client, from :core:notifications' Koin module
            implementation(libs.ktor.client.core)
        }
        getByName("desktopTest").dependencies {
            implementation(kotlin("test"))
        }
    }
}

// A package to try out locally: `./gradlew :desktopApp:packageDmg -PdesktopTestBuild` behaves as
// a debug run (logs on, no usage stats or crash reports), so testing a package sends nothing.
val testBuild = providers.gradleProperty("desktopTestBuild").isPresent

compose.desktop {
    application {
        mainClass = "com.codeskraps.freqdroid.desktop.MainKt"
        // The Java that ships inside each package, whatever JDK runs Gradle: Temurin 21 (LTS),
        // downloaded once by the toolchain resolver in settings.gradle.kts.
        javaHome = javaToolchains.launcherFor {
            languageVersion.set(JavaLanguageVersion.of(21))
            vendor.set(JvmVendorSpec.ADOPTIUM)
        }.get().metadata.installationPath.asFile.absolutePath
        if (testBuild) jvmArgs("-Dfreqdroid.debug=true")

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "FreqDroid"
            // jpackage wants MAJOR.MINOR.PATCH, which versionName is.
            packageVersion = ConfigData.versionName
            description = "FreqTrade client: your bots, trades and stats"
            vendor = "Carles Sentis"
            copyright = "© 2026 Carles Sentis. MIT License."
            licenseFile.set(rootProject.file("LICENSE"))
            // What the JRE that ships with the app keeps: ./gradlew :desktopApp:suggestRuntimeModules,
            // plus what it can't see: jdk.crypto.ec (HTTPS to most servers, before JDK 22),
            // jdk.accessibility (screen readers) and java.naming (Sentry, OkHttp's DNS fallback).
            modules(
                "java.instrument", "java.management", "java.naming", "java.net.http", "java.prefs",
                "java.sql", "jdk.accessibility", "jdk.crypto.ec", "jdk.security.auth", "jdk.unsupported",
            )

            macOS {
                // Not the iPhone app's id: a Mac App Store build of that app could want it.
                bundleID = "com.codeskraps.freqdroid.desktop"
                appCategory = "public.app-category.finance"
                iconFile.set(project.file("icons/macos.icns"))
            }
            windows {
                iconFile.set(project.file("icons/windows.ico"))
                menuGroup = "FreqDroid"
                // Keep it: an upgrade finds the installed app by it.
                upgradeUuid = "4f0c8e5a-6b1d-4c39-9a2e-7d3f1b8c5e60"
                perUserInstall = true
            }
            linux {
                iconFile.set(project.file("icons/linux.png"))
                packageName = "freqdroid"
                appCategory = "Finance"
                menuGroup = "Office"
            }
        }
    }
}

// Run from Gradle is a debug run: logs on, no usage stats or crash reports. A packaged app has
// no such property (unless -PdesktopTestBuild), so it's a release.
tasks.withType<JavaExec>().configureEach {
    systemProperty("freqdroid.debug", "true")
    // The Dock's name for a run from here: "java" otherwise (it must be a JVM option; the app
    // can't set it). Added as the task starts, since Compose sets the run's JVM options after
    // this, and not as the app's jvmArgs, which the packages (Windows' too) would get. A
    // package is a FreqDroid.app, named by its bundle.
    doFirst {
        if (System.getProperty("os.name").startsWith("Mac")) jvmArgs("-Xdock:name=FreqDroid")
    }
}

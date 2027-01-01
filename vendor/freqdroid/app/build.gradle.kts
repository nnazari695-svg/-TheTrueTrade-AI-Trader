import java.util.Properties
import com.codeskraps.freqdroid.ConfigData
import com.codeskraps.freqdroid.CrashReportingIds

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    alias(libs.plugins.googleServices)
}

/**
 * Release signing (the Play upload key), resolved in this order:
 *
 *   1. Env vars `FREQDROID_KEYSTORE_PATH`, `FREQDROID_KEYSTORE_PASSWORD`, `FREQDROID_KEY_ALIAS`, `FREQDROID_KEY_PASSWORD`
 *      (CI-friendly, never committed).
 *   2. A git-ignored `keystore.properties` in the repo root with `storeFile`, `storePassword`,
 *      `keyAlias`, `keyPassword` (see `keystore.properties.example`; the same upload key as
 *      Gas On Route and Hyprr).
 *   3. Neither: release builds stay unsigned (fine for `assembleRelease` checks, not for Play).
 *
 * Keep the keystore and its passwords backed up outside the repo: with Play App Signing a lost
 * upload key can be reset, but only through Play support.
 */
val releaseKeystoreProps: Properties? = run {
    val envPath = System.getenv("FREQDROID_KEYSTORE_PATH")
    if (envPath != null && System.getenv("FREQDROID_KEYSTORE_PASSWORD") != null) {
        Properties().apply {
            setProperty("storeFile", envPath)
            setProperty("storePassword", System.getenv("FREQDROID_KEYSTORE_PASSWORD"))
            setProperty("keyAlias", System.getenv("FREQDROID_KEY_ALIAS") ?: "ark")
            setProperty("keyPassword", System.getenv("FREQDROID_KEY_PASSWORD") ?: System.getenv("FREQDROID_KEYSTORE_PASSWORD"))
        }
    } else {
        val file = rootProject.file("keystore.properties")
        if (file.exists()) Properties().apply { file.inputStream().use(::load) } else null
    }
}?.takeIf { props ->
    // A half-filled keystore.properties (no passwords yet) means "not set up": stay unsigned
    // instead of failing every release build.
    listOf("storeFile", "storePassword", "keyAlias").all { !props.getProperty(it).isNullOrBlank() }
}

android {
    namespace = "com.codeskraps.freqdroid"
    compileSdk { version = release(ConfigData.compileSdk) { minorApiLevel = ConfigData.compileSdkMinor } }

    defaultConfig {
        applicationId = "com.codeskraps.freqdroid"
        minSdk = ConfigData.minSdk
        targetSdk = ConfigData.targetSdk
        versionCode = ConfigData.versionCode
        versionName = ConfigData.versionName
        base.archivesName.set("FreqDroid-v${ConfigData.versionName}.${ConfigData.versionCode}")
        
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        releaseKeystoreProps?.let { props ->
            create("release") {
                storeFile = rootProject.file(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // Only when credentials resolved; otherwise the release build is left unsigned.
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = ConfigData.isMinifyRelease
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            isShrinkResources = true
        }
        debug {
            isMinifyEnabled = ConfigData.isMinifyDebug
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(ConfigData.jvmTargetVersion)
        targetCompatibility = JavaVersion.toVersion(ConfigData.jvmTargetVersion)
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

}

tasks.register("syncVersionToIos") {
    description = "Syncs versionCode/versionName from ConfigData to iOS Config.xcconfig"
    val vCode = ConfigData.versionCode
    val vName = ConfigData.versionName
    val xcconfigFile = rootProject.layout.projectDirectory.file("iosApp/Configuration/Config.xcconfig")
    doLast {
        val xcconfig = xcconfigFile.asFile
        val content = xcconfig.readText()
            .replace(Regex("CURRENT_PROJECT_VERSION=.*"), "CURRENT_PROJECT_VERSION=$vCode")
            .replace(Regex("MARKETING_VERSION=.*"), "MARKETING_VERSION=$vName")
        xcconfig.writeText(content)
        println("iOS Config.xcconfig updated: v$vName ($vCode)")
    }
}

dependencies {
    implementation(project(":domain"))
    implementation(project(":feature:common"))
    implementation(project(":feature:dashboard"))
    implementation(project(":feature:bot"))
    implementation(project(":feature:trade"))
    implementation(project(":feature:backtest"))
    implementation(project(":core:local"))
    implementation(project(":core:remote"))
    implementation(project(":core:notifications"))
    // Crash reports (GlitchTip) and usage stats (Umami): started in FreqDroidApp
    implementation(project(":core:analytics"))

    implementation(libs.ktor.client.core)
    implementation(libs.napier)
    implementation(libs.androidx.activity.compose)
    implementation(libs.workmanager.ktx)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.lifecycle.process)
    // App lock: the device's fingerprint, face or screen lock (AndroidDeviceAuth)
    implementation(libs.androidx.biometric)

    // Compose (needed directly by widget configure activity)
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)

    // Glance (home-screen widgets)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.androidx.datastore.preferences)

    // Koin
    implementation(libs.koin.core)
    implementation(libs.koin.android)

    debugImplementation(libs.compose.uiTooling)
}

// GlitchTip crash reports (docs/crash-reporting.md), as in Public Pool. Only release builds report;
// debug builds and a blank DSN (buildSrc CrashReportingIds) send nothing.
val glitchtipDsn: Provider<String> = CrashReportingIds.dsn(project)

// A release build without a DSN sends no crash reports: say so, so it isn't shipped by mistake.
val checkCrashReporting = tasks.register("checkCrashReporting") {
    group = "verification"
    description = "Warns when a release build has no GlitchTip DSN."
    val dsn = glitchtipDsn
    doLast {
        if (dsn.get().isBlank()) {
            logger.warn(
                "warning: no GlitchTip DSN (glitchtipDSN in secrets.properties, or GLITCHTIP_DSN): " +
                    "this release build sends no crash reports and its R8 mapping isn't uploaded."
            )
        }
    }
}

// After every release build (fastlane and Android Studio's Generate Signed Bundle included),
// archive the R8 mapping in app/release/ and upload it to GlitchTip so crash stack traces are
// retraced. --optional: without a token, or if GlitchTip is down, it only warns and the build
// still succeeds. Skipped without a DSN: that build reports nothing to retrace.
val uploadReleaseMapping = tasks.register<Exec>("uploadReleaseMapping") {
    group = "publishing"
    description = "Archives the release R8 mapping and uploads it to GlitchTip."
    val dsn = glitchtipDsn
    onlyIf("a GlitchTip DSN is set") { dsn.get().isNotBlank() }
    workingDir = rootDir
    environment("GLITCHTIP_ORG", CrashReportingIds.org)
    environment("GLITCHTIP_PROJECT", CrashReportingIds.project)
    commandLine(
        "bash", "scripts/upload-mapping.sh", "--optional",
        "--archive-dir", "app/release",
        "--archive-name", "FreqDroid-v${ConfigData.versionName}.${ConfigData.versionCode}-mapping",
        "app/build/outputs/mapping/release/mapping.txt",
    )
}
tasks.matching { it.name == "bundleRelease" || it.name == "assembleRelease" }
    .configureEach { finalizedBy(checkCrashReporting, uploadReleaseMapping) }

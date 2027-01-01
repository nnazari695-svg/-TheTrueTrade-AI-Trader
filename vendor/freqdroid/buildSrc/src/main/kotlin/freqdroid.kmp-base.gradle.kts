import com.codeskraps.freqdroid.ConfigData
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// A Kotlin Multiplatform library for Android, iOS and desktop (JVM), with host tests on every module.
// Its namespace comes from the module path: :core:local → com.codeskraps.freqdroid.core.local.
// freqdroid.kmp-library adds the web target, freqdroid.kmp-compose Compose on top.
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
}

private val libs = versionCatalogs.named("libs")

kotlin {
    android {
        namespace = "com.codeskraps.freqdroid" + path.replace(':', '.')
        compileSdk { version = release(ConfigData.compileSdk) { minorApiLevel = ConfigData.compileSdkMinor } }
        minSdk = ConfigData.minSdk
        withHostTest {}

        compilerOptions {
            jvmTarget.set(JvmTarget.fromTarget(ConfigData.jvmTargetVersion))
        }
    }

    iosArm64()
    iosSimulatorArm64()

    // Desktop: macOS, Windows and Linux on the JVM (Compose Desktop). Named so its source sets
    // (desktopMain, desktopTest) aren't mistaken for Android's JVM code. See docs/plan-desktop.md.
    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.fromTarget(ConfigData.jvmTargetVersion))
        }
    }

    sourceSets {
        commonTest.dependencies {
            implementation(libs.findLibrary("kotlin-test").get())
            implementation(libs.findLibrary("kotlinx-coroutines-test").get())
        }
    }
}

@file:OptIn(ExperimentalWasmDsl::class)

import com.codeskraps.freqdroid.ConfigData
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
    alias(libs.plugins.kotlinxSerialization)
}

kotlin {
    android {
        namespace = "com.codeskraps.freqdroid.shared"
        compileSdk { version = release(ConfigData.compileSdk) { minorApiLevel = ConfigData.compileSdkMinor } }
        minSdk = ConfigData.minSdk

        compilerOptions {
            jvmTarget.set(JvmTarget.fromTarget(ConfigData.jvmTargetVersion))
        }
    }

    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "FreqDroidKit"
            isStatic = true
            binaryOption("bundleId", "com.codeskraps.freqdroid.shared")
            linkerOpts("-lsqlite3")
        }
    }

    wasmJs {
        browser()
        // For the Compose Wasm tests, as in freqdroid.kmp-compose (CMP-4906).
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":domain"))
            implementation(project(":core:local"))
            implementation(project(":core:remote"))
            implementation(project(":core:notifications"))
            implementation(project(":feature:common"))
            implementation(project(":feature:dashboard"))
            implementation(project(":feature:bot"))
            implementation(project(":feature:trade"))
            implementation(project(":feature:backtest"))

            implementation(libs.compose.runtime)
            implementation(libs.compose.ui)

            // Serialization (widget snapshot JSON on iOS)
            implementation(libs.kotlinx.serialization.json)

            // Koin
            implementation(libs.koin.core)

            // ViewModels: ViewModels kept in each route controller's ViewModelStore
            implementation(libs.androidx.lifecycle.viewmodel.compose)
        }
        iosMain.dependencies {
            // Usage stats (Umami) and the crash-report DSN and scrubber for CrashReporting.swift.
            // Not in commonMain: UmamiLib has no Wasm target.
            implementation(project(":core:analytics"))
        }
    }
}

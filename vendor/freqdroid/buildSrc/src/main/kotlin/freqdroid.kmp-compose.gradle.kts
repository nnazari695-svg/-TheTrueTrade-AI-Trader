@file:OptIn(ExperimentalWasmDsl::class)

import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

// freqdroid.kmp-library plus Compose Multiplatform and what every Compose module uses:
// the Compose libraries, lifecycle's collectAsStateWithLifecycle and ViewModel, and Koin's Compose
// injection.
plugins {
    id("freqdroid.kmp-library")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

private val libs = versionCatalogs.named("libs")

kotlin {
    // Compose UI needs the Skiko runtime, which only a webpack bundle loads: without an executable
    // binary, Compose refuses to run the Wasm tests (checkComposeUiTestConfigurationForWasmJs,
    // CMP-4906). The library has no main; the bundle is only for its tests.
    wasmJs {
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            listOf(
                "compose-runtime",
                "compose-foundation",
                "compose-material3",
                "compose-material-icons-extended",
                "compose-ui",
                "androidx-lifecycle-runtimeCompose",
                "androidx-lifecycle-viewmodel-compose",
                "koin-core",
                "koin-compose",
            ).forEach { implementation(libs.findLibrary(it).get()) }
        }
    }
}

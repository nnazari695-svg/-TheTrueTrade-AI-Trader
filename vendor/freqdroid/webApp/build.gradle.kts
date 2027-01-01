@file:OptIn(ExperimentalWasmDsl::class)

import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
    alias(libs.plugins.kotlinxSerialization)
}

kotlin {
    wasmJs {
        browser {
            commonWebpackConfig {
                outputFileName = "freqdroid.js"
            }
        }
        binaries.executable()
    }

    sourceSets {
        getByName("wasmJsMain").apply {
            dependencies {
                implementation(project(":domain"))
                implementation(project(":core:remote"))
                implementation(project(":core:notifications"))
                implementation(project(":feature:common"))
                implementation(project(":feature:dashboard"))
                implementation(project(":feature:bot"))
                implementation(project(":feature:trade"))
                implementation(project(":feature:backtest"))

                implementation(libs.compose.runtime)
                implementation(libs.compose.ui)
                implementation(libs.compose.foundation)
                implementation(libs.compose.material3)

                // Koin
                implementation(libs.koin.core)

                // Bots saved in localStorage as JSON
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.kotlinx.coroutines.core)
            }
        }
        getByName("wasmJsTest").dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

val webVersion = com.codeskraps.freqdroid.ConfigData.versionName

// Each version's service worker opens a fresh cache (sw.js reads @VERSION@).
tasks.named<ProcessResources>("wasmJsProcessResources") {
    val version = webVersion // a local, so the configuration cache doesn't capture the script
    inputs.property("webVersion", version)
    filesMatching("sw.js") { filter { it.replace("@VERSION@", version) } }
}

/**
 * The web release: build/release/freqdroid-web-<versionName>.zip, with the app in app/ and the
 * Docker image's files (docker/) beside it. scripts/deploy-web.sh puts it on freqdroid.com.
 */
val webZip by tasks.registering(Zip::class) {
    group = "distribution"
    description = "Zips the production web app with its Dockerfile for a release."
    dependsOn("wasmJsBrowserDistribution")
    val version = webVersion
    inputs.property("webVersion", version)
    archiveFileName.set("freqdroid-web-$version.zip")
    destinationDirectory.set(layout.buildDirectory.dir("release"))
    into("freqdroid-web-$version") {
        from("docker") {
            filesMatching(listOf("README.md", "compose.yaml")) {
                filter { it.replace("@VERSION@", version) }
            }
        }
        into("app") {
            from(layout.buildDirectory.dir("dist/wasmJs/productionExecutable")) {
                exclude("**/*.map")
            }
        }
    }
}

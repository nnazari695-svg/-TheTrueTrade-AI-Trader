import com.codeskraps.freqdroid.ConfigData

plugins {
    id("freqdroid.kmp-compose")
    alias(libs.plugins.kotlinxSerialization)
}

val generateVersionFile = tasks.register("generateVersionFile") {
    val outputDir = layout.buildDirectory.dir("generated/version")
    val vName = ConfigData.versionName
    val vCode = ConfigData.versionCode
    outputs.dir(outputDir)
    doLast {
        val dir = outputDir.get().asFile.resolve("com/codeskraps/freqdroid/feature/common/util")
        dir.mkdirs()
        dir.resolve("AppVersion.kt").writeText(
            """
            |package com.codeskraps.freqdroid.feature.common.util
            |
            |const val APP_VERSION_NAME = "$vName"
            |const val APP_VERSION_CODE = $vCode
            """.trimMargin()
        )
    }
}

kotlin {
    sourceSets {
        commonMain {
            kotlin.srcDir(generateVersionFile.map { it.outputs.files.singleFile })
        }
        commonMain.dependencies {
            implementation(project(":domain"))
            implementation(libs.chartlib)

            // Coroutines
            implementation(libs.kotlinx.coroutines.core)

            // App lock's PIN: PBKDF2-HMAC-SHA256 and a random salt, on every platform (PinHash)
            implementation(libs.kotlincrypto.hmac.sha2)
            implementation(libs.kotlincrypto.rand)
        }

        // Compose UI tests run on the iOS simulator (Android host tests have no UI to run them).
        iosTest.dependencies {
            implementation(libs.compose.ui.test)
        }
    }
}

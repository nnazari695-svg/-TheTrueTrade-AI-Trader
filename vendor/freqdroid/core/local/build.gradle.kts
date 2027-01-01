plugins {
    id("freqdroid.kmp-library")
    alias(libs.plugins.sqldelight)
    alias(libs.plugins.kotlinxSerialization)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(project(":domain"))

            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.sqldelight.runtime)
            implementation(libs.sqldelight.coroutines)
            implementation(libs.koin.core)
        }
        androidMain.dependencies {
            implementation(libs.sqldelight.android.driver)
        }
        iosMain.dependencies {
            implementation(libs.sqldelight.native.driver)
        }
        getByName("desktopMain").dependencies {
            implementation(libs.sqldelight.sqlite.driver)
            implementation(libs.java.keyring)
            implementation(libs.napier)
        }
        // The database tests run on both JVMs, the Android host's and the desktop's, against a
        // real SQLite (JDBC driver, which is also the desktop app's).
        getByName("androidHostTest") {
            kotlin.srcDir("src/jvmSharedTest/kotlin")
            dependencies {
                implementation(libs.sqldelight.sqlite.driver)
            }
        }
        getByName("desktopTest").kotlin.srcDir("src/jvmSharedTest/kotlin")
    }
}

sqldelight {
    databases {
        create("FreqDroidDatabase") {
            packageName.set("com.codeskraps.freqdroid.core.local.db")
            schemaOutputDirectory.set(file("src/commonMain/sqldelight/schema"))
            verifyMigrations = true
        }
    }
}

plugins {
    id("freqdroid.kmp-library")
    alias(libs.plugins.kotlinxSerialization)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.serialization.json)
            implementation(libs.koin.core)
            implementation(libs.napier)
        }
    }
}

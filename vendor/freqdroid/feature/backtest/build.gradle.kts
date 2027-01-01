plugins {
    id("freqdroid.kmp-compose")
    alias(libs.plugins.kotlinxSerialization)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(project(":domain"))
            implementation(project(":feature:common"))
        }
    }
}

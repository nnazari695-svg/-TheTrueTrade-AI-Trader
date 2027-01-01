plugins {
    id("freqdroid.kmp-compose")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(project(":domain"))
            implementation(project(":feature:common"))
            implementation(libs.chartlib)

            implementation(libs.napier)
        }
    }
}

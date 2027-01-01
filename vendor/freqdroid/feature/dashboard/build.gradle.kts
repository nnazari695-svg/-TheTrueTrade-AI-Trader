plugins {
    id("freqdroid.kmp-compose")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(project(":domain"))
            implementation(project(":feature:common"))
            implementation(libs.chartlib)

            // NavigationBackHandler (the indicators sheet: Back goes up a page)
            implementation(libs.navigationevent.compose)

            implementation(libs.napier)
        }
    }
}

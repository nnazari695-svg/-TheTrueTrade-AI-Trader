plugins {
    id("freqdroid.kmp-compose")
    alias(libs.plugins.kotlinxSerialization)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(project(":domain"))
            implementation(project(":feature:common"))
            implementation(project(":feature:dashboard"))
            implementation(project(":feature:trade"))
            implementation(project(":feature:backtest"))

            // NavigationBackHandler (MainScreen: Back on Trades or Stats goes to Bots)
            implementation(libs.navigationevent.compose)
            // AppNavigation: the back stack and a ViewModelStore per entry
            implementation(libs.navigation3.ui)
            implementation(libs.androidx.lifecycle.viewmodel.navigation3)

            // Logging
            implementation(libs.napier)
        }

        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
        }

        // Compose UI tests run on the iOS simulator (Android host tests have no UI to run them).
        iosTest.dependencies {
            implementation(libs.compose.ui.test)
        }
    }
}

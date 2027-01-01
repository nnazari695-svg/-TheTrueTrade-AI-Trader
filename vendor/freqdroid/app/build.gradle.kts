import com.codeskraps.freqdroid.ConfigData

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.codeskraps.freqdroid"
    compileSdk {
        version = release(ConfigData.compileSdk) {
            minorApiLevel = ConfigData.compileSdkMinor
        }
    }

    defaultConfig {
        minSdk = ConfigData.minSdk
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Trade Mohammad owns the APK identity and release configuration.
    buildConfigField("String", "VERSION_NAME", "\"\${ConfigData.versionName}\"")
    buildConfigField("int", "VERSION_CODE", ConfigData.versionCode.toString())

    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(ConfigData.jvmTargetVersion)
        targetCompatibility = JavaVersion.toVersion(ConfigData.jvmTargetVersion)
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":domain"))
    implementation(project(":feature:common"))
    implementation(project(":feature:dashboard"))
    implementation(project(":feature:bot"))
    implementation(project(":feature:trade"))
    implementation(project(":feature:backtest"))
    implementation(project(":core:local"))
    implementation(project(":core:remote"))
    implementation(project(":core:notifications"))
    implementation(project(":core:analytics"))

    implementation(libs.ktor.client.core)
    implementation(libs.napier)
    implementation(libs.androidx.activity.compose)
    implementation(libs.workmanager.ktx)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.biometric)

    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)

    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.androidx.datastore.preferences)

    implementation(libs.koin.core)
    implementation(libs.koin.android)

    debugImplementation(libs.compose.uiTooling)
}

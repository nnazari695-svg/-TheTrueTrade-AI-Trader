@file:OptIn(ExperimentalWasmDsl::class)

import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

// freqdroid.kmp-base plus the web target (Kotlin/Wasm in the browser).
plugins {
    id("freqdroid.kmp-base")
}

kotlin {
    wasmJs {
        browser()
    }
}

@file:OptIn(ExperimentalWasmJsInterop::class)

package com.codeskraps.freqdroid.core.remote.api

import io.ktor.client.engine.js.JsError
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsException

/** `Error("Fail to fetch")` caused by a [JsError], or a JavaScript error as it is; no other [Error]. */
internal actual fun isFetchFailure(cause: Throwable): Boolean = cause !is Exception &&
    generateSequence(cause) { it.cause }.any { it is JsError || it is JsException }

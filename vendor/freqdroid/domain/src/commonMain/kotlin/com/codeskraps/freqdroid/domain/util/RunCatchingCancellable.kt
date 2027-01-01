package com.codeskraps.freqdroid.domain.util

import kotlin.coroutines.cancellation.CancellationException

/**
 * [runCatching] for code that suspends: a failure becomes a [Result], but cancellation is thrown
 * on, so a cancelled coroutine stops instead of carrying on with a default.
 */
inline fun <T> runCatchingCancellable(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e)
}

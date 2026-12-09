package com.github.commandquiver.android.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Esegue [block] su [io]; come runCatching ma lascia passare la cancellazione della coroutine. */
internal suspend fun <T> attemptOn(io: CoroutineDispatcher, block: () -> T): Result<T> = try {
    Result.success(withContext(io) { block() })
} catch (err: CancellationException) {
    throw err
} catch (err: Exception) {
    Result.failure(err)
}

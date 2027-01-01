package com.codeskraps.freqdroid.core.remote.dto

import com.codeskraps.freqdroid.domain.model.CandleJob
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `POST /download_data`. What's null is left out: servers before API 2.46 don't know `prepend_data`. */
@Serializable
data class DownloadDataDto(
    val pairs: List<String>,
    val timeframes: List<String>,
    val timerange: String,
    @SerialName("prepend_data") val prepend: Boolean? = null
)

/** What starting a background job answers. */
@Serializable
data class JobStartedDto(@SerialName("job_id") val jobId: String)

/** A bar of a job's progress. */
@Serializable
data class ProgressTaskDto(val progress: Double = 0.0, val total: Double = 0.0, val description: String = "") {
    val share: Double get() = if (total > 0.0) (progress / total).coerceIn(0.0, 1.0) else 0.0
}

/** Done and failed are said by `status`: `running` is also false before it begins. */
val BackgroundJobDto.hasEnded: Boolean get() = status == "success" || status == "failed"

fun BackgroundJobDto.toCandleJob(): CandleJob = when (status) {
    "success" -> CandleJob.Ended
    "failed" -> CandleJob.Failed(error.orEmpty())
    else -> {
        // One bar counts the pairs, the other the timeframes of the pair it's on.
        val (timeframes, pairs) = tasks.orEmpty().values.partition { it.description.startsWith("Timeframe") }
        val pair = pairs.firstOrNull()
        val within = timeframes.firstOrNull()?.share?.takeIf { it < 1.0 } ?: 0.0
        CandleJob.Running(
            step = pair?.description.orEmpty(),
            progress = if (pair == null || pair.total <= 0.0) 0.0 else ((pair.progress + within) / pair.total).coerceIn(0.0, 1.0)
        )
    }
}

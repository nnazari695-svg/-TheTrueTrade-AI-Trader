package com.codeskraps.freqdroid.domain.model

data class LogEntry(
    val timestamp: String,
    val level: String,       // "INFO", "WARNING", "ERROR", "DEBUG"
    val logger: String,
    val message: String
)

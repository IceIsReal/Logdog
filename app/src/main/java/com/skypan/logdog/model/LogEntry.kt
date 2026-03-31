package com.skypan.logdog.model

data class LogEntry(
    val id: Long,
    val timestamp: String,
    val tag: String,
    val message: String,
    val color: Int,
    val isGraphData: Boolean = false,
    val graphValue: Float? = null,
    val rawTimestamp: Long = System.currentTimeMillis()
)
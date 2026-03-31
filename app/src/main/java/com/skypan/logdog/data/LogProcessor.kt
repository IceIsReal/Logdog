package com.skypan.logdog.data

import com.skypan.logdog.model.LogEntry
import com.skypan.logdog.utils.ColorProvider
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.ConcurrentLinkedQueue

object LogProcessor {
    private val byteBuffer = StringBuilder()
    private val logQueue = ConcurrentLinkedQueue<LogEntry>()
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private val _logFlow = MutableSharedFlow<List<LogEntry>>(extraBufferCapacity = 512)
    val logFlow = _logFlow.asSharedFlow()

    private var flushJob: Job? = null

    fun onBytesReceived(bytes: ByteArray, length: Int) {
        val incoming = String(bytes, 0, length, Charsets.UTF_8)
        synchronized(byteBuffer) {
            byteBuffer.append(incoming)
            processBuffer(false)
        }
        scheduleFlush()
    }

    private fun scheduleFlush() {
        flushJob?.cancel()
        flushJob = scope.launch {
            delay(200)
            synchronized(byteBuffer) {
                processBuffer(true)
            }
        }
    }

    private fun processBuffer(forceFlush: Boolean) {
        var lineEnd = byteBuffer.indexOf("\n")
        while (lineEnd != -1) {
            val line = byteBuffer.substring(0, lineEnd).trim()
            if (line.isNotEmpty()) createEntry(line)
            byteBuffer.delete(0, lineEnd + 1)
            lineEnd = byteBuffer.indexOf("\n")
        }

        if (forceFlush && byteBuffer.isNotEmpty()) {
            val line = byteBuffer.toString().trim()
            if (line.isNotEmpty()) createEntry(line)
            byteBuffer.clear()
        }
    }

    private fun createEntry(line: String) {
        val now = System.currentTimeMillis()

        var colonIndex = line.indexOf(":")
        val cnColonIndex = line.indexOf("：")
        if (colonIndex == -1 || (cnColonIndex != -1 && cnColonIndex < colonIndex)) {
            colonIndex = cnColonIndex
        }

        val tag = if (colonIndex in 1..20) line.substring(0, colonIndex).trim() else "RAW"
        val msg = if (colonIndex in 1..20) line.substring(colonIndex + 1).trim() else line

        var graphValue: Float? = null
        val isGraph = tag.startsWith("GRAPH_", ignoreCase = true)
        if (isGraph) {
            graphValue = msg.split(" ").firstOrNull()?.toFloatOrNull()
        }

        val entry = LogEntry(
            id = now + line.hashCode().toLong(),
            timestamp = timeFormat.format(Date(now)),
            tag = tag,
            message = msg,
            color = ColorProvider.getColorForTag(tag),
            isGraphData = isGraph && graphValue != null,
            graphValue = graphValue
        )
        logQueue.add(entry)
    }

    suspend fun flushBatch() {
        val batch = mutableListOf<LogEntry>()
        while (logQueue.isNotEmpty() && batch.size < 100) {
            logQueue.poll()?.let { batch.add(it) }
        }
        if (batch.isNotEmpty()) _logFlow.emit(batch)
    }

    fun flushRemaining() {
        synchronized(byteBuffer) {
            processBuffer(true)
        }
    }

    // 新增：清空底层缓存和队列
    fun clear() {
        synchronized(byteBuffer) {
            byteBuffer.clear()
        }
        logQueue.clear()
    }
}
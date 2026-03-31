package com.skypan.logdog.data

import com.skypan.logdog.model.LogEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.*

object LogRepository {
    // 内存中保留的最大日志数，防止 OOM
    private const val MAX_LOG_SIZE = 10000

    // 全量日志记录
    private val allLogs = Collections.synchronizedList(LinkedList<LogEntry>())

    // 暴露给 UI 的流（包含过滤逻辑后的结果）
    private val _visibleLogs = MutableStateFlow<List<LogEntry>>(emptyList())
    val visibleLogs: StateFlow<List<LogEntry>> = _visibleLogs

    // 当前的过滤条件
    private var currentTagFilter: String? = null
    private var currentSearchQuery: String = ""

    /**
     * 添加新日志并应用当前过滤规则
     */
    fun addLogs(newEntries: List<LogEntry>) {
        allLogs.addAll(0, newEntries) // 新的在前

        // 自动清理旧数据
        while (allLogs.size > MAX_LOG_SIZE) {
            allLogs.removeAt(allLogs.size - 1)
        }

        applyFilter()
    }

    fun setSearchQuery(query: String) {
        currentSearchQuery = query
        applyFilter()
    }

    fun setTagFilter(tag: String?) {
        currentTagFilter = tag
        applyFilter()
    }

    private fun applyFilter() {
        var filtered = allLogs.toList()

        if (!currentTagFilter.isNullOrEmpty()) {
            filtered = filtered.filter { it.tag.equals(currentTagFilter, ignoreCase = true) }
        }

        if (currentSearchQuery.isNotEmpty()) {
            filtered = filtered.filter { it.message.contains(currentSearchQuery, ignoreCase = true) }
        }

        _visibleLogs.value = filtered
    }
}
package com.skypan.logdog.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skypan.logdog.data.LogProcessor
import com.skypan.logdog.model.LogEntry
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class LogViewModel : ViewModel() {
    private val allLogs = mutableListOf<LogEntry>()
    private val _filteredLogs = MutableStateFlow<List<LogEntry>>(emptyList())
    val filteredLogs = _filteredLogs.asStateFlow()
    private val _tags = MutableStateFlow<List<String>>(listOf("ALL"))
    val tags = _tags.asStateFlow()
    private val _graphTags = MutableStateFlow<List<String>>(emptyList())
    val graphTags = _graphTags.asStateFlow()
    private val _latestEntries = MutableSharedFlow<LogEntry>(extraBufferCapacity = 100)
    val latestEntries = _latestEntries.asSharedFlow()

    // 【核心修复】：改为 SharedFlow，只触发事件，不保留历史状态（彻底解决新建图表被秒删的问题）
    private val _clearTrigger = MutableSharedFlow<Unit>()
    val clearTrigger = _clearTrigger.asSharedFlow()

    private var currentSelectedTag = "ALL"
    private var currentSearchQuery = ""

    init {
        viewModelScope.launch {
            LogProcessor.logFlow.collect { batch ->
                allLogs.addAll(batch)
                val currentAllTags = _tags.value.toMutableList()
                val currentGraphTags = _graphTags.value.toMutableList()
                batch.forEach { entry ->
                    if (!currentAllTags.contains(entry.tag)) currentAllTags.add(entry.tag)
                    if (entry.isGraphData && !currentGraphTags.contains(entry.tag)) {
                        currentGraphTags.add(entry.tag)
                    }
                    _latestEntries.emit(entry)
                }
                _tags.value = currentAllTags
                _graphTags.value = currentGraphTags
                if (allLogs.size > 5000) repeat(allLogs.size - 5000) { allLogs.removeAt(0) }
                applyFilter()
            }
        }
    }

    fun setSearchQuery(query: String) {
        currentSearchQuery = query
        applyFilter()
    }

    fun setSelectedTag(tag: String) {
        currentSelectedTag = tag
        applyFilter()
    }

    private fun applyFilter() {
        val filtered = allLogs.filter { log ->
            (currentSelectedTag == "ALL" || log.tag == currentSelectedTag) &&
                    (currentSearchQuery.isEmpty() || log.message.contains(currentSearchQuery, true))
        }
        _filteredLogs.value = filtered.takeLast(500).reversed()
    }

    fun getHistoryGraphData(tag: String): List<LogEntry> {
        return allLogs.filter { it.tag == tag && it.isGraphData }
    }

    fun clearAllData() {
        allLogs.clear()
        currentSelectedTag = "ALL"
        _tags.value = listOf("ALL")
        _graphTags.value = emptyList()
        applyFilter()

        // 触发清空事件
        viewModelScope.launch {
            _clearTrigger.emit(Unit)
        }
    }
}
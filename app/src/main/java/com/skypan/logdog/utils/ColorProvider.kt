package com.skypan.logdog.utils

import android.graphics.Color

object ColorProvider {
    private val colorMap = mutableMapOf<String, Int>()
    // 预设的高亮颜色池（护眼且清晰）
    private val defaultColors = arrayOf(
        "#FF6200EE", "#FF03DAC5", "#FFBB86FC", "#FF018786", "#FFCF6679",
        "#FF9800", "#FF4CAF50", "#F44336", "#2196F3", "#9C27B0"
    )
    private var colorIndex = 0

    fun getColorForTag(tag: String): Int {
        return colorMap.getOrPut(tag) {
            val colorHex = defaultColors[colorIndex % defaultColors.size]
            colorIndex++
            Color.parseColor(colorHex)
        }
    }
}
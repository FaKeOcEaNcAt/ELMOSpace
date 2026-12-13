package com.profans.elmospace

import kotlin.math.roundToInt

internal class TabletPaneGeometry(width: Int, separator: Int, masterPercent: Int) {
    private val totalWidth = width.coerceAtLeast(0)
    private val separatorWidth = separator.coerceIn(0, totalWidth)
    val detailWidth = ((totalWidth - separatorWidth) * (100 - masterPercent) / 100f).roundToInt()
    val masterWidth = totalWidth - separatorWidth - detailWidth

    fun boundary(progress: Float): Int =
        masterWidth + ((detailWidth + separatorWidth) * (1f - progress.coerceIn(0f, 1f))).roundToInt()
}

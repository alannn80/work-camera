package com.workcamera

import kotlin.math.log10

/**
 * v3.7：自動亮度政策；v3.8 下限由 0.5 改 0.4；
 * v3.9 下限再降到 0.3、曲線放緩；
 * v4.1 下限再降到 0.1，其他維持跟著環境光自動調整。
 * 換算：brightness = clamp(0.1 + log10(lux + 1) / 5 * 0.9, 0.1, 1.0)
 * 暗處（0 lux）0.1、室內（約 100 lux）約 0.46、
 * 1000 lux 約 0.64、戶外（10000 lux）約 0.82、
 * 強烈日照才到 1.0。亮的那一端跟之前差不多，
 * 只有暗處可以再暗下去，不低於 0.1。
 */
internal fun brightnessForLux(lux: Float): Float {
    val safeLux = lux.coerceAtLeast(0f)
    val brightness = 0.1f + (log10(safeLux + 1f) / 5f) * 0.9f
    return brightness.coerceIn(0.1f, 1.0f)
}

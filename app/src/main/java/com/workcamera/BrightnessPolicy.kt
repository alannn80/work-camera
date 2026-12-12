package com.workcamera

import kotlin.math.log10

/**
 * v3.7：自動亮度政策；v3.8 下限由 0.5 改 0.4；
 * v3.9 下限再降到 0.3、曲線放緩。
 * 阿源覺得 v3.6 固定 0.9 太亮，v3.7 改成跟著環境光自動調整、
 * 下限 0.5；試用後覺得還是偏亮，v3.8 下限降到 0.4；
 * v3.8 試用後回報切到相簿／相片時反而更亮，夜間整體還是
 * 太亮、亮度容易被環境光拉高，v3.9 下限再降到 0.3，
 * 曲線分母由 4 放緩到 5，環境光拉高亮度的幅度變小。
 * 換算：brightness = clamp(0.3 + log10(lux + 1) / 5 * 0.7, 0.3, 1.0)
 * 暗處（0 lux）0.3、室內（約 100 lux）約 0.58、
 * 戶外（10000 lux）約 0.86、強烈日照才到 1.0。
 */
internal fun brightnessForLux(lux: Float): Float {
    val safeLux = lux.coerceAtLeast(0f)
    val brightness = 0.3f + (log10(safeLux + 1f) / 5f) * 0.7f
    return brightness.coerceIn(0.3f, 1.0f)
}

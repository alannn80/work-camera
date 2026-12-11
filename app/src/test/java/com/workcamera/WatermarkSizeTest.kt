package com.workcamera

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * v2.0 水印大小測試。
 *
 * 尺寸檔：小 = 中的 2/3、大 = 中的 4/3，中 = 現在的大小（預設）。
 * 橫向照片（寬大於高）的水印再乘 2/3（小三分之一），直向照片不變。
 * 完整公式：橫向 = 基準 × 尺寸檔倍率 × 2/3；直向 = 基準 × 尺寸檔倍率，
 * 基準是照片寬的 3.8%。
 */
class WatermarkSizeTest {

    @Test
    fun sizeFactors_areCorrect() {
        assertEquals(2f / 3f, WatermarkSize.SMALL.factor, 0.001f)
        assertEquals(1f, WatermarkSize.MEDIUM.factor, 0.001f)
        assertEquals(4f / 3f, WatermarkSize.LARGE.factor, 0.001f)
    }

    @Test
    fun sizeFromName_defaultsToMedium() {
        assertEquals(WatermarkSize.MEDIUM, WatermarkSize.fromName(null))
        assertEquals(WatermarkSize.MEDIUM, WatermarkSize.fromName("不存在"))
        assertEquals(WatermarkSize.SMALL, WatermarkSize.fromName("SMALL"))
        assertEquals(WatermarkSize.LARGE, WatermarkSize.fromName("LARGE"))
    }

    @Test
    fun portraitWatermark_isBaseTimesFactor() {
        // 直向照片（2304×4096）：基準 2304×0.038，不乘 2/3。
        val width = 2304
        val height = 4096
        val base = width * 0.038f
        assertEquals(base * (2f / 3f), Watermark.watermarkTextSize(width, height, WatermarkSize.SMALL), 0.01f)
        assertEquals(base, Watermark.watermarkTextSize(width, height, WatermarkSize.MEDIUM), 0.01f)
        assertEquals(base * (4f / 3f), Watermark.watermarkTextSize(width, height, WatermarkSize.LARGE), 0.01f)
    }

    @Test
    fun landscapeWatermark_isTwoThirdsSmaller() {
        // 橫向照片（4096×2304）：基準 4096×0.038，再乘 2/3（小三分之一）。
        val width = 4096
        val height = 2304
        val base = width * 0.038f
        assertEquals(base * (2f / 3f), Watermark.watermarkTextSize(width, height, WatermarkSize.MEDIUM), 0.01f)
        assertEquals(
            base * (2f / 3f) * (2f / 3f),
            Watermark.watermarkTextSize(width, height, WatermarkSize.SMALL), 0.01f
        )
        assertEquals(
            base * (4f / 3f) * (2f / 3f),
            Watermark.watermarkTextSize(width, height, WatermarkSize.LARGE), 0.01f
        )
    }

    @Test
    fun squarePhoto_isNotLandscape() {
        // 1:1 正方形：寬等於高，不算橫向，不乘 2/3。
        val base = 3000 * 0.038f
        assertEquals(base, Watermark.watermarkTextSize(3000, 3000, WatermarkSize.MEDIUM), 0.01f)
    }
}

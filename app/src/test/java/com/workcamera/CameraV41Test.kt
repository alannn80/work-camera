package com.workcamera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v4.1 回歸測試：鎖住用戶 2026-12-13 晚上的三項修改——
 * 1. 亮度下限由 0.3 降到 0.1，不低於 0.1，其他維持
 *    跟著環境光自動調整（曲線亮端跟之前差不多）。
 * 2. 預覽浮水印字體放大一倍（預覽寬 1.9% 改 3.8%），
 *    上下兩行拉近（行高壓到字體的 1.05 倍）。
 *    只改預覽，存檔照片上的水印不動。
 * 3. 設定頁「拍照聲」下面那行提示文字移除。
 * 測試在 app 模組目錄下執行。
 */
class CameraV41Test {

    private fun read(relative: String): String {
        val f = File(relative)
        assertTrue("找不到 $relative（測試需在 app 模組目錄下執行）", f.exists())
        return f.readText()
    }

    @Test
    fun brightnessFloorIsPointOne() {
        assertEquals(0.1f, brightnessForLux(0f), 0.001f)
        for (lux in listOf(-10f, 0f, 1f, 50f, 500f, 5000f, 100000f)) {
            val b = brightnessForLux(lux)
            assertTrue("lux=$lux 亮度不能低於 0.1，實際 $b", b >= 0.1f)
            assertTrue("lux=$lux 亮度不能超過 1.0，實際 $b", b <= 1.0f)
        }
        // 其他自動亮度照舊：越亮的環境，螢幕越亮。
        assertTrue(brightnessForLux(100f) > brightnessForLux(0f))
        assertTrue(brightnessForLux(10000f) > brightnessForLux(100f))
        assertEquals(0.46f, brightnessForLux(100f), 0.01f)
        assertEquals(0.82f, brightnessForLux(10000f), 0.01f)
    }

    @Test
    fun initialBrightnessIsFloorPointOne() {
        val main = read("src/main/java/com/workcamera/MainActivity.kt")
        assertTrue(
            "初始亮度（無感應器 fallback）必須是下限 0.1",
            main.contains("screenBrightness = 0.1f")
        )
        assertTrue(
            "平滑初始值必須從下限 0.1 開始",
            main.contains("var smoothed = 0.1f") &&
                main.contains("var applied = 0.1f")
        )
    }

    @Test
    fun previewWatermarkFontDoubledAndLinesCloser() {
        val src = read("src/main/java/com/workcamera/ui/CameraScreen.kt")
        assertTrue(
            "預覽浮水印字體必須放大一倍（預覽寬的 3.8%）",
            src.contains("w * 0.038f * settings.watermarkSize.factor")
        )
        assertTrue(
            "預覽浮水印不得再用舊的 1.9% 字體",
            !src.contains("w * 0.019f * settings.watermarkSize.factor")
        )
        assertTrue(
            "預覽浮水印上下行必須拉近（行高 1.05 倍）",
            src.contains("lineHeight = textSize * 1.05f")
        )
    }

    @Test
    fun settingsShutterHintRemoved() {
        val src = read("src/main/java/com/workcamera/ui/SettingsDialog.kt")
        assertTrue("設定頁仍要有拍照聲開關", src.contains("拍照聲"))
        assertTrue(
            "拍照聲下面那行提示必須移除",
            !src.contains("關掉就完全沒聲音；開著時音量約一半")
        )
    }
}

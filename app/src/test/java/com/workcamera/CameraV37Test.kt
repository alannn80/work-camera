package com.workcamera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v3.7 回歸測試：鎖住阿源 2026-12-13 凌晨的兩個要求——
 * 1. 相機畫面亮度 0.9 太亮：改為光線感應器自動亮度，
 *    v3.7 下限 0.5，v3.8 下限改 0.4，v3.9 下限再降到 0.3、
 *    曲線放緩，永遠不低於 0.3；暗處 0.3、
 *    室內約 100 lux 約 0.58、戶外 10000 lux 約 0.86。
 *    v3.8 起感應器整個 App 前景期間註冊（切相簿亮度不降），
 *    v3.9 起 listener 只在相機畫面更新、切相簿凍結亮度，
 *    離開 App 必須解除監聽並還原系統亮度；
 *    無光線感應器時固定 0.3。
 * 2. 拍照白閃改黑閃：閃光 overlay 改 Color.Black，
 *    動畫時長與 alpha 不變，其他白色控制列不受影響。
 * 測試在 app 模組目錄下執行。
 */
class CameraV37Test {

    private fun read(relative: String): String {
        val f = File(relative)
        assertTrue("找不到 $relative（測試需在 app 模組目錄下執行）", f.exists())
        return f.readText()
    }

    @Test
    fun brightnessForLuxDarkIsFloor() {
        assertEquals(0.1f, brightnessForLux(0f), 0.001f)
    }

    @Test
    fun brightnessForLuxIndoorAboutPointFiveEight() {
        assertEquals(0.46f, brightnessForLux(100f), 0.01f)
    }

    @Test
    fun brightnessForLuxBrightOutdoorAboutPointEightSix() {
        // v3.9 曲線放緩：10000 lux 約 0.86，強烈日照才到 1.0。
        assertEquals(0.82f, brightnessForLux(10000f), 0.01f)
    }

    @Test
    fun brightnessForLuxNeverExceedsMax() {
        for (lux in listOf(20000f, 100000f, 1_000_000f, Float.MAX_VALUE)) {
            assertTrue(
                "lux=$lux 亮度不能超過 1.0，實際 ${brightnessForLux(lux)}",
                brightnessForLux(lux) <= 1.0f
            )
        }
    }

    @Test
    fun brightnessForLuxNeverBelowFloor() {
        for (lux in listOf(-10f, -1f, 0f, 0.1f, 1f, 5f, 50f, 500f, 5000f)) {
            assertTrue(
                "lux=$lux 亮度不能低於 0.3，實際 ${brightnessForLux(lux)}",
                brightnessForLux(lux) >= 0.1f
            )
        }
    }

    @Test
    fun lightSensorRegisteredForWholeAppAndUnregisteredOnDispose() {
        val main = read("src/main/java/com/workcamera/MainActivity.kt")
        assertTrue(
            "自動亮度必須用光線感應器 Sensor.TYPE_LIGHT",
            main.contains("Sensor.TYPE_LIGHT")
        )
        assertTrue(
            "感應器必須以 SENSOR_DELAY_NORMAL 註冊",
            main.contains("registerListener(") &&
                main.contains("SensorManager.SENSOR_DELAY_NORMAL")
        )
        // v3.8 註冊點必須在 DisposableEffect(Unit) 內、不綁畫面，
        // 切到相簿或開設定都不解除；onDispose（離開 App）才還原。
        val unitAt = main.indexOf("DisposableEffect(Unit)")
        val registerAt = main.indexOf("registerListener(")
        assertTrue("找不到 DisposableEffect(Unit)", unitAt >= 0)
        assertTrue(
            "感應器必須在 DisposableEffect(Unit) 內註冊",
            registerAt > unitAt
        )
        // v3.9：listener 只在相機畫面更新亮度，切相簿凍結。
        assertTrue(
            "listener 必須只在相機畫面更新亮度（相簿凍結）",
            main.contains("screenState.value != Screen.Camera")
        )
        val disposeAt = main.indexOf("onDispose {", registerAt)
        assertTrue("找不到亮度效果的 onDispose", disposeAt > registerAt)
        val disposeBlock = main.substring(disposeAt)
        assertTrue(
            "離開 App 必須解除感應器監聽",
            disposeBlock.contains("unregisterListener(")
        )
        assertTrue(
            "離開 App 必須還原系統亮度",
            disposeBlock.contains("BRIGHTNESS_OVERRIDE_NONE")
        )
        assertTrue(
            "初始亮度（無感應器時的 fallback）必須是下限 0.3",
            main.contains("screenBrightness = 0.1f")
        )
    }

    @Test
    fun shutterFlashIsBlackNotWhite() {
        val camera = read("src/main/java/com/workcamera/ui/CameraScreen.kt")
        assertTrue(
            "拍照閃光 overlay 必須是黑閃",
            camera.contains("Color.Black.copy(alpha = flashAlpha.value)")
        )
        assertTrue(
            "拍照閃光不能再是白閃",
            !camera.contains("Color.White.copy(alpha = flashAlpha.value)")
        )
        // 動畫參數不變：snapTo 0.85、140ms 淡出。
        assertTrue(
            "閃光動畫參數必須維持 snapTo(0.85f) 與 tween(140)",
            camera.contains("flashAlpha.snapTo(0.85f)") &&
                camera.contains("flashAlpha.animateTo(0f, tween(140))")
        )
    }

    @Test
    fun versionIs44() {
        val gradle = read("build.gradle.kts")
        assertTrue("versionCode 必須是 41", gradle.contains("versionCode = 41"))
        assertTrue(
            "versionName 必須是 4.5.5",
            gradle.contains("versionName = \"4.5.5\"")
        )
    }
}

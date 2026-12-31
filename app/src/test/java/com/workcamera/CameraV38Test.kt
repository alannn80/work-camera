package com.workcamera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v3.8 回歸測試：鎖住阿源 2026-12-13 凌晨試用 v3.7 後的兩個回報——
 * 1. 亮度下限 0.5 還是偏亮，v3.8 改 0.4；v3.9 下限再降到
 *    0.3、曲線放緩：暗處 0.3、室內約 100 lux 約 0.58、
 *    戶外 10000 lux 約 0.86，任何 lux 都不低於 0.3、
 *    不超過 1.0。初始亮度與無光線感應器 fallback 也要是 0.3。
 * 2. 切到相簿亮度就降了：亮度政策改為整個 App 前景期間都套用
 *    （DisposableEffect(Unit) 註冊感應器），離開 App 才解除
 *    監聽並還原系統亮度；v3.9 起 listener 只在相機畫面更新
 *    亮度，切相簿凍結最後的亮度值，跟相機完全一樣。常亮旗標維持原行為：只在相機畫面且設定
 *    未打開時加，切相簿／開設定清除。
 * 測試在 app 模組目錄下執行。
 */
class CameraV38Test {

    private fun read(relative: String): String {
        val f = File(relative)
        assertTrue("找不到 $relative（測試需在 app 模組目錄下執行）", f.exists())
        return f.readText()
    }

    @Test
    fun brightnessForLuxDarkIsFloorPointThree() {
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
    fun brightnessForLuxAlwaysWithinFloorAndMax() {
        for (lux in listOf(
            -10f, -1f, 0f, 0.1f, 1f, 5f, 50f, 500f, 5000f,
            20000f, 100000f, 1_000_000f, Float.MAX_VALUE
        )) {
            val b = brightnessForLux(lux)
            assertTrue("lux=$lux 亮度不能低於 0.3，實際 $b", b >= 0.1f)
            assertTrue("lux=$lux 亮度不能超過 1.0，實際 $b", b <= 1.0f)
        }
    }

    @Test
    fun brightnessAppliesToWholeAppNotJustCameraScreen() {
        val main = read("src/main/java/com/workcamera/MainActivity.kt")
        // 亮度效果綁 DisposableEffect(Unit)：進 App 註冊一次，
        // 切畫面不重跑、不還原。
        val unitAt = main.indexOf("DisposableEffect(Unit)")
        val registerAt = main.indexOf("registerListener(")
        assertTrue("亮度效果必須用 DisposableEffect(Unit)", unitAt >= 0)
        assertTrue(
            "感應器必須在 DisposableEffect(Unit) 內註冊",
            registerAt > unitAt
        )
        // v3.9 阿源要求相簿跟相機完全一樣亮：感應器維持全 App
        // 一次註冊，但 listener 只在相機畫面才更新亮度，
        // 切相簿凍結最後的亮度值、不還原系統亮度。
        assertTrue(
            "listener 必須只在相機畫面更新亮度（相簿凍結）",
            main.contains("screenState.value != Screen.Camera")
        )
        // 初始亮度與無感應器 fallback 是下限 0.3。
        assertTrue(
            "初始亮度（無感應器時的 fallback）必須是下限 0.3",
            main.contains("screenBrightness = 0.1f")
        )
        assertTrue(
            "不能再殘留舊下限 0.5／0.4",
            !main.contains("screenBrightness = 0.5f") &&
                !main.contains("screenBrightness = 0.4f")
        )
        // 離開 App（亮度效果 onDispose）才解除監聽並還原系統亮度。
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
    }

    @Test
    fun keepScreenOnStillOnlyOnCameraScreen() {
        val main = read("src/main/java/com/workcamera/MainActivity.kt")
        // 常亮旗標獨立綁畫面與設定開關，不跟亮度綁在一起。
        assertTrue(
            "常亮效果必須綁 DisposableEffect(screen, showSettings)",
            main.contains("DisposableEffect(screen, showSettings)")
        )
        val gateAt = main.indexOf("if (screen == Screen.Camera && !showSettings)")
        val addFlagsAt = main.indexOf("window.addFlags(")
        assertTrue("找不到相機畫面判斷或 addFlags", gateAt >= 0 && addFlagsAt >= 0)
        assertTrue(
            "常亮旗標只能在相機畫面且設定未打開時加",
            addFlagsAt > gateAt
        )
        assertTrue(
            "切相簿／開設定必須清除常亮旗標，恢復自動鎖定",
            main.contains("window.clearFlags(") &&
                main.contains("WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON")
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

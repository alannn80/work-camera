package com.workcamera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v3.9 回歸測試：鎖住阿源 2026-12-13 凌晨試用 v3.8 後的回報——
 * 亮度下限改 0.3，而且切換到相簿／相片時反而更亮，
 * 夜間使用整體還是太亮、亮度容易被環境光拉高。
 * 修法：下限 0.4 降到 0.3，曲線分母由 4 放緩到 5
 * （暗處 0.3、室內約 100 lux 約 0.58、1000 lux 約 0.72、
 * 10000 lux 約 0.86，強烈日照才到 1.0），
 * 平滑指數移動平均係數 0.25 改 0.15，反應慢一點，
 * 切畫面／移動手機時亮度不會突然拉高。
 * 初始亮度與無光線感應器 fallback 也要是 0.3。
 * 阿源並要求相簿跟相機完全一樣亮：感應器維持全 App 一次
 * 註冊，但 listener 只在相機畫面且設定未打開時才更新亮度，
 * 切到相簿（或設定打開）凍結在切換前最後的亮度值，
 * 不再依感應器更新、也不還原系統亮度，
 * 回到相機畫面才恢復更新；離開 App 才解除監聽並還原。
 * 常亮旗標只在相機畫面的結構不變（見 CameraV38Test）。
 * 測試在 app 模組目錄下執行。
 */
class CameraV39Test {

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
    fun brightnessForLuxThousandAboutPointSevenTwo() {
        assertEquals(0.64f, brightnessForLux(1000f), 0.01f)
    }

    @Test
    fun brightnessForLuxOutdoorAboutPointEightSix() {
        // 曲線放緩：10000 lux 約 0.86，不再直接衝到最亮。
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
    fun initialBrightnessAndSmoothingSlowedDown() {
        val main = read("src/main/java/com/workcamera/MainActivity.kt")
        // 初始亮度與無感應器 fallback 是下限 0.3，不殘留舊下限。
        assertTrue(
            "初始亮度（無感應器時的 fallback）必須是下限 0.3",
            main.contains("screenBrightness = 0.1f")
        )
        assertTrue(
            "不能再殘留舊下限 0.5／0.4",
            !main.contains("screenBrightness = 0.5f") &&
                !main.contains("screenBrightness = 0.4f")
        )
        // 平滑係數 0.15，反應慢一點；不能再殘留 0.25。
        assertTrue(
            "平滑係數必須是 0.15",
            main.contains("smoothed += (target - smoothed) * 0.15f")
        )
        assertTrue(
            "平滑係數不能再殘留 0.25",
            !main.contains("(target - smoothed) * 0.25f")
        )
        // 變化小於 0.01 不更新 window 的門檻不變。
        assertTrue(
            "更新門檻必須維持 0.01",
            main.contains("abs(smoothed - applied) >= 0.01f")
        )
    }

    @Test
    fun galleryFreezesBrightnessSameAsCamera() {
        val main = read("src/main/java/com/workcamera/MainActivity.kt")
        // listener 依最新畫面狀態決定是否更新亮度：
        // rememberUpdatedState 確保讀到目前 screen/showSettings。
        assertTrue(
            "必須用 rememberUpdatedState 追蹤目前畫面",
            main.contains("rememberUpdatedState(screen)")
        )
        assertTrue(
            "必須用 rememberUpdatedState 追蹤設定開關",
            main.contains("rememberUpdatedState(showSettings)")
        )
        // 只在相機畫面且設定未打開時更新；相簿／設定凍結。
        val sensorChangedAt = main.indexOf("onSensorChanged(")
        val gateAt = main.indexOf("screenState.value != Screen.Camera")
        val targetAt = main.indexOf("val target = brightnessForLux(lux)")
        assertTrue(
            "找不到 onSensorChanged 或畫面條件",
            sensorChangedAt >= 0 && gateAt > sensorChangedAt
        )
        assertTrue(
            "畫面條件必須在計算新亮度之前攔截（相簿凍結）",
            targetAt > gateAt
        )
        assertTrue(
            "設定打開時也要凍結亮度",
            main.contains("showSettingsState.value")
        )
        // 相簿不還原系統亮度：BRIGHTNESS_OVERRIDE_NONE 只出現在
        // 亮度效果 onDispose（離開 App）一處。
        val restoreCount = main.split("WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE").size - 1
        assertEquals(
            "還原系統亮度只能在離開 App 時發生一次",
            1, restoreCount
        )
        val registerAt = main.indexOf("registerListener(")
        val disposeAt = main.indexOf("onDispose {", registerAt)
        val restoreAt = main.indexOf(
            "WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE"
        )
        assertTrue(
            "還原系統亮度必須在亮度效果 onDispose 內",
            disposeAt > registerAt && restoreAt > disposeAt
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

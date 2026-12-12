package com.workcamera

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v3.6 回歸測試：鎖住阿源 2026-12-13 凌晨回報的三個小問題——
 * 1. 手機自動螢幕鎖定時間到，相機也會被關掉：
 *    相機畫面顯示期間必須加 FLAG_KEEP_SCREEN_ON 保持常亮，
 *    離開相機畫面（切相簿／開設定／離開 App）必須清除，
 *    恢復手機原本的自動鎖定，不能整個 App 都常亮。
 * 2. 手機自動調整亮度時，相機畫面也會跟著暗：
 *    相機畫面顯示期間把 window 亮度固定在 0.9，
 *    離開時還原成系統預設（BRIGHTNESS_OVERRIDE_NONE），不能殘留。
 * 3. 相簿網格直向由 3 欄改 4 欄，橫向維持 5 欄，
 *    間距維持 2dp、縮圖 ContentScale.Crop 不變。
 * 測試在 app 模組目錄下執行。
 */
class CameraV36Test {

    private fun read(relative: String): String {
        val f = File(relative)
        assertTrue("找不到 $relative（測試需在 app 模組目錄下執行）", f.exists())
        return f.readText()
    }

    @Test
    fun cameraKeepsScreenOnOnlyOnCameraScreen() {
        val main = read("src/main/java/com/workcamera/MainActivity.kt")
        // 效果必須綁在畫面與設定開關上：切換時舊效果先還原、新效果再套用。
        assertTrue(
            "常亮效果必須綁 DisposableEffect(screen, showSettings)",
            main.contains("DisposableEffect(screen, showSettings)")
        )
        assertTrue(
            "只有相機畫面且設定沒打開時才套用常亮與固定亮度",
            main.contains("if (screen == Screen.Camera && !showSettings)")
        )
        assertTrue(
            "相機畫面必須加 FLAG_KEEP_SCREEN_ON 保持螢幕常亮",
            main.contains("window.addFlags(") &&
                main.contains("WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON")
        )
        // 離開相機畫面一定要還原：onDispose 裡清除常亮旗標。
        val disposeAt = main.indexOf("onDispose {")
        assertTrue("找不到 onDispose 還原區塊", disposeAt >= 0)
        val disposeBlock = main.substring(disposeAt)
        assertTrue(
            "離開相機畫面必須清除 FLAG_KEEP_SCREEN_ON，恢復自動鎖定",
            disposeBlock.contains("window.clearFlags(") &&
                disposeBlock.contains("WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON")
        )
    }

    @Test
    fun cameraBrightnessFixedAndRestored() {
        val main = read("src/main/java/com/workcamera/MainActivity.kt")
        assertTrue(
            "相機畫面亮度必須固定在 0.9，不受系統自動亮度干擾",
            main.contains("screenBrightness = 0.9f")
        )
        val disposeAt = main.indexOf("onDispose {")
        assertTrue("找不到 onDispose 還原區塊", disposeAt >= 0)
        val disposeBlock = main.substring(disposeAt)
        assertTrue(
            "離開相機畫面必須把亮度還原成系統預設，不能殘留",
            disposeBlock.contains("BRIGHTNESS_OVERRIDE_NONE")
        )
        // 固定亮度只能在相機畫面套用：套用點必須在相機判斷之後、
        // onDispose 還原區塊之前。
        val gateAt = main.indexOf("if (screen == Screen.Camera && !showSettings)")
        val applyAt = main.indexOf("screenBrightness = 0.9f")
        assertTrue(
            "固定亮度必須在相機畫面判斷內套用",
            gateAt >= 0 && applyAt > gateAt && applyAt < disposeAt
        )
    }

    @Test
    fun galleryGridFourColumnsPortraitFiveLandscape() {
        val gallery = read("src/main/java/com/workcamera/ui/GalleryScreen.kt")
        assertTrue(
            "相簿網格必須直向 4 欄、橫向 5 欄",
            gallery.contains("GridCells.Fixed(if (isLandscape) 5 else 4)")
        )
        assertTrue(
            "相簿網格間距必須維持 2dp",
            gallery.contains("Arrangement.spacedBy(2.dp)")
        )
        assertTrue(
            "縮圖必須維持 ContentScale.Crop 置中裁切填滿方格",
            gallery.contains("contentScale = ContentScale.Crop")
        )
    }

    @Test
    fun versionIs36() {
        val gradle = read("build.gradle.kts")
        assertTrue("versionCode 必須是 27", gradle.contains("versionCode = 27"))
        assertTrue(
            "versionName 必須是 3.6",
            gradle.contains("versionName = \"3.6\"")
        )
    }
}

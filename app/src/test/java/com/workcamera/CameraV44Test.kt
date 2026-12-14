package com.workcamera

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v4.4 回歸測試：設定底部加開源連結，
 * 點了用瀏覽器開 GitHub 倉庫 alannn80/work-camera。
 * 測試在 app 模組目錄下執行。
 */
class CameraV44Test {

    @Test
    fun settingsBottomHasOpenSourceLink() {
        val f = File("src/main/java/com/workcamera/ui/SettingsDialog.kt")
        assertTrue("找不到 SettingsDialog.kt（測試需在 app 模組目錄下執行）", f.exists())
        val src = f.readText()
        assertTrue("設定底部必須有開源連結文字", src.contains("開源連結"))
        assertTrue(
            "開源連結必須指向 GitHub 倉庫",
            src.contains("https://github.com/alannn80/work-camera")
        )
        assertTrue(
            "點連結必須用 ACTION_VIEW 開瀏覽器",
            src.contains("Intent.ACTION_VIEW")
        )
        // 連結要在儲存空間說明之後（設定最底部）。
        assertTrue(
            "開源連結必須在設定底部",
            src.indexOf("開源連結") > src.indexOf("已儲存")
        )
    }
}

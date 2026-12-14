package com.workcamera

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v4.3 回歸測試：保留天數最左邊加「不刪除」選項（0 天），
 * 選了照片不自動刪除。設定要存得住 0（不能被夾回 1），
 * deleteExpired 遇到 0 直接不刪。
 * 測試在 app 模組目錄下執行。
 */
class CameraV43Test {

    private fun read(relative: String): String {
        val f = File(relative)
        assertTrue("找不到 $relative（測試需在 app 模組目錄下執行）", f.exists())
        return f.readText()
    }

    @Test
    fun retentionHasNeverDeleteOptionOnLeft() {
        val src = read("src/main/java/com/workcamera/ui/SettingsDialog.kt")
        assertTrue(
            "保留天數必須從 0 開始（不刪除在最左邊）",
            src.contains("for (days in 0..7)")
        )
        assertTrue("0 天的標籤必須是「不刪除」", src.contains("\"不刪除\""))
        assertTrue(
            "選不刪除時提示必須說明不會自動刪除",
            src.contains("照片不會自動刪除")
        )
    }

    @Test
    fun retentionZeroIsStoredAndNeverDeletes() {
        val settings = read("src/main/java/com/workcamera/AppSettings.kt")
        assertTrue(
            "保留天數範圍必須包含 0，不能把不刪除夾回 1 天",
            settings.contains("coerceIn(0, 7)") &&
                !settings.contains("coerceIn(1, 7)")
        )
        val store = read("src/main/java/com/workcamera/PhotoStore.kt")
        assertTrue(
            "deleteExpired 遇到 0 必須直接不刪",
            store.contains("if (retentionDays <= 0) return 0")
        )
    }
}

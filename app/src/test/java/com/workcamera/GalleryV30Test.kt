package com.workcamera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v3.0 回歸測試：鎖住阿源 2026-12-11 22:35 回報的兩個修復點——
 * 1. 預設標籤「#巡邏拍照」移除（預設為空；手機上已存的舊預設遷移清除，
 *    只遷移一次，之後使用者自己打「#巡邏拍照」不會再被清掉）；
 * 2. 相簿格子統一 1:1、縮圖置中裁切填滿（v2.9 只改間距不夠，縮圖按原始
 *    比例顯示還是留白）。
 * 測試在 app 模組目錄下執行。
 */
class GalleryV30Test {

    private fun read(relative: String): String {
        val f = File(relative)
        assertTrue("找不到 $relative（測試需在 app 模組目錄下執行）", f.exists())
        return f.readText()
    }

    @Test
    fun defaultLabelIsEmpty() {
        assertEquals(
            "預設標籤必須是空（v3.0 起不再預設「#巡邏拍照」）",
            "", AppSettings.DEFAULT_LABEL
        )
    }

    @Test
    fun oldDefaultLabelIsMigratedToEmptyOnce() {
        // 還沒遷移過、存的是舊預設 → 清掉
        assertEquals("", AppSettings.migratedLabel("#巡邏拍照", false))
        // 已遷移過（使用者自己打的）→ 留著
        assertEquals("#巡邏拍照", AppSettings.migratedLabel("#巡邏拍照", true))
        // 其他標籤不動
        assertEquals("自訂標籤", AppSettings.migratedLabel("自訂標籤", false))
        assertEquals("自訂標籤", AppSettings.migratedLabel("自訂標籤", true))
        assertEquals("", AppSettings.migratedLabel("", false))
        assertEquals("", AppSettings.migratedLabel(null, false))
    }

    @Test
    fun labelMigrationIsWiredInGetter() {
        val src = read("src/main/java/com/workcamera/AppSettings.kt")
        assertTrue("必須保留舊預設常數供遷移比對", src.contains("OLD_DEFAULT_LABEL"))
        assertTrue("必須有一次性遷移旗標", src.contains("KEY_LABEL_V3_MIGRATED"))
        assertTrue(
            "getter 必須走 migratedLabel 遷移",
            src.contains("migratedLabel(stored, migrated)")
        )
        assertTrue(
            "遷移後必須把旗標寫回，下次讀不再重遷",
            src.contains("putBoolean(KEY_LABEL_V3_MIGRATED, true)")
        )
    }

    @Test
    fun galleryGridIsUniformSquareWithCropFill() {
        val src = read("src/main/java/com/workcamera/ui/GalleryScreen.kt")
        // 格子：每格固定 1:1 方格
        assertTrue("相簿格子必須是 1:1 方格", src.contains(".aspectRatio(1f)"))
        // 縮圖：置中裁切填滿格子，不留白
        val gridStart = src.indexOf("items(photos")
        assertTrue("找不到相簿網格項目", gridStart >= 0)
        val itemBlock = src.substring(gridStart, src.indexOf("viewing?.let", gridStart))
        assertTrue(
            "縮圖必須用 ContentScale.Crop 置中裁切填滿方格",
            itemBlock.contains("contentScale = ContentScale.Crop")
        )
        assertTrue(
            "必須 import ContentScale",
            src.contains("import androidx.compose.ui.layout.ContentScale")
        )
        // 間距維持 2dp、欄數不變
        assertTrue("相簿網格間距必須維持 2dp", src.contains("Arrangement.spacedBy(2.dp)"))
        assertTrue(
            "橫向網格必須維持 5 欄、直向 3 欄",
            src.contains("if (isLandscape) 5 else 3")
        )
    }

    @Test
    fun settingsLabelFieldStillEditable() {
        val src = read("src/main/java/com/workcamera/ui/SettingsDialog.kt")
        assertTrue("設定裡編輯標籤的功能必須保留", src.contains("水印第二行標籤"))
        assertTrue(
            "標籤存檔時必須 trim",
            src.contains("settings.watermarkLabel = watermarkLabel.trim()")
        )
        assertTrue(
            "設定欄位不得再把「#巡邏拍照」當預設值顯示",
            !src.contains("placeholder = { Text(\"#巡邏拍照\") }")
        )
    }
}

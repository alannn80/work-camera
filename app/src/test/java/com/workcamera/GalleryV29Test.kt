package com.workcamera

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v2.9 回歸測試：鎖住阿源 2026-12-11 回報的三個修復點——
 * 1. 拍完不再跳「已儲存到工作相機相簿」提示（快門聲保留）；
 * 2. 相簿網格間距改密（4dp → 2dp，直向橫向都一樣）；
 * 3. 相簿大圖與多選都有「儲存到手機相簿」，走 MediaStore、
 *    不加任何儲存權限、預設仍只存 App 內部。
 * 測試在 app 模組目錄下執行。
 */
class GalleryV29Test {

    private fun read(relative: String): String {
        val f = File(relative)
        assertTrue("找不到 $relative（測試需在 app 模組目錄下執行）", f.exists())
        return f.readText()
    }

    @Test
    fun noSavedToastAfterPhoto() {
        val src = read("src/main/java/com/workcamera/ui/CameraScreen.kt")
        assertTrue(
            "拍完不得再跳「已儲存到工作相機相簿」提示（v2.9 已拿掉）",
            !src.contains("已儲存到工作相機相簿")
        )
        assertTrue(
            "快門聲「卡扎」必須保留（拍照的回饋；v3.2 起改 SoundPool 播、音量一半）",
            src.contains("shutterSound.play()")
        )
    }

    @Test
    fun galleryGridIsDense() {
        val src = read("src/main/java/com/workcamera/ui/GalleryScreen.kt")
        val gridStart = src.indexOf("LazyVerticalGrid(")
        assertTrue("找不到相簿網格", gridStart >= 0)
        val gridEnd = src.indexOf("items(photos", gridStart)
        assertTrue("找不到網格區塊結尾", gridEnd > gridStart)
        val grid = src.substring(gridStart, gridEnd)
        assertTrue(
            "相簿網格橫向間距必須是 2dp（原 4dp 太疏，接近小米相簿的密度）",
            grid.contains("Arrangement.spacedBy(2.dp)")
        )
        assertTrue(
            "相簿網格縱向間距必須是 2dp（直向橫向都一樣密）",
            grid.substring(grid.indexOf("horizontalArrangement"))
                .contains("Arrangement.spacedBy(2.dp)")
        )
        assertTrue(
            "相簿網格不得再用 4dp 間距",
            !grid.contains("spacedBy(4.dp)")
        )
        assertTrue(
            "橫向網格必須維持 5 欄、直向 4 欄（v3.6 由 3 欄改 4 欄）",
            src.contains("if (isLandscape) 5 else 4")
        )
    }

    @Test
    fun saveToPhoneAlbumUsesMediaStoreWithoutNewPermission() {
        val src = read("src/main/java/com/workcamera/PhotoStore.kt")
        assertTrue(
            "存到手機相簿必須走 MediaStore 寫入",
            src.contains("MediaStore.Images.Media.EXTERNAL_CONTENT_URI")
        )
        assertTrue(
            "必須用 ContentResolver insert 寫入",
            src.contains("contentResolver.insert")
        )
        assertTrue(
            "檔名必須沿用原本照片檔名",
            src.contains("MediaStore.MediaColumns.DISPLAY_NAME, photo.file.name")
        )
        assertTrue(
            "寫入類型必須是 image/jpeg",
            src.contains("\"image/jpeg\"")
        )
        assertTrue(
            "不得呼叫 MediaScanner 掃描 App 內部目錄（只寫 MediaStore 那份）",
            !src.contains("MediaScannerConnection") && !src.contains("scanFile")
        )
        assertTrue(
            "多選存到手機相簿必須有回傳成功張數的版本",
            src.contains("fun saveToPhoneAlbum(context: Context, photos: List<Photo>): Int")
        )
        val manifest = read("src/main/AndroidManifest.xml")
        assertTrue(
            "不得新增 READ_EXTERNAL_STORAGE 權限（targetSdk 34 寫 MediaStore 不需要）",
            !manifest.contains("READ_EXTERNAL_STORAGE")
        )
        assertTrue(
            "不得新增 WRITE_EXTERNAL_STORAGE 權限",
            !manifest.contains("WRITE_EXTERNAL_STORAGE")
        )
        assertTrue("相機權限必須還在", manifest.contains("android.permission.CAMERA"))
    }

    @Test
    fun saveToPhoneAlbumButtonsExistSingleAndMulti() {
        val src = read("src/main/java/com/workcamera/ui/GalleryScreen.kt")
        assertTrue(
            "看大圖時必須有「儲存到手機相簿」按鈕",
            src.contains("Text(I18n.tr(\"儲存到手機相簿\"))")
        )
        assertTrue(
            "多選模式必須有「存到手機相簿」按鈕",
            src.contains("Text(I18n.tr(\"存到手機相簿\"))")
        )
        assertTrue(
            "單張存檔必須走 PhotoStore.saveToPhoneAlbum" +
                "（v3.1 起用目前滑到的那張 currentPhoto，不再是點開那張 photo）",
            src.contains("saveSingleToPhoneAlbum(currentPhoto)")
        )
        assertTrue(
            "多選存檔必須走 PhotoStore.saveToPhoneAlbum",
            src.contains("saveSelectedToPhoneAlbum()")
        )
        assertTrue(
            "存完必須跳提示說已存到手機相簿",
            src.contains("已存到手機相簿")
        )
    }

    @Test
    fun defaultSaveStillInternalOnly() {
        // v2.9：預設行為不變——拍照仍只存 App 內部，不會自動進手機相簿；
        // 只有使用者主動點「儲存到手機相簿」才走 MediaStore。
        val camera = read("src/main/java/com/workcamera/ui/CameraScreen.kt")
        assertTrue(
            "拍照流程不得自動呼叫存到手機相簿",
            !camera.contains("saveToPhoneAlbum")
        )
        val store = read("src/main/java/com/workcamera/PhotoStore.kt")
        assertTrue(
            "照片預設目錄仍是 App 內部 filesDir/photos",
            store.contains("File(context.filesDir, DIR_NAME)")
        )
    }
}

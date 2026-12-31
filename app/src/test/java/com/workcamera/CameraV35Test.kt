package com.workcamera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v3.5 回歸測試：鎖住「快門聲和白閃同步」的修復。
 * 阿源 2026-12-12 02:04 回報：v3.4 聲音有了，但都是白閃先出來、
 * 卡扎聲才跟著出來，兩個不同步。
 * 原因：白閃在按下拍照鍵的當下就觸發（takePhoto 一開始），快門聲卻
 * 等 onImageSaved（拍照＋存檔完成）才播，拍照要花時間，聲音永遠慢
 * 白閃一步。修法：快門聲移到跟 triggerFlash 同一個地方，按下的瞬
 * 間就播，不等存檔；白閃觸發點不變。開關關掉沒聲音、白閃照常。
 * 測試在 app 模組目錄下執行。
 */
class CameraV35Test {

    private fun read(relative: String): String {
        val f = File(relative)
        assertTrue("找不到 $relative（測試需在 app 模組目錄下執行）", f.exists())
        return f.readText()
    }

    @Test
    fun shutterSoundPlaysAtPressWithFlashNotOnSave() {
        // 快門聲和白閃必須在同一個地方、按下的瞬間一起觸發：
        // takePhoto 一開始先 triggerFlash()、接著立刻 shutterSound.play()，
        // 然後才 takePicture；onImageSaved 裡面不能再播（那會慢一步）。
        val camera = read("src/main/java/com/workcamera/ui/CameraScreen.kt")
        val takePhotoStart = camera.indexOf("val takePhoto: () -> Unit")
        assertTrue("找不到 takePhoto", takePhotoStart >= 0)
        val flashAt = camera.indexOf("triggerFlash()", takePhotoStart)
        val playAt = camera.indexOf("shutterSound.play()", takePhotoStart)
        val takePictureAt = camera.indexOf("capture.takePicture(", takePhotoStart)
        val onSavedAt = camera.indexOf("override fun onImageSaved", takePhotoStart)
        assertTrue("takePhoto 一開始必須觸發白閃", flashAt > takePhotoStart)
        assertTrue("快門聲必須在 takePhoto 裡播", playAt > takePhotoStart)
        assertTrue(
            "快門聲必須跟白閃在同一個地方、按下的瞬間一起出（在 triggerFlash 之後、takePicture 之前）",
            playAt > flashAt && takePictureAt > playAt
        )
        assertTrue(
            "onImageSaved 裡面不能再播快門聲（等存檔完才播會慢白閃一步）",
            onSavedAt < 0 || playAt < onSavedAt
        )
        // 按一下只播一次：整個 CameraScreen 只能有一個 shutterSound.play() 呼叫點。
        val playCount = "shutterSound.play()".toRegex().findAll(camera).count()
        assertEquals("快門聲只能有一個呼叫點（按一下播一次，不能重複播）", 1, playCount)
    }

    @Test
    fun shutterSoundStillGatedBySwitchAtPress() {
        // 開關關掉沒聲音、白閃照常：播聲音一定要看開關，白閃不能被開關擋住。
        val camera = read("src/main/java/com/workcamera/ui/CameraScreen.kt")
        val takePhotoStart = camera.indexOf("val takePhoto: () -> Unit")
        assertTrue("找不到 takePhoto", takePhotoStart >= 0)
        val switchAt = camera.indexOf("if (settings.shutterSoundEnabled)", takePhotoStart)
        val playAt = camera.indexOf("shutterSound.play()", takePhotoStart)
        val flashAt = camera.indexOf("triggerFlash()", takePhotoStart)
        assertTrue("播快門聲必須看開關", switchAt > takePhotoStart && playAt > switchAt)
        assertTrue(
            "白閃不能被拍照聲開關擋住（開關關掉白閃照常）",
            flashAt > takePhotoStart && flashAt < switchAt
        )
    }

    @Test
    fun rapidPressesStillGuarded() {
        // 連續按拍照不閃退不當機：isCapturing 防重入、takePicture 與
        // processPhoto 出錯都要放開拍照鍵（v3.3 的防護不能被這次改動弄掉）。
        val camera = read("src/main/java/com/workcamera/ui/CameraScreen.kt")
        assertTrue(
            "拍照進行中必須擋住重複按（isCapturing 防重入）",
            camera.contains("if (isCapturing) return@takePhoto")
        )
        assertTrue(
            "takePicture 同步拋錯時必須放開拍照鍵",
            camera.contains("isCapturing = false") &&
                camera.contains("Toast.makeText(") && camera.contains("拍照失敗")
        )
    }

    @Test
    fun flashStillUsesComposeScope() {
        // v3.3 的白閃修正不能被這次改動弄掉：白閃動畫必須用 Compose 的
        // scope（rememberCoroutineScope）啟動，否則又會因為沒有
        // MonotonicFrameClock 按一下就閃退。
        val camera = read("src/main/java/com/workcamera/ui/CameraScreen.kt")
        assertTrue(
            "白閃動畫必須用 rememberCoroutineScope 啟動",
            camera.contains("val flashScope = rememberCoroutineScope()") &&
                camera.contains("flashScope.launch")
        )
    }
}

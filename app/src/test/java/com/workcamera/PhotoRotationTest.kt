package com.workcamera

import android.view.Surface
import androidx.camera.core.AspectRatio as CameraXAspectRatio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 水印轉正管線的方向公式測試。
 *
 * 基準是 Camera2 官方範例的 JPEG 方向公式：
 *   jpegOrientation = (ORIENTATIONS[displayRotation] + sensorOrientation + 270) % 360
 * 其中 ORIENTATIONS：ROTATION_0->90、ROTATION_90->0、ROTATION_180->270、ROTATION_270->180。
 * jpegOrientation 就是原始照片要順時針轉幾度才正。
 *
 * 這組測試鎖住兩個環節：照片旋轉角公式、裝置方向轉顯示旋轉的對照。
 * v1.6 的 surfaceRotationFor 在橫向顛倒 180 度（90 度給 ROTATION_90、
 * 270 度給 ROTATION_270），就是被這組測試抓出來的。
 */
class PhotoRotationTest {

    private fun camera2JpegOrientation(displayRotation: Int, sensorOrientation: Int): Int {
        val base = when (displayRotation) {
            Surface.ROTATION_0 -> 90
            Surface.ROTATION_90 -> 0
            Surface.ROTATION_180 -> 270
            Surface.ROTATION_270 -> 180
            else -> error("unknown rotation")
        }
        return (base + sensorOrientation + 270) % 360
    }

    @Test
    fun photoRotation_matchesCamera2Formula_forAllOrientations() {
        val sensor = 90 // POCO F6 Pro 後鏡頭感應器方向
        val cases = mapOf(
            0 to "直立",
            90 to "橫向頂向右",
            180 to "倒立",
            270 to "橫向頂向左"
        )
        for ((deviceDegrees, name) in cases) {
            val expected = camera2JpegOrientation(
                PhotoRotation.surfaceRotationFor(deviceDegrees), sensor
            )
            assertEquals(
                "$name：照片應順時針轉 $expected 度",
                expected,
                PhotoRotation.photoRotationDegrees(sensor, deviceDegrees)
            )
        }
    }

    @Test
    fun surfaceRotation_matchesCameraXSample() {
        // CameraX 範例對照：裝置方向 90 度（頂向右）是 ROTATION_270，
        // 270 度（頂向左）是 ROTATION_90，不要寫反。
        assertEquals(Surface.ROTATION_0, PhotoRotation.surfaceRotationFor(0))
        assertEquals(Surface.ROTATION_270, PhotoRotation.surfaceRotationFor(90))
        assertEquals(Surface.ROTATION_180, PhotoRotation.surfaceRotationFor(180))
        assertEquals(Surface.ROTATION_90, PhotoRotation.surfaceRotationFor(270))
    }

    @Test
    fun effectiveCropRatio_portrait_keepsSelectedRatio() {
        // 直著拍（0 度直立、180 度倒立）：維持選的比例。
        for (deviceDegrees in listOf(0, 180)) {
            assertEquals(9 to 16, PhotoRotation.effectiveCropRatio(AspectRatio.RATIO_9_16, deviceDegrees))
            assertEquals(3 to 4, PhotoRotation.effectiveCropRatio(AspectRatio.RATIO_3_4, deviceDegrees))
            assertEquals(1 to 1, PhotoRotation.effectiveCropRatio(AspectRatio.RATIO_1_1, deviceDegrees))
        }
    }

    @Test
    fun effectiveCropRatio_landscape_swapsRatio() {
        // 橫著拍（90 度頂向右、270 度頂向左）：比例翻過來，
        // 9:16→16:9、3:4→4:3、1:1 不變，存檔照片的橫直才跟預覽一致。
        for (deviceDegrees in listOf(90, 270)) {
            assertEquals(16 to 9, PhotoRotation.effectiveCropRatio(AspectRatio.RATIO_9_16, deviceDegrees))
            assertEquals(4 to 3, PhotoRotation.effectiveCropRatio(AspectRatio.RATIO_3_4, deviceDegrees))
            assertEquals(1 to 1, PhotoRotation.effectiveCropRatio(AspectRatio.RATIO_1_1, deviceDegrees))
        }
    }

    @Test
    fun displayRotation_roundTripsWithSurfaceRotation() {
        // v2.3：存檔當下的旋轉角改用系統顯示旋轉重算，deviceDegreesFromDisplayRotation
        // 是 surfaceRotationFor 的反函式——兩個方向來回換算要回到原本的度數，
        // 否則存檔重算會轉錯方向（v1.7 的對照寫反就是這種錯誤）。
        for (deviceDegrees in listOf(0, 90, 180, 270)) {
            val displayRotation = PhotoRotation.surfaceRotationFor(deviceDegrees)
            assertEquals(
                "顯示旋轉 $displayRotation 應對回裝置方向 $deviceDegrees",
                deviceDegrees,
                PhotoRotation.deviceDegreesFromDisplayRotation(displayRotation)
            )
        }
        // 明確對照：ROTATION_270 是裝置 90 度（橫向頂向右），
        // ROTATION_90 是裝置 270 度（橫向頂向左），不要寫反。
        assertEquals(90, PhotoRotation.deviceDegreesFromDisplayRotation(Surface.ROTATION_270))
        assertEquals(270, PhotoRotation.deviceDegreesFromDisplayRotation(Surface.ROTATION_90))
        assertEquals(0, PhotoRotation.deviceDegreesFromDisplayRotation(Surface.ROTATION_0))
        assertEquals(180, PhotoRotation.deviceDegreesFromDisplayRotation(Surface.ROTATION_180))
    }

    @Test
    fun cropRatioForBitmap_landscapePhoto_flipsRatio() {
        // v2.3：轉正後照片是橫的（寬>高），裁切比例要翻過來——
        // 橫拍選 3:4 要裁 4:3、選 9:16 要裁 16:9、1:1 不變。
        // 方向以照片本身寬高為準，不靠感應器度數（感應器在快門當下可能是舊值）。
        assertEquals(4 to 3, PhotoRotation.cropRatioForBitmap(AspectRatio.RATIO_3_4, 1728, 1296))
        assertEquals(16 to 9, PhotoRotation.cropRatioForBitmap(AspectRatio.RATIO_9_16, 1728, 1296))
        assertEquals(1 to 1, PhotoRotation.cropRatioForBitmap(AspectRatio.RATIO_1_1, 1728, 1296))
        // 轉正後照片若是直向（例如舊版轉錯 90 度後變成 1296×1728），
        // 就維持選的比例——裁切跟照片本身的橫直走，不跟感應器走。
        assertEquals(3 to 4, PhotoRotation.cropRatioForBitmap(AspectRatio.RATIO_3_4, 1296, 1728))
        assertEquals(9 to 16, PhotoRotation.cropRatioForBitmap(AspectRatio.RATIO_9_16, 1296, 1728))
        // 實際案例（19:50 影片，橫拍 9:16 存成 1296×729）：來源 1728×1296、
        // 正確轉 180 度後仍是橫的 1728×1296，裁 16:9 應得 1728×972；
        // 之前感應器舊值讓照片轉錯 90 度變直向 1296×1728、又按 16:9 裁，
        // 才存成 1296×729。
        assertEquals(16 to 9, PhotoRotation.cropRatioForBitmap(AspectRatio.RATIO_9_16, 1728, 1296))
    }

    @Test
    fun cropRatioForBitmap_portraitPhoto_keepsSelectedRatio() {
        // 轉正後照片是直的（高>寬），維持選的比例。
        assertEquals(9 to 16, PhotoRotation.cropRatioForBitmap(AspectRatio.RATIO_9_16, 1296, 1728))
        assertEquals(3 to 4, PhotoRotation.cropRatioForBitmap(AspectRatio.RATIO_3_4, 1296, 1728))
        assertEquals(1 to 1, PhotoRotation.cropRatioForBitmap(AspectRatio.RATIO_1_1, 1296, 1728))
        // 正方形照片當直向處理（維持選的比例）。
        assertEquals(3 to 4, PhotoRotation.cropRatioForBitmap(AspectRatio.RATIO_3_4, 1000, 1000))
        assertEquals(9 to 16, PhotoRotation.cropRatioForBitmap(AspectRatio.RATIO_9_16, 1000, 1000))
    }

    @Test
    fun uprightSizeAfterExif_matchesDisplayOrientation() {
        // v2.6：EXIF 轉正後照片的橫直必須跟螢幕一致——橫向顯示旋轉
        // （ROTATION_90／ROTATION_270）轉正後是橫的，直向顯示旋轉
        // （ROTATION_0／ROTATION_180）轉正後是直的。來源 1728×1296
        // （感應器方向、橫的）。方向從源頭（顯示旋轉驅動的 targetRotation）
        // 就對，不再事後比橫直補轉。
        assertEquals(1296 to 1728, PhotoRotation.uprightSizeAfterExif(Surface.ROTATION_0, 1728, 1296))
        assertEquals(1728 to 1296, PhotoRotation.uprightSizeAfterExif(Surface.ROTATION_90, 1728, 1296))
        assertEquals(1296 to 1728, PhotoRotation.uprightSizeAfterExif(Surface.ROTATION_180, 1728, 1296))
        assertEquals(1728 to 1296, PhotoRotation.uprightSizeAfterExif(Surface.ROTATION_270, 1728, 1296))
    }

    @Test
    fun savedSizeV26_endToEnd_fourDisplayRotationsThreeRatios() {
        // v2.6 端到端：四個顯示旋轉 × 三個比例。顯示旋轉決定 targetRotation、
        // 寫進 EXIF、解碼轉正、再按「選的比例＋顯示旋轉」裁切（v2.7 改法，
        // 不再看轉正後照片本身的橫直；期待值跟 v2.6 同一個）。
        // 直向顯示旋轉（ROTATION_0／ROTATION_180）：存成直向、內容是正的。
        for (rotation in listOf(Surface.ROTATION_0, Surface.ROTATION_180)) {
            assertEquals(972 to 1728, PhotoRotation.savedSizeV26(AspectRatio.RATIO_9_16, rotation, 1728, 1296))
            assertEquals(1296 to 1728, PhotoRotation.savedSizeV26(AspectRatio.RATIO_3_4, rotation, 1728, 1296))
            assertEquals(1296 to 1296, PhotoRotation.savedSizeV26(AspectRatio.RATIO_1_1, rotation, 1728, 1296))
            val (w, h) = PhotoRotation.savedSizeV26(AspectRatio.RATIO_3_4, rotation, 1728, 1296)
            assertTrue("直向顯示旋轉時 3:4 必須存成直向", w < h)
        }
        // 橫向顯示旋轉（ROTATION_90／ROTATION_270）：存成橫向、內容是正的。
        for (rotation in listOf(Surface.ROTATION_90, Surface.ROTATION_270)) {
            assertEquals(1728 to 972, PhotoRotation.savedSizeV26(AspectRatio.RATIO_9_16, rotation, 1728, 1296))
            assertEquals(1728 to 1296, PhotoRotation.savedSizeV26(AspectRatio.RATIO_3_4, rotation, 1728, 1296))
            assertEquals(1296 to 1296, PhotoRotation.savedSizeV26(AspectRatio.RATIO_1_1, rotation, 1728, 1296))
            val (w, h) = PhotoRotation.savedSizeV26(AspectRatio.RATIO_3_4, rotation, 1728, 1296)
            assertTrue("橫向顯示旋轉時 3:4 必須存成橫向", w > h)
        }
        // 實際案例（20:58:28，橫拍 9:16）：顯示旋轉橫向，存成 1728×972
        // 橫向、內容是正的——不再是 v2.5 防呆補轉後的歪內容（框橫、內容橫躺）。
        assertEquals(
            1728 to 972,
            PhotoRotation.savedSizeV26(AspectRatio.RATIO_9_16, Surface.ROTATION_270, 1728, 1296)
        )
    }

    @Test
    fun savedSizeV27_portrait916_withLandscapeBitmap_stillPortrait() {
        // v2.7 實機 bug（21:22:24 那張）：直拍 9:16，解碼後點陣圖是橫的
        // （1728×1296）。舊寫法看點陣圖是橫的就翻成 16:9、存成橫向。
        // 新寫法裁切比例只看顯示旋轉（直向），點陣圖再橫也裁成 9:16 直向。
        // 點陣圖是橫的、顯示旋轉是直向，裁出來比點陣圖直向時小
        // （1728×1296 的點陣圖裁 9:16 直向是 729×1296），框是正確的直向。
        val (w, h) = PhotoRotation.savedSizeV27(
            AspectRatio.RATIO_9_16, Surface.ROTATION_0, 1728, 1296
        )
        assertEquals(729 to 1296, w to h)
        assertTrue("直拍 9:16 即使點陣圖是橫的，也必須存成直向", w < h)
        // 3:4 直拍同理：點陣圖是橫的，也要裁成 3:4 直向（不是 4:3 橫向）。
        assertEquals(
            972 to 1296,
            PhotoRotation.savedSizeV27(AspectRatio.RATIO_3_4, Surface.ROTATION_0, 1728, 1296)
        )
        // 1:1 直拍：點陣圖是橫的，裁成正方形。
        assertEquals(
            1296 to 1296,
            PhotoRotation.savedSizeV27(AspectRatio.RATIO_1_1, Surface.ROTATION_0, 1728, 1296)
        )
        // 反方向發散：橫拍、點陣圖卻是直的，也要裁成橫向。
        assertEquals(
            1296 to 729,
            PhotoRotation.savedSizeV27(AspectRatio.RATIO_9_16, Surface.ROTATION_90, 1296, 1728)
        )
    }

    @Test
    fun savedSizeV27_endToEnd_fourDisplayRotationsThreeRatios() {
        // v2.7 端到端：四個顯示旋轉 × 三個比例。裁切比例只看選的比例＋
        // 顯示旋轉，不看點陣圖本身的橫直。點陣圖橫直跟顯示旋轉一致時，
        // 結果跟 v2.6 模型同一個。
        for (rotation in listOf(Surface.ROTATION_0, Surface.ROTATION_180)) {
            // 直向：點陣圖直向 1296×1728。
            assertEquals(972 to 1728, PhotoRotation.savedSizeV27(AspectRatio.RATIO_9_16, rotation, 1296, 1728))
            assertEquals(1296 to 1728, PhotoRotation.savedSizeV27(AspectRatio.RATIO_3_4, rotation, 1296, 1728))
            assertEquals(1296 to 1296, PhotoRotation.savedSizeV27(AspectRatio.RATIO_1_1, rotation, 1296, 1728))
            val (w, h) = PhotoRotation.savedSizeV27(AspectRatio.RATIO_9_16, rotation, 1296, 1728)
            assertTrue("直向顯示旋轉時 9:16 必須存成直向", w < h)
        }
        for (rotation in listOf(Surface.ROTATION_90, Surface.ROTATION_270)) {
            // 橫向：點陣圖橫向 1728×1296。
            assertEquals(1728 to 972, PhotoRotation.savedSizeV27(AspectRatio.RATIO_9_16, rotation, 1728, 1296))
            assertEquals(1728 to 1296, PhotoRotation.savedSizeV27(AspectRatio.RATIO_3_4, rotation, 1728, 1296))
            assertEquals(1296 to 1296, PhotoRotation.savedSizeV27(AspectRatio.RATIO_1_1, rotation, 1728, 1296))
            val (w, h) = PhotoRotation.savedSizeV27(AspectRatio.RATIO_9_16, rotation, 1728, 1296)
            assertTrue("橫向顯示旋轉時 9:16 必須存成橫向", w > h)
        }
    }

    @Test
    fun savedSize_endToEnd_fourDirectionsThreeRatios() {
        // v2.4 端到端換算：四個方向 × 三個比例，模擬 processPhoto 自動翻轉開著
        // 的完整管線（轉正→按轉正後照片本身的橫直裁切）。來源是感應器方向的
        // 橫向照片 1728×1296（後鏡頭感應器方向 90 度）。
        // 直立（0 度）：轉 90 度變直向 1296×1728，再按選的比例裁。
        assertEquals(972 to 1728, PhotoRotation.savedSize(AspectRatio.RATIO_9_16, 0, 1728, 1296))
        assertEquals(1296 to 1728, PhotoRotation.savedSize(AspectRatio.RATIO_3_4, 0, 1728, 1296))
        assertEquals(1296 to 1296, PhotoRotation.savedSize(AspectRatio.RATIO_1_1, 0, 1728, 1296))
        // 橫向頂向右（90 度）：轉 180 度仍是橫向 1728×1296，比例翻過來裁。
        assertEquals(1728 to 972, PhotoRotation.savedSize(AspectRatio.RATIO_9_16, 90, 1728, 1296))
        assertEquals(1728 to 1296, PhotoRotation.savedSize(AspectRatio.RATIO_3_4, 90, 1728, 1296))
        assertEquals(1296 to 1296, PhotoRotation.savedSize(AspectRatio.RATIO_1_1, 90, 1728, 1296))
        // 倒立（180 度）：轉 270 度變直向，跟直立同一個結果。
        assertEquals(972 to 1728, PhotoRotation.savedSize(AspectRatio.RATIO_9_16, 180, 1728, 1296))
        assertEquals(1296 to 1728, PhotoRotation.savedSize(AspectRatio.RATIO_3_4, 180, 1728, 1296))
        assertEquals(1296 to 1296, PhotoRotation.savedSize(AspectRatio.RATIO_1_1, 180, 1728, 1296))
        // 橫向頂向左（270 度）：不轉、仍是橫向 1728×1296，比例翻過來裁。
        assertEquals(1728 to 972, PhotoRotation.savedSize(AspectRatio.RATIO_9_16, 270, 1728, 1296))
        assertEquals(1728 to 1296, PhotoRotation.savedSize(AspectRatio.RATIO_3_4, 270, 1728, 1296))
        assertEquals(1296 to 1296, PhotoRotation.savedSize(AspectRatio.RATIO_1_1, 270, 1728, 1296))
        // 橫直結論：橫拍（90／270 度）存出來的照片一定是橫向（寬>高，
        // 1:1 除外是正方形），直拍（0／180 度）一定是直向（高>寬）。
        for (deviceDegrees in listOf(90, 270)) {
            val (w, h) = PhotoRotation.savedSize(AspectRatio.RATIO_3_4, deviceDegrees, 1728, 1296)
            assertTrue("橫拍 3:4 必須存成橫向", w > h)
        }
        for (deviceDegrees in listOf(0, 180)) {
            val (w, h) = PhotoRotation.savedSize(AspectRatio.RATIO_3_4, deviceDegrees, 1728, 1296)
            assertTrue("直拍 3:4 必須存成直向", w < h)
        }
    }

    @Test
    fun exifRotationDegrees_mapsAllOrientations() {
        // v2.5：轉正以 EXIF 方向標籤為準，先把標籤換算成順時針轉角。
        assertEquals(0, PhotoRotation.exifRotationDegrees(androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL))
        assertEquals(90, PhotoRotation.exifRotationDegrees(androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_90))
        assertEquals(180, PhotoRotation.exifRotationDegrees(androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_180))
        assertEquals(270, PhotoRotation.exifRotationDegrees(androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_270))
        // 鏡像類只取旋轉部分（CameraX 後鏡頭不會寫鏡像標籤，防呆而已）。
        assertEquals(90, PhotoRotation.exifRotationDegrees(androidx.exifinterface.media.ExifInterface.ORIENTATION_TRANSPOSE))
        assertEquals(270, PhotoRotation.exifRotationDegrees(androidx.exifinterface.media.ExifInterface.ORIENTATION_TRANSVERSE))
        assertEquals(0, PhotoRotation.exifRotationDegrees(androidx.exifinterface.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL))
        assertEquals(180, PhotoRotation.exifRotationDegrees(androidx.exifinterface.media.ExifInterface.ORIENTATION_FLIP_VERTICAL))
    }

    @Test
    fun cameraXAspectRatio_rotationDoesNotChangePreviewRatio() {
        // v2.8：轉向不用重綁的前提——CameraX 的目標比例跟方向無關，
        // 直向 9:16 跟橫向 16:9 都是 RATIO_16_9，3:4 跟 4:3 都是 RATIO_4_3。
        // 轉向只改 targetRotation，預覽比例不變，所以綁定不用重跑。
        for (ratio in AspectRatio.values()) {
            val portrait = PhotoRotation.cameraXAspectRatio(ratio, 0)
            assertEquals(portrait, PhotoRotation.cameraXAspectRatio(ratio, 90))
            assertEquals(portrait, PhotoRotation.cameraXAspectRatio(ratio, 180))
            assertEquals(portrait, PhotoRotation.cameraXAspectRatio(ratio, 270))
        }
    }

    @Test
    fun cameraXAspectRatio_matchesEffectiveCropRatio() {
        // v2.2：預覽的 CameraX 比例要跟存檔裁切的有效比例一致。
        // CameraX 只有 16:9 和 4:3（不分橫直，方向由 targetRotation 決定），
        // 取長邊／短邊最接近的那一個；1:1 沒有完全對應的，就取最接近的 4:3。
        for (deviceDegrees in listOf(0, 180)) {
            assertEquals(
                CameraXAspectRatio.RATIO_16_9,
                PhotoRotation.cameraXAspectRatio(AspectRatio.RATIO_9_16, deviceDegrees)
            )
            assertEquals(
                CameraXAspectRatio.RATIO_4_3,
                PhotoRotation.cameraXAspectRatio(AspectRatio.RATIO_3_4, deviceDegrees)
            )
            assertEquals(
                CameraXAspectRatio.RATIO_4_3,
                PhotoRotation.cameraXAspectRatio(AspectRatio.RATIO_1_1, deviceDegrees)
            )
        }
        for (deviceDegrees in listOf(90, 270)) {
            assertEquals(
                CameraXAspectRatio.RATIO_16_9,
                PhotoRotation.cameraXAspectRatio(AspectRatio.RATIO_9_16, deviceDegrees)
            )
            assertEquals(
                CameraXAspectRatio.RATIO_4_3,
                PhotoRotation.cameraXAspectRatio(AspectRatio.RATIO_3_4, deviceDegrees)
            )
            assertEquals(
                CameraXAspectRatio.RATIO_4_3,
                PhotoRotation.cameraXAspectRatio(AspectRatio.RATIO_1_1, deviceDegrees)
            )
        }
    }
}

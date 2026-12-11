package com.workcamera

import android.view.Surface
import androidx.exifinterface.media.ExifInterface

/**
 * 拍照方向換算（純函式，可單元測試，見 PhotoRotationTest）。
 *
 * 背景：後鏡頭感應器方向一般是 90 度，原始照片像素永遠是感應器方向，
 * 要順時針轉 (感應器方向 + 裝置方向) 度內容才正。這個公式以 Camera2
 * 官方範例的 JPEG 方向公式逐項核對過（直立 90、橫向頂向右 180、
 * 倒立 270、橫向頂向左 0，四個方向都一致）。
 *
 * v1.6  audit 發現的真正 bug：surfaceRotationFor 的對照顛倒了——
 * 裝置方向 90 度（手機頂向右）時，顯示旋轉應為 ROTATION_270，
 * v1.6 卻給 ROTATION_90；270 度時反之。兩邊差 180 度，導致 CameraX
 * 的 targetRotation 在橫向時是錯的，寫進中間檔的 EXIF 方向標籤也錯
 * 180 度。雖然 processPhoto 目前忽略 EXIF、直接用感應器角度轉正，
 * 最終照片不受影響，但這是管線裡貨真價實的錯誤環節：EXIF 備用路徑
 * （rotationDegrees 為 -1 時）會跟著錯，且在少數 HAL 會依 targetRotation
 * 實際旋轉 JPEG 像素的裝置上會造成二次旋轉。v1.7 已修正為 CameraX
 * 範例的對照，並以單元測試鎖住。
 */
object PhotoRotation {

    /** 後鏡頭照片要順時針轉幾度，內容才正。 */
    fun photoRotationDegrees(sensorOrientation: Int, deviceDegrees: Int): Int =
        ((sensorOrientation + deviceDegrees) % 360 + 360) % 360

    /**
     * 裝置方向（OrientationEventListener 度數：0 直立、90 頂向右、
     * 180 倒立、270 頂向左）轉成顯示旋轉常數，給 CameraX 的 targetRotation 用。
     * 注意：90 度是 ROTATION_270、270 度是 ROTATION_90，不要寫反。
     */
    fun surfaceRotationFor(deviceDegrees: Int): Int = when (deviceDegrees) {
        90 -> Surface.ROTATION_270
        180 -> Surface.ROTATION_180
        270 -> Surface.ROTATION_90
        else -> Surface.ROTATION_0
    }

    /**
     * 拍照當下手機是不是橫著拿（裝置方向 90 或 270 度）。
     * 跟水印轉正用同一個方向來源（OrientationEventListener 的度數）。
     */
    fun isLandscape(deviceDegrees: Int): Boolean =
        deviceDegrees == 90 || deviceDegrees == 270

    /**
     * 實際裁切比例：直著拍維持選的比例；橫著拍把比例翻過來
     * （9:16→16:9、3:4→4:3、1:1 不變），存檔照片的橫直才跟預覽一致。
     * v1.8 之前比例是固定直向定義，橫著拍選 9:16 還是裁成直向 9:16，
     * 存出來的照片是直的、跟橫向預覽對不上（v1.9 修）。
     * 回傳 (寬比例, 高比例)。
     */
    fun effectiveCropRatio(selected: AspectRatio, deviceDegrees: Int): Pair<Int, Int> =
        if (isLandscape(deviceDegrees)) selected.heightRatio to selected.widthRatio
        else selected.widthRatio to selected.heightRatio

    /**
     * 系統顯示旋轉（Surface.ROTATION_*）轉回 OrientationEventListener 度數。
     * surfaceRotationFor 的反函式：ROTATION_270↔90 度（頂向右）、
     * ROTATION_90↔270 度（頂向左）。存檔時用系統顯示旋轉
     * （WindowManager 維護、一定最新）算旋轉角，不要用感應器
     * listener 的舊值——v2.3 的教訓：橫拍時 listener 的值在按下快門
     * 當下還是直向 0 度，轉正少轉 90 度，照片被裁成直向比例再橫切，
     * 存成 1296×729 這種小尺寸。
     */
    fun deviceDegreesFromDisplayRotation(displayRotation: Int): Int = when (displayRotation) {
        Surface.ROTATION_90 -> 270
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 90
        else -> 0
    }

    /**
     * 依轉正後照片本身的橫直決定裁切比例（v2.3）。
     * 注意：v2.7 起存檔裁切不再用這個函式決定比例——實機上解碼後點陣圖的橫直
     * 可能跟顯示旋轉不一致（9:16 直拍解碼後點陣圖就是橫的，CameraX/HAL 在
     * 預覽 RATIO_16_9 時交出來的 JPEG 像素方向跟 3:4／1:1 不一樣），用它決定
     * 比例會把直拍 9:16 存成橫向（21:22:24 那張）。存檔改跟預覽用同一個比例
     * （effectiveCropRatio，選的比例＋顯示旋轉）。這個函式只留給 v2.4 的
     * savedSize 模型與它的測試參考。
     */
    fun cropRatioForBitmap(selected: AspectRatio, bitmapWidth: Int, bitmapHeight: Int): Pair<Int, Int> =
        if (bitmapWidth > bitmapHeight) selected.heightRatio to selected.widthRatio
        else selected.widthRatio to selected.heightRatio

    /**
     * EXIF 轉正後的照片尺寸（v2.6）：CameraX 把顯示旋轉驅動的 targetRotation
     * 寫進 EXIF（顯示旋轉是系統值，螢幕轉了它一定是對的）；解碼時按 EXIF
     * 轉正。回傳轉正後點陣圖的 (寬, 高)。來源照片永遠是感應器方向
     * （橫的，寬>高）。方向從源頭就對，轉正後照片的橫直一定跟螢幕一致，
     * 不再需要事後比橫直補轉（v2.5 的防呆只比框的橫直就轉點陣圖，
     * 20:58:28 那張就是這樣被轉歪的——框是橫的、內容橫躺）。
     */
    fun uprightSizeAfterExif(
        displayRotation: Int,
        sourceWidth: Int,
        sourceHeight: Int,
        sensorOrientation: Int = 90
    ): Pair<Int, Int> {
        val deviceDegrees = deviceDegreesFromDisplayRotation(displayRotation)
        val exifRotation = photoRotationDegrees(sensorOrientation, deviceDegrees)
        return if (exifRotation == 90 || exifRotation == 270) sourceHeight to sourceWidth
        else sourceWidth to sourceHeight
    }

    /**
     * v2.6 端到端換算：顯示旋轉 → targetRotation → EXIF → 解碼轉正 →
     * 按「選的比例＋顯示旋轉」（預覽用的同一個比例）裁切。回傳存檔照片的 (寬, 高)。
     * 橫向顯示旋轉存成橫向、內容是正的；直向顯示旋轉存成直向。
     * v2.7 修正：裁切比例不再看轉正後點陣圖本身的橫直（cropRatioForBitmap）——
     * 實機上 9:16 直拍解碼後點陣圖是橫的（CameraX/HAL 在預覽 RATIO_16_9 時
     * 交出來的 JPEG 像素方向跟 3:4／1:1 不一樣），舊寫法看點陣圖是橫的就翻成
     * 16:9，直拍 9:16 存成橫向。預覽用的就是 effectiveCropRatio，存檔跟預覽
     * 用同一個比例，預覽跟照片永遠一致。
     */
    fun savedSizeV26(
        selected: AspectRatio,
        displayRotation: Int,
        sourceWidth: Int,
        sourceHeight: Int,
        sensorOrientation: Int = 90
    ): Pair<Int, Int> {
        val (w, h) = uprightSizeAfterExif(
            displayRotation, sourceWidth, sourceHeight, sensorOrientation
        )
        return savedSizeV27(selected, displayRotation, w, h)
    }

    /**
     * v2.7 端到端換算（新管線）：按「選的比例＋顯示旋轉」裁切。
     * uprightWidth/uprightHeight 是解碼轉正後點陣圖的實際寬高——實機上它
     * 可能跟顯示旋轉不一致（9:16 直拍解碼後就是橫的），裁切比例只看顯示旋轉、
     * 不看點陣圖本身的橫直。直拍 9:16（顯示旋轉直向）即使點陣圖是橫的，
     * 也裁成 9:16 直向；橫拍 9:16 裁成 16:9 橫向。
     * 點陣圖是橫的、顯示旋轉是直向時，裁出來會比點陣圖直向時小
     * （例如 1728×1296 的點陣圖裁 9:16 直向是 729×1296），框是正確的直向，
     * 只是有效像素少了——那是 CameraX/HAL 交出橫向點陣圖的代價，框不能錯。
     */
    fun savedSizeV27(
        selected: AspectRatio,
        displayRotation: Int,
        uprightWidth: Int,
        uprightHeight: Int
    ): Pair<Int, Int> {
        val deviceDegrees = deviceDegreesFromDisplayRotation(displayRotation)
        val (wRatio, hRatio) = effectiveCropRatio(selected, deviceDegrees)
        val target = wRatio.toFloat() / hRatio
        val current = uprightWidth.toFloat() / uprightHeight
        if (kotlin.math.abs(current - target) < 0.01f) return uprightWidth to uprightHeight
        return if (current > target) {
            (uprightHeight * target).toInt() to uprightHeight
        } else {
            uprightWidth to (uprightWidth / target).toInt()
        }
    }

    /**
     * 端到端換算（v2.4，純函式、供單元測試）：模擬 processPhoto 在自動翻轉
     * 開著時的完整管線——先按感應器方向＋裝置方向轉正，再按轉正後照片
     * 本身的橫直裁切。回傳存檔照片的 (寬, 高)。
     * 來源照片永遠是感應器方向（橫的，寬>高）；轉 90／270 度會換寬高，
     * 轉 0／180 度不換；裁切數學跟 Watermark.cropToRatio 同一套。
     */
    fun savedSize(
        selected: AspectRatio,
        deviceDegrees: Int,
        sourceWidth: Int,
        sourceHeight: Int,
        sensorOrientation: Int = 90
    ): Pair<Int, Int> {
        val rotation = photoRotationDegrees(sensorOrientation, deviceDegrees)
        val (uprightW, uprightH) =
            if (rotation == 90 || rotation == 270) sourceHeight to sourceWidth
            else sourceWidth to sourceHeight
        val (wRatio, hRatio) = cropRatioForBitmap(selected, uprightW, uprightH)
        val target = wRatio.toFloat() / hRatio
        val current = uprightW.toFloat() / uprightH
        if (kotlin.math.abs(current - target) < 0.01f) return uprightW to uprightH
        return if (current > target) {
            (uprightH * target).toInt() to uprightH
        } else {
            uprightW to (uprightW / target).toInt()
        }
    }

    /**
     * EXIF 方向標籤對應的順時針旋轉角（v2.5）：把照片轉正要轉幾度。
     * 鏡像類（TRANSPOSE／TRANSVERSE／FLIP_*）只取旋轉部分——
     * CameraX 後鏡頭不會寫鏡像標籤，這裡只是防呆。
     */
    fun exifRotationDegrees(orientation: Int): Int = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90,
        ExifInterface.ORIENTATION_TRANSPOSE -> 90
        ExifInterface.ORIENTATION_ROTATE_180,
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180
        ExifInterface.ORIENTATION_ROTATE_270,
        ExifInterface.ORIENTATION_TRANSVERSE -> 270
        else -> 0
    }

    /**
     * 預覽要用的 CameraX 比例（v2.2，所見即所得）：
     * 預覽的目標比例必須跟存檔裁切的有效比例一致，不然預覽跟照片永遠對不上
     * （橫拍 3:4 時預覽是整個感光元件的 16:9、照片卻裁成 4:3，看起來更窄；
     * 直拍 3:4／1:1 時預覽被 FILL_CENTER 裁過、照片反而更寬）。
     * CameraX 只有 RATIO_16_9 和 RATIO_4_3 兩種，取長邊／短邊的比、
     * 選最接近的那一個；1:1 沒有完全對應的，就取最接近的 RATIO_4_3
     * （預覽會比照片寬一點點，但比之前整個 16:9 接近得多）。
     * 注意：比例不分橫直（直向 9:16 和橫向 16:9 都是 RATIO_16_9），
     * 方向由 targetRotation 決定。
     */
    fun cameraXAspectRatio(selected: AspectRatio, deviceDegrees: Int): Int {
        val (w, h) = effectiveCropRatio(selected, deviceDegrees)
        val longOverShort = maxOf(w, h).toFloat() / minOf(w, h)
        val dist169 = kotlin.math.abs(longOverShort - 16f / 9f)
        val dist43 = kotlin.math.abs(longOverShort - 4f / 3f)
        return if (dist169 < dist43) androidx.camera.core.AspectRatio.RATIO_16_9
        else androidx.camera.core.AspectRatio.RATIO_4_3
    }
}

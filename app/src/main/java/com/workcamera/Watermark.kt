package com.workcamera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.util.Size
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 拍照後處理：先把照片轉正（水印文字永遠正向可讀），
 * 再按選的比例置中裁切，最後壓上兩行黃色水印，寫回同一檔案，
 * 並把 EXIF 方向重設為正常，避免看圖軟體再多轉一次。
 *
 * 水印第一行是「2026年12月11日 星期五 04:47:13」，
 * 第二行是自訂標籤（v3.0 起預設為空；
 * 留空就不顯示第二行）。
 *
 * autoRotate 關掉時不做轉正，照原始方向壓水印。
 *
 * 轉正方向以 JPEG 的 EXIF 方向標籤為準（v2.5）：CameraX 拍照時把
 * targetRotation 寫進 EXIF。v2.6 起 targetRotation 改以顯示旋轉
 * （系統值，螢幕轉了它一定是對的）驅動、顯示旋轉一變就重新綁定，
 * 不再用感應器 listener 的值——感應器在實機上連續多版都不可靠
 * （快門當下還是舊值）。方向從源頭就對，解碼按 EXIF 轉正後內容
 * 一定是正的；v2.5 那個「框的橫直跟螢幕對不上就補轉 90 度」的防呆
 * 已拿掉——只比框的橫直就轉點陣圖，一定會把內容轉歪
 * （20:58:28 那張：框是橫的、內容橫躺）。
 * v2.7：裁切比例以「選的比例＋顯示旋轉」（預覽用的同一個比例）決定，
 * 不再看解碼後點陣圖本身的橫直。9:16 直拍在實機上解碼後點陣圖是橫的
 * （CameraX/HAL 在預覽 RATIO_16_9 時交出來的 JPEG 像素方向跟 3:4／1:1
 * 不一樣），舊寫法看點陣圖是橫的就翻成 16:9，直拍 9:16 存成橫向。
 * 存檔水印的位置、大小、自動翻轉跟著設定走（預設右上），v2.6 不動；
 * 預覽水印另外固定放上面中間（見 CameraScreen.WatermarkPreviewOverlay），
 * 兩邊不再跟同一個位置設定走。預覽水印可以手動拖動（v2.7 新需求），
 * 拖動位置只影響預覽，不影響存檔水印。
 */
object Watermark {

    fun processPhoto(
        file: File,
        takenAtMillis: Long,
        aspectRatio: AspectRatio,
        watermarkEnabled: Boolean,
        label: String,
        position: WatermarkPosition,
        autoRotate: Boolean = true,
        // 拍照當下的裝置方向（顯示旋轉轉回的度數，跟水印轉正同一個來源）。
        // 裁切比例要跟著它走：橫著拍選 9:16 就裁 16:9，直著拍維持 9:16，
        // 存檔照片的橫直才跟預覽一致（v1.9）。自動翻轉開著時用不到
        // （裁切改依轉正後照片本身的橫直），只留給關掉自動翻轉時用。
        deviceDegrees: Int = 0,
        // 水印大小檔位（v2.0）：小／中／大，預設中；橫向照片的水印
        // 再小三分之一（見 watermarkTextSize）。
        watermarkSize: WatermarkSize = WatermarkSize.MEDIUM,
        // v4.5 定位：開啟定位時傳入座標文字（水印多一行）與經緯度（寫 EXIF）。
        locationLine: String? = null,
        watermarkColor: WatermarkColor = WatermarkColor.YELLOW,
        gpsLat: Double? = null,
        gpsLon: Double? = null
    ): Size? {
        return try {
            val exif = ExifInterface(file)
            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
            )
            val options = BitmapFactory.Options().apply { inMutable = true }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
            // 先轉正再壓水印：不管直拿橫拿，水印都畫在正向的照片上。
            // 關掉「水印自動翻轉」時就不轉正，照原始方向壓水印。
            // v2.6：轉正以 JPEG 的 EXIF 方向為準。targetRotation 由顯示旋轉
            // 驅動（見 CameraScreen，顯示旋轉一變就重新綁定），寫進 EXIF
            // 的方向在拍照前就已經是正確的，解碼轉正後內容一定是正的。
            // 不要再事後比橫直補轉——v2.5 的防呆就是這樣把內容轉歪的。
            val upright = if (autoRotate) {
                rotateIfNeeded(decoded, orientation)
            } else decoded
            // v2.7：裁切比例改以「選的比例＋拍照當下的顯示旋轉」（預覽用的同一個
            // 比例，deviceDegrees 由顯示旋轉換算回來，見 CameraScreen）決定，
            // 不再看解碼後點陣圖本身的橫直。9:16 直拍在實機上解碼後點陣圖是橫的
            // （CameraX/HAL 在預覽 RATIO_16_9 時交出來的 JPEG 像素方向跟 3:4/1:1
            // 不一樣），舊的 cropCenterUpright 看點陣圖是橫的就翻成 16:9，
            // 直拍 9:16 存成橫向（21:22:24 那張）。預覽用的就是 effectiveCropRatio，
            // 存檔跟預覽用同一個比例，預覽跟照片永遠一致。
            // 關掉自動翻轉時也一樣（照片不轉正、方向只能靠 deviceDegrees 猜，
            // 原本就是用 effectiveCropRatio）。
            val cropped = cropCenter(upright, aspectRatio, deviceDegrees)
            if (watermarkEnabled) {
                drawWatermark(cropped, takenAtMillis, label, position, watermarkSize, locationLine, watermarkColor)
            }
            FileOutputStream(file).use { out ->
                cropped.compress(Bitmap.CompressFormat.JPEG, 95, out)
            }
            // 把 EXIF 方向重設為正常：照片像素已經是正向的，
            // 寫死方向標籤，避免任何看圖軟體再依舊方向多轉一次。
            try {
                val outExif = ExifInterface(file)
                outExif.setAttribute(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL.toString()
                )
                // v4.5：定位開啟且有座標時，一併寫入 EXIF GPS。
                if (gpsLat != null && gpsLon != null) {
                    outExif.setLatLong(gpsLat, gpsLon)
                }
                outExif.saveAttributes()
            } catch (_: Exception) {
                // 寫不進 EXIF 不影響照片本身，忽略
            }
            val size = Size(cropped.width, cropped.height)
            if (cropped !== upright) upright.recycle()
            if (upright !== decoded) decoded.recycle()
            cropped.recycle()
            size
        } catch (e: Exception) {
            null
        }
    }

    /** 依 EXIF 方向把照片轉正，涵蓋旋轉與鏡像八種方向（感應器角度未知時的退路）。 */
    private fun rotateIfNeeded(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL ->
                matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 ->
                matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 ->
                matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 ->
                matrix.setRotate(-90f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    /**
     * 置中裁切到指定比例。CameraX 無法直接指定 1:1 這類輸出比例，故以裁切實現。
     * 裁切比例跟著拍照當下的顯示旋轉走（見 PhotoRotation.effectiveCropRatio）：
     * 直著拍維持選的比例，橫著拍把比例翻過來（9:16→16:9、3:4→4:3、1:1 不變），
     * 存檔照片的橫直才跟預覽看到的一致。
     * v2.7：自動翻轉開著時也用這個函式——不再看點陣圖本身的橫直決定比例
     * （實機上 9:16 直拍解碼後點陣圖是橫的，用點陣圖橫直決定比例會把直拍
     * 9:16 存成橫向）。舊的 cropCenterUpright 已刪除。
     */
    fun cropCenter(
        bitmap: Bitmap,
        aspectRatio: AspectRatio,
        deviceDegrees: Int = 0
    ): Bitmap {
        val (wRatio, hRatio) = PhotoRotation.effectiveCropRatio(aspectRatio, deviceDegrees)
        return cropToRatio(bitmap, wRatio, hRatio)
    }

    /** 置中裁切到 (wRatio:hRatio)，已是目標比例就直接回傳原圖。 */
    private fun cropToRatio(bitmap: Bitmap, wRatio: Int, hRatio: Int): Bitmap {
        val target = wRatio.toFloat() / hRatio
        val current = bitmap.width.toFloat() / bitmap.height
        if (kotlin.math.abs(current - target) < 0.01f) return bitmap
        val (cropW, cropH) = if (current > target) {
            // 太寬，裁左右
            val w = (bitmap.height * target).toInt()
            w to bitmap.height
        } else {
            // 太高，裁上下
            val h = (bitmap.width / target).toInt()
            bitmap.width to h
        }
        val x = (bitmap.width - cropW) / 2
        val y = (bitmap.height - cropH) / 2
        return Bitmap.createBitmap(bitmap, x, y, cropW, cropH)
    }

    /**
     * 水印字體大小（v2.0，純函式方便單元測試）。
     * 基準是照片寬的 3.8%，乘以尺寸檔倍率（小 2/3、中 1、大 4/3）；
     * 橫向照片（寬大於高）再乘 2/3（小三分之一），直向照片不變。
     * 方向用照片寬高判斷即可：裁切與轉正都已完成，這時的寬高就是
     * 存檔照片真正的橫直。
     */
    fun watermarkTextSize(photoWidth: Int, photoHeight: Int, size: WatermarkSize): Float {
        val base = photoWidth * 0.038f * size.factor
        return if (photoWidth > photoHeight) base * (2f / 3f) else base
    }

    /** 直接在傳入的點陣圖上畫水印（傳入的圖一定是 mutable，不另做一份拷貝）。 */
    private fun drawWatermark(
        bitmap: Bitmap,
        takenAtMillis: Long,
        label: String,
        position: WatermarkPosition,
        watermarkSize: WatermarkSize = WatermarkSize.MEDIUM,
        locationLine: String? = null,
        watermarkColor: WatermarkColor = WatermarkColor.YELLOW
    ) {
        val canvas = Canvas(bitmap)
        val result = bitmap

        val dateLine = SimpleDateFormat(
            I18n.watermarkDatePattern(), I18n.language.locale
        ).format(Date(takenAtMillis))
        val lines = mutableListOf(dateLine)
        if (label.isNotBlank()) lines.add(label)
        if (!locationLine.isNullOrBlank()) lines.add(locationLine)

        val textSize = watermarkTextSize(result.width, result.height, watermarkSize)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = watermarkColor.argb
            this.textSize = textSize
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        val lineHeight = textPaint.fontMetrics.run { bottom - top }
        val lineGap = textSize * 0.25f
        val padding = textSize * 0.6f
        val textWidth = lines.maxOf { textPaint.measureText(it) }
        val blockHeight = lineHeight * lines.size + lineGap * (lines.size - 1)

        val boxW = textWidth + padding * 2
        val boxH = blockHeight + padding * 2
        val margin = textSize * 0.5f
        val left = when (position) {
            WatermarkPosition.TOP_LEFT, WatermarkPosition.BOTTOM_LEFT -> margin
            WatermarkPosition.TOP_RIGHT, WatermarkPosition.BOTTOM_RIGHT ->
                result.width - margin - boxW
        }
        val top = when (position) {
            WatermarkPosition.TOP_LEFT, WatermarkPosition.TOP_RIGHT -> margin
            WatermarkPosition.BOTTOM_LEFT, WatermarkPosition.BOTTOM_RIGHT ->
                result.height - margin - boxH
        }

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(150, 0, 0, 0)
        }
        canvas.drawRoundRect(
            RectF(left, top, left + boxW, top + boxH),
            textSize * 0.3f, textSize * 0.3f, bgPaint
        )
        lines.forEachIndexed { index, line ->
            val baseline = top + padding - textPaint.fontMetrics.top +
                index * (lineHeight + lineGap)
            canvas.drawText(line, left + padding, baseline, textPaint)
        }
    }
}

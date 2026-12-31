package com.workcamera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import java.io.File
import java.io.FileOutputStream

/**
 * v4.5.5 相簿縮圖快取：每張照片／影片生成一張寬 360 的小圖存在
 * cacheDir/thumbs，之後滑動直接讀小圖，不用每次解大圖或抓影片幀。
 * 檔名帶原檔修改時間，原檔變了（例如影片燒完水印）會自動重做。
 */
object ThumbStore {

    private fun thumbDir(context: Context): File =
        File(context.cacheDir, "thumbs").apply { mkdirs() }

    fun thumbFile(context: Context, photo: Photo): File =
        File(
            thumbDir(context),
            "${photo.file.nameWithoutExtension}_${photo.file.lastModified()}.jpg"
        )

    /** 已有快取直接回傳；沒有就生成（呼叫端放背景執行緒）。 */
    fun ensureThumb(context: Context, photo: Photo): File? {
        val thumb = thumbFile(context, photo)
        if (thumb.exists() && thumb.length() > 0) return thumb
        val bitmap = if (photo.isVideo) {
            videoFrame(photo.file.absolutePath)
        } else {
            decodeSampled(photo.file.absolutePath, 360)
        } ?: return null
        return try {
            FileOutputStream(thumb).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
            }
            bitmap.recycle()
            thumb
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeSampled(path: String, targetWidth: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeFile(path, options) ?: return null
        return scaleToWidth(decoded, targetWidth)
    }

    private fun videoFrame(path: String): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            val frame = retriever.getFrameAtTime(0) ?: return null
            scaleToWidth(frame, 360)
        } catch (_: Exception) {
            null
        } finally {
            try { retriever.release() } catch (_: Exception) { }
        }
    }

    private fun scaleToWidth(bitmap: Bitmap, targetWidth: Int): Bitmap {
        if (bitmap.width <= targetWidth) return bitmap
        val scaled = Bitmap.createScaledBitmap(
            bitmap,
            targetWidth,
            (bitmap.height * targetWidth / bitmap.width).coerceAtLeast(1),
            true
        )
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }
}

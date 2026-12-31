package com.workcamera

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Photo(val file: File, val timestampMillis: Long) {
    /** v4.5：影片跟照片存在同一個 App 內部相簿，用副檔名區分。 */
    val isVideo: Boolean get() = file.name.endsWith(".mp4", ignoreCase = true)
}

/**
 * 照片只存在 App 內部儲存 filesDir/photos/。
 * 這裡不會寫入 DCIM 或任何公開目錄，也不會呼叫 MediaScanner，
 * 所以手機相簿看不到這些照片。
 */
object PhotoStore {
    private const val DIR_NAME = "photos"

    fun photosDir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { if (!exists()) mkdirs() }

    fun listPhotos(context: Context): List<Photo> {
        val dir = photosDir(context)
        return dir.listFiles { f ->
            f.isFile && (f.name.endsWith(".jpg", ignoreCase = true) ||
                f.name.endsWith(".mp4", ignoreCase = true))
        }
            ?.map { Photo(it, it.lastModified()) }
            ?.sortedByDescending { it.timestampMillis }
            ?: emptyList()
    }

    fun newPhotoFile(context: Context): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.getDefault()).format(Date())
        return File(photosDir(context), "IMG_$stamp.jpg")
    }

    /** v4.5：新影片檔（跟照片同一個內部目錄）。 */
    fun newVideoFile(context: Context): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.getDefault()).format(Date())
        return File(photosDir(context), "VID_$stamp.mp4")
    }

    fun deletePhoto(photo: Photo): Boolean = photo.file.delete()

    /**
     * v2.9：使用者主動點「儲存到手機相簿」才呼叫——把 App 內部的一份
     * 照片複製一份寫進 MediaStore（手機相簿看得到的那份）。
     * targetSdk 34 下寫 MediaStore 不需要額外儲存權限，不加任何新權限。
     * 檔名沿用原本照片檔名。寫到 MediaStore 的那份是另外一份，
     * 不受 App 內部自動銷毀影響（到期只刪 App 內部的那份）。
     * 平常拍照仍只存 App 內部，不會自動呼叫這裡。
     * 回傳是否成功寫入。
     */
    fun saveToPhoneAlbum(context: Context, photo: Photo): Boolean {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, photo.file.name)
            put(
                MediaStore.MediaColumns.MIME_TYPE,
                if (photo.isVideo) "video/mp4" else "image/jpeg"
            )
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                (if (photo.isVideo) Environment.DIRECTORY_MOVIES
                else Environment.DIRECTORY_PICTURES) + "/工作相機"
            )
            put(MediaStore.MediaColumns.DATE_TAKEN, photo.timestampMillis)
        }
        val uri = context.contentResolver.insert(
            if (photo.isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
        ) ?: return false
        return try {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                FileInputStream(photo.file).use { input -> input.copyTo(out) }
            } ?: run {
                context.contentResolver.delete(uri, null, null)
                return false
            }
            true
        } catch (_: Exception) {
            try { context.contentResolver.delete(uri, null, null) } catch (_: Exception) { }
            false
        }
    }

    /** v2.9 多選：把選中的幾張各存一份到手機相簿，回傳成功張數。 */
    fun saveToPhoneAlbum(context: Context, photos: List<Photo>): Int {
        var count = 0
        for (photo in photos) {
            if (saveToPhoneAlbum(context, photo)) count++
        }
        return count
    }

    /**
     * 刪除超過保留天數的照片，回傳刪除張數。
     * v4.3：retentionDays 為 0 代表「不刪除」，直接不刪任何照片。
     */
    fun deleteExpired(context: Context, retentionDays: Int): Int {
        if (retentionDays <= 0) return 0
        val cutoff = System.currentTimeMillis() - retentionDays * 24L * 60 * 60 * 1000
        var count = 0
        for (photo in listPhotos(context)) {
            if (photo.timestampMillis < cutoff && photo.file.delete()) count++
        }
        return count
    }

    fun totalSizeBytes(context: Context): Long =
        listPhotos(context).sumOf { it.file.length() }
}

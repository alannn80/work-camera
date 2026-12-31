package com.workcamera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableList
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

/**
 * v4.5.2 錄影水印：錄完後用 Media3 Transformer 把水印燒進影片。
 * （v4.5.1 用 CameraX OverlayEffect 即時畫，實機錄完沒有水印，改走後製轉檔，
 * 結果確定、失敗就保留原影片。）
 * 水印內容跟照片一樣：日期時間（跟著錄影時間走）＋標籤＋定位位置，
 * 位置／大小／顏色跟設定走。
 */
@UnstableApi
object VideoWatermark {
    private const val TAG = "VideoWatermark"

    /**
     * 把 [input] 燒上水印寫到 [output]，完成後呼叫 [onDone]（主執行緒）。
     * [recordedAtMillis] 是開始錄影的時間，水印時間 = 它 + 影片播放位置。
     */
    fun burnWatermark(
        context: Context,
        input: File,
        output: File,
        recordedAtMillis: Long,
        label: String,
        locationLine: String?,
        position: WatermarkPosition,
        size: WatermarkSize,
        color: WatermarkColor,
        onDone: (Boolean) -> Unit
    ) {
        val mainHandler = Handler(Looper.getMainLooper())
        try {
            val (videoW, videoH) = videoDisplaySize(input)
            val overlay = WatermarkBitmapOverlay(
                videoW, videoH, recordedAtMillis, label, locationLine,
                position, size, color
            )
            val effects = Effects(
                emptyList(),
                listOf<androidx.media3.common.Effect>(
                    OverlayEffect(ImmutableList.of(overlay))
                )
            )
            val edited = EditedMediaItem.Builder(
                MediaItem.fromUri(Uri.fromFile(input))
            ).setEffects(effects).build()
            val transformer = Transformer.Builder(context.applicationContext)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(
                        composition: Composition,
                        exportResult: ExportResult
                    ) {
                        mainHandler.post { onDone(output.exists() && output.length() > 0) }
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        Log.w(TAG, "影片水印轉檔失敗", exportException)
                        mainHandler.post { onDone(false) }
                    }
                })
                .build()
            if (output.exists()) output.delete()
            transformer.start(edited, output.absolutePath)
        } catch (e: Exception) {
            Log.w(TAG, "影片水印啟動失敗", e)
            mainHandler.post { onDone(false) }
        }
    }

    /** 影片顯示尺寸（把旋轉算進去），拿不到就用 1080x1920。 */
    private fun videoDisplaySize(file: File): Pair<Int, Int> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val w = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH
            )?.toIntOrNull() ?: 1080
            val h = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT
            )?.toIntOrNull() ?: 1920
            val rotation = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION
            )?.toIntOrNull() ?: 0
            if (rotation == 90 || rotation == 270) h to w else w to h
        } catch (_: Exception) {
            1080 to 1920
        } finally {
            try { retriever.release() } catch (_: Exception) { }
        }
    }

    /** 全畫面透明圖層，只在水印位置畫黑框＋文字；每秒重畫一次時間。 */
    private class WatermarkBitmapOverlay(
        private var width: Int,
        private var height: Int,
        private val recordedAtMillis: Long,
        private val label: String,
        private val locationLine: String?,
        private val position: WatermarkPosition,
        private val size: WatermarkSize,
        private val color: WatermarkColor
    ) : BitmapOverlay() {

        private var cachedSecond: Long = -1
        private var cachedBitmap: Bitmap? = null


        override fun getBitmap(presentationTimeUs: Long): Bitmap {
            val second = presentationTimeUs / 1_000_000
            val cached = cachedBitmap
            if (cached != null && second == cachedSecond &&
                cached.width == width && cached.height == height
            ) {
                return cached
            }
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val lines = mutableListOf(
                SimpleDateFormat(
                    I18n.watermarkDatePattern(), I18n.language.locale
                ).format(Date(recordedAtMillis + presentationTimeUs / 1000))
            )
            if (label.isNotBlank()) lines.add(label)
            if (!locationLine.isNullOrBlank()) lines.add(locationLine)

            val landscape = width > height
            val textSize = width * 0.038f * size.factor *
                (if (landscape) 2f / 3f else 1f)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = this@WatermarkBitmapOverlay.color.argb
                this.textSize = textSize
                typeface = Typeface.DEFAULT_BOLD
            }
            val lineHeight = textPaint.fontMetrics.run { bottom - top }
            val lineGap = textSize * 0.25f
            val padding = textSize * 0.6f
            val textWidth = lines.maxOf { textPaint.measureText(it) }
            val boxW = textWidth + padding * 2
            val boxH = lineHeight * lines.size + lineGap * (lines.size - 1) + padding * 2
            val margin = textSize * 0.5f
            val left = when (position) {
                WatermarkPosition.TOP_LEFT, WatermarkPosition.BOTTOM_LEFT -> margin
                WatermarkPosition.TOP_RIGHT, WatermarkPosition.BOTTOM_RIGHT ->
                    width - margin - boxW
            }
            val top = when (position) {
                WatermarkPosition.TOP_LEFT, WatermarkPosition.TOP_RIGHT -> margin
                WatermarkPosition.BOTTOM_LEFT, WatermarkPosition.BOTTOM_RIGHT ->
                    height - margin - boxH
            }
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = Color.argb(150, 0, 0, 0)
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
            cachedSecond = second
            cachedBitmap = bitmap
            return bitmap
        }
    }
}

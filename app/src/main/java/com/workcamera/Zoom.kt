package com.workcamera

import java.util.Locale

/**
 * 變焦三檔（v2.1）：0.6x 超廣角／1.0x／2.0x。
 * 純函式，可單元測試，見 ZoomTest。
 *
 * 背景：9:16 是從 16:9 感光元件裁出來的，視野比預覽看到的還窄、
 * 拍出來感覺更近；0.6x 超廣角把視野拉寬，巡邏一次拍得進更多畫面。
 * CameraX 的 setZoomRatio 同時作用在預覽和拍照，預覽看到的跟拍
 * 出來的一致。POCO F6 Pro 的 0.6x 是超廣角鏡頭，若邏輯相機不支援
 * 0.6x 就夾到裝置支援的最小倍率，不會閃退。
 */
object Zoom {
    /** 三檔倍率：超廣角 0.6x、標準 1.0x、望遠 2.0x。 */
    val LEVELS = listOf(0.6f, 1.0f, 2.0f)

    /** 把要求的倍率夾到裝置支援的 [minRatio, maxRatio] 範圍內。 */
    fun clampZoom(requested: Float, minRatio: Float, maxRatio: Float): Float =
        requested.coerceIn(minRatio, maxRatio)

    /** 按鈕顯示文字：0.6x、1.0x、2.0x。 */
    fun label(ratio: Float): String = String.format(Locale.US, "%.1fx", ratio)
}

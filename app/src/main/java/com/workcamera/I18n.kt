package com.workcamera

import java.util.Locale

/** v4.5：介面語言。預設繁體中文，另加簡體中文與英文。 */
enum class AppLanguage(val label: String, val locale: Locale) {
    ZH_TW("繁體中文", Locale.TRADITIONAL_CHINESE),
    ZH_CN("简体中文", Locale.SIMPLIFIED_CHINESE),
    EN("English", Locale.ENGLISH);

    companion object {
        fun fromName(name: String?): AppLanguage =
            values().find { it.name == name } ?: ZH_TW
    }
}

/**
 * v4.5 多語言：程式裡的介面文字以繁體中文為原文（key），
 * tr() 依目前語言查表換成簡體中文或英文；繁體中文直接回原文。
 * 帶參數的文字用 %s 佔位，例如 tr("已刪除 %s 張", count)。
 */
object I18n {
    var language: AppLanguage = AppLanguage.ZH_TW

    fun tr(zh: String, vararg args: Any?): String {
        val template = when (language) {
            AppLanguage.ZH_TW -> zh
            AppLanguage.ZH_CN -> TABLE[zh]?.first ?: zh
            AppLanguage.EN -> TABLE[zh]?.second ?: zh
        }
        return if (args.isEmpty()) template
        else try {
            String.format(language.locale, template, *args)
        } catch (_: Exception) {
            template
        }
    }

    /** 水印日期格式依語言：中文用年月日，英文用 ISO 日期。 */
    fun watermarkDatePattern(): String = when (language) {
        AppLanguage.EN -> "yyyy-MM-dd EEEE HH:mm:ss"
        else -> "yyyy年MM月dd日 EEEE HH:mm:ss"
    }

    // 繁體原文 -> (簡體中文, English)
    private val TABLE: Map<String, Pair<String, String>> = mapOf(
        // 相機畫面
        "需要相機權限才能拍照" to ("需要相机权限才能拍照" to "Camera permission is required to take photos"),
        "需要相機權限才能使用工作相機" to ("需要相机权限才能使用工作相机" to "Camera permission is required to use Work Camera"),
        "開啟相機權限" to ("开启相机权限" to "Grant camera permission"),
        "相機啟動失敗：%s" to ("相机启动失败：%s" to "Camera failed to start: %s"),
        "拍照失敗：%s" to ("拍照失败：%s" to "Photo failed: %s"),
        "閃光燈：%s" to ("闪光灯：%s" to "Flash: %s"),
        "關" to ("关" to "Off"),
        "開" to ("开" to "On"),
        "常亮" to ("常亮" to "Torch"),
        "上一張照片" to ("上一张照片" to "Last photo"),
        "相簿" to ("相册" to "Album"),
        "拍照" to ("拍照" to "Take photo"),
        "設定" to ("设置" to "Settings"),
        "相機" to ("相机" to "Camera"),
        // v4.5 錄影
        "錄影" to ("录影" to "Video"),
        "開始錄影" to ("开始录影" to "Start recording"),
        "停止錄影" to ("停止录影" to "Stop recording"),
        "錄影中" to ("录影中" to "Recording"),
        "錄影失敗：%s" to ("录影失败：%s" to "Recording failed: %s"),
        "影片" to ("影片" to "Video"),
        "需要麥克風權限才能錄聲音，已改為無聲錄影" to
            ("需要麦克风权限才能录声音，已改为无声录影" to "Microphone permission denied; recording without audio"),
        // v4.5 定位
        "定位" to ("定位" to "Location"),
        "拍照時把定位座標加進水印" to ("拍照时把定位坐标加进水印" to "Add GPS coordinates to the photo watermark"),
        "定位中…" to ("定位中…" to "Locating…"),
        "需要定位權限才能加座標" to ("需要定位权限才能加坐标" to "Location permission is required for coordinates"),
        // 相簿
        "分享照片到 LINE" to ("分享照片到 LINE" to "Share to LINE"),
        "已存到手機相簿 %s 張" to ("已存到手机相册 %s 张" to "Saved %s items to phone album"),
        "已存到手機相簿" to ("已存到手机相册" to "Saved to phone album"),
        "儲存到手機相簿失敗" to ("保存到手机相册失败" to "Failed to save to phone album"),
        "已刪除 %s 張" to ("已删除 %s 张" to "Deleted %s items"),
        "還沒有照片，回到相機拍一張吧" to ("还没有照片，回到相机拍一张吧" to "No photos yet. Go back and take one."),
        "回到相機" to ("回到相机" to "Back to camera"),
        "已選 %s 張" to ("已选 %s 张" to "%s selected"),
        "取消" to ("取消" to "Cancel"),
        "分享" to ("分享" to "Share"),
        "存到手機相簿" to ("存到手机相册" to "Save to album"),
        "刪除" to ("删除" to "Delete"),
        "共 %s 張照片（只存在這個 App 裡，不會出現在手機相簿）" to
            ("共 %s 张照片（只存在这个 App 里，不会出现在手机相册）" to "%s items (stored only in this app)"),
        "多選" to ("多选" to "Select"),
        "照片" to ("照片" to "Photo"),
        "已選取" to ("已选取" to "Selected"),
        "關閉" to ("关闭" to "Close"),
        "照片大圖" to ("照片大图" to "Photo"),
        "刪除這張照片？" to ("删除这张照片？" to "Delete this item?"),
        "刪除後無法復原。" to ("删除后无法复原。" to "This cannot be undone."),
        "已刪除" to ("已删除" to "Deleted"),
        "儲存到手機相簿" to ("保存到手机相册" to "Save to phone album"),
        "刪除選取的照片？" to ("删除选取的照片？" to "Delete selected items?"),
        "將刪除已選的 %s 張照片，刪除後無法復原。" to
            ("将删除已选的 %s 张照片，删除后无法复原。" to "Delete %s selected items? This cannot be undone."),
        // 設定
        "照片保留天數" to ("照片保留天数" to "Keep photos for"),
        "不刪除" to ("不删除" to "Keep"),
        "%s天" to ("%s天" to "%s d"),
        "照片不會自動刪除，要自己手動刪" to ("照片不会自动删除，要自己手动删" to "Photos are never deleted automatically"),
        "超過天數的照片會自動刪除" to ("超过天数的照片会自动删除" to "Older photos are deleted automatically"),
        "拍照聲" to ("拍照声" to "Shutter sound"),
        "拍照加上時間水印" to ("拍照加上时间水印" to "Timestamp watermark"),
        "水印第二行標籤" to ("水印第二行标签" to "Watermark second line"),
        "可留空" to ("可留空" to "Optional"),
        "留空就不顯示第二行" to ("留空就不显示第二行" to "Leave empty to hide the second line"),
        "水印位置" to ("水印位置" to "Watermark position"),
        "左上" to ("左上" to "Top left"),
        "右上" to ("右上" to "Top right"),
        "左下" to ("左下" to "Bottom left"),
        "右下" to ("右下" to "Bottom right"),
        "水印大小" to ("水印大小" to "Watermark size"),
        "小" to ("小" to "S"),
        "中" to ("中" to "M"),
        "大" to ("大" to "L"),
        "中是現在的大小；小是中的三分之二，大是中的三分之四。橫向照片的水印會再小三分之一" to
            ("中是现在的大小；小是中的三分之二，大是中的三分之四。横向照片的水印会再小三分之一" to
                "M is the current size; S is 2/3 of M, L is 4/3 of M. Landscape photos use a smaller watermark."),
        "水印自動翻轉" to ("水印自动翻转" to "Auto-rotate watermark"),
        "開啟時橫拍直拍水印都會自動轉正；關掉就固定照原本方向壓" to
            ("开启时横拍直拍水印都会自动转正；关掉就固定照原本方向压" to
                "Keeps the watermark upright in portrait and landscape"),
        "已儲存 %s 張照片，共 %s MB" to ("已保存 %s 张照片，共 %s MB" to "%s items stored, %s MB total"),
        "照片只存在這個 App 裡，不會出現在手機相簿" to
            ("照片只存在这个 App 里，不会出现在手机相册" to "Stored only in this app, not in the phone album"),
        "開源連結：github.com/alannn80/work-camera" to
            ("开源链接：github.com/alannn80/work-camera" to "Open source: github.com/alannn80/work-camera"),
        "完成" to ("完成" to "Done"),
        "語言" to ("语言" to "Language"),
        "水印顏色" to ("水印颜色" to "Watermark color"),
        "白" to ("白" to "White"),
        "黃" to ("黄" to "Yellow"),
        "綠" to ("绿" to "Green"),
        "藍" to ("蓝" to "Blue"),
        "紅" to ("红" to "Red"),
        "水印處理中…" to ("水印处理中…" to "Adding watermark…"),
        "剩 %s天%s時" to ("剩 %s天%s时" to "%sd %sh left"),
        "剩 %s時%s分" to ("剩 %s时%s分" to "%sh %sm left"),
        "剩 %s分" to ("剩 %s分" to "%sm left"),
        "即將刪除" to ("即将删除" to "Deleting soon"),
        "將於 %s 刪除" to ("将于 %s 删除" to "Deletes %s")
    )
}

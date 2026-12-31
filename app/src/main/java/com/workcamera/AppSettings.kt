package com.workcamera

import android.content.Context

/** 拍照比例 */
enum class AspectRatio(val label: String, val widthRatio: Int, val heightRatio: Int) {
    RATIO_1_1("1:1", 1, 1),
    RATIO_3_4("3:4", 3, 4),
    RATIO_9_16("9:16", 9, 16);

    companion object {
        fun fromName(name: String?): AspectRatio =
            values().find { it.name == name } ?: RATIO_3_4
    }
}

/** 閃光燈模式：關、開（拍照時閃）、常亮（手電筒一直亮） */
enum class FlashMode(val label: String) {
    OFF("關"),
    ON("開"),
    TORCH("常亮");

    fun next(): FlashMode = when (this) {
        OFF -> ON
        ON -> TORCH
        TORCH -> OFF
    }

    companion object {
        fun fromName(name: String?): FlashMode =
            values().find { it.name == name } ?: OFF
    }
}

/** 水印位置 */
enum class WatermarkPosition(val label: String) {
    TOP_LEFT("左上"),
    TOP_RIGHT("右上"),
    BOTTOM_LEFT("左下"),
    BOTTOM_RIGHT("右下");

    companion object {
        fun fromName(name: String?): WatermarkPosition =
            values().find { it.name == name } ?: TOP_RIGHT
    }
}

/** 水印大小：小／中／大三檔。中 = 現在的大小（預設），小 = 中的 2/3，大 = 中的 4/3。 */
enum class WatermarkSize(val label: String, val factor: Float) {
    SMALL("小", 2f / 3f),
    MEDIUM("中", 1f),
    LARGE("大", 4f / 3f);

    companion object {
        fun fromName(name: String?): WatermarkSize =
            values().find { it.name == name } ?: MEDIUM
    }
}

/** v4.5.1 水印顏色：白／黃／綠／藍／紅，預設黃（原本的顏色）。 */
enum class WatermarkColor(val label: String, val argb: Int) {
    WHITE("白", 0xFFFFFFFF.toInt()),
    YELLOW("黃", 0xFFFFFF00.toInt()),
    GREEN("綠", 0xFF00FF00.toInt()),
    BLUE("藍", 0xFF448AFF.toInt()),
    RED("紅", 0xFFFF0000.toInt());

    companion object {
        fun fromName(name: String?): WatermarkColor =
            values().find { it.name == name } ?: YELLOW
    }
}

/**
 * App 設定，存在 SharedPreferences。
 * 保留天數預設 3 天（0 代表不刪除、照片不自動刪，v4.3 新增），水印預設開啟、位置右上、標籤預設為空
 * （v3.0 起不再預設標籤）、水印自動翻轉預設開啟，
 * 拍照比例預設 3:4，閃光燈預設關，拍照聲預設開（v3.2）。
 */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("work_camera_settings", Context.MODE_PRIVATE)

    /** v3.2 拍照聲開關：預設開，關掉就完全沒聲音（不是強制音效）。 */
    var shutterSoundEnabled: Boolean
        get() = prefs.getBoolean(KEY_SHUTTER_SOUND, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SHUTTER_SOUND, value).apply()
        }

    var retentionDays: Int
        get() = prefs.getInt(KEY_RETENTION_DAYS, 3).coerceIn(0, 7)
        set(value) {
            prefs.edit().putInt(KEY_RETENTION_DAYS, value.coerceIn(0, 7)).apply()
        }

    var watermarkEnabled: Boolean
        get() = prefs.getBoolean(KEY_WATERMARK, true)
        set(value) {
            prefs.edit().putBoolean(KEY_WATERMARK, value).apply()
        }

    /**
     * 水印第二行標籤。v3.0 起預設為空（不再預設標籤），
     * 留空就不顯示第二行，只剩第一行日期時間。
     * 遷移：手機上已存著舊預設標籤時，第一次讀到就清掉
     * （只遷移一次，之後使用者自己打的標籤不會再被清掉）。
     */
    var watermarkLabel: String
        get() {
            val stored = prefs.getString(KEY_WATERMARK_LABEL, DEFAULT_LABEL) ?: DEFAULT_LABEL
            val migrated = prefs.getBoolean(KEY_LABEL_V3_MIGRATED, false)
            val value = migratedLabel(stored, migrated)
            if (!migrated) {
                prefs.edit().putString(KEY_WATERMARK_LABEL, value)
                    .putBoolean(KEY_LABEL_V3_MIGRATED, true).apply()
            }
            return value
        }
        set(value) {
            prefs.edit().putString(KEY_WATERMARK_LABEL, value).apply()
        }

    var watermarkPosition: WatermarkPosition
        get() = WatermarkPosition.fromName(prefs.getString(KEY_WATERMARK_POSITION, null))
        set(value) {
            prefs.edit().putString(KEY_WATERMARK_POSITION, value.name).apply()
        }

    /** 水印自動翻轉：開啟時先把照片轉正再壓水印，橫拍直拍水印都保持橫向可讀。 */
    var watermarkAutoRotate: Boolean
        get() = prefs.getBoolean(KEY_WATERMARK_AUTO_ROTATE, true)
        set(value) {
            prefs.edit().putBoolean(KEY_WATERMARK_AUTO_ROTATE, value).apply()
        }

    /** 水印大小：小／中／大三檔，預設中。存檔照片與預覽水印都跟著這個設定走。 */
    var watermarkSize: WatermarkSize
        get() = WatermarkSize.fromName(prefs.getString(KEY_WATERMARK_SIZE, null))
        set(value) {
            prefs.edit().putString(KEY_WATERMARK_SIZE, value.name).apply()
        }

    /** v4.5.1：水印顏色，預設黃。 */
    var watermarkColor: WatermarkColor
        get() = WatermarkColor.fromName(prefs.getString(KEY_WATERMARK_COLOR, null))
        set(value) {
            prefs.edit().putString(KEY_WATERMARK_COLOR, value.name).apply()
        }

    var aspectRatio: AspectRatio
        get() = AspectRatio.fromName(prefs.getString(KEY_ASPECT_RATIO, null))
        set(value) {
            prefs.edit().putString(KEY_ASPECT_RATIO, value.name).apply()
        }

    /** v4.5：介面語言（繁體中文／简体中文／English），預設繁體中文。 */
    var language: AppLanguage
        get() = AppLanguage.fromName(prefs.getString(KEY_LANGUAGE, null))
        set(value) {
            prefs.edit().putString(KEY_LANGUAGE, value.name).apply()
        }

    /** v4.5：定位開關，預設關。開啟後拍照把 GPS 座標加進水印並寫入 EXIF。 */
    var locationEnabled: Boolean
        get() = prefs.getBoolean(KEY_LOCATION, false)
        set(value) {
            prefs.edit().putBoolean(KEY_LOCATION, value).apply()
        }

    var flashMode: FlashMode
        get() = FlashMode.fromName(prefs.getString(KEY_FLASH_MODE, null))
        set(value) {
            prefs.edit().putString(KEY_FLASH_MODE, value.name).apply()
        }

    /** 預覽水印拖動後的位置（相對座標 0~1；-1 表示沒拖過、用預設位置）。
     * 只管預覽水印，存檔水印完全不動（位置、大小、自動翻轉都維持原本設定
     * 右上角）。x 是「水印左邊在預覽顯示範圍寬度的比例」，y 是「水印上邊
     * 在預覽顯示範圍高度的比例」；下次開 App 從這裡讀回，拖過的位置還在。
     * v2.7 只有這一組舊鍵；v2.8 起直版、橫版分開存（見下面兩組），舊鍵
     * 只留作直版的遷移來源。 */
    var previewWatermarkOffsetX: Float
        get() = prefs.getFloat(KEY_PREVIEW_WATERMARK_X, -1f)
        set(value) { prefs.edit().putFloat(KEY_PREVIEW_WATERMARK_X, value).apply() }
    var previewWatermarkOffsetY: Float
        get() = prefs.getFloat(KEY_PREVIEW_WATERMARK_Y, -1f)
        set(value) { prefs.edit().putFloat(KEY_PREVIEW_WATERMARK_Y, value).apply() }

    /** v2.8：預覽水印的拖動位置直版、橫版分開存（各一組相對座標）。
     * 直版右上角沒按鈕很安全，橫版右上角正好是閃光燈按鈕——共用一組
     * 座標轉向後水印會互竄、被按鈕蓋住一半。直版讀直版的、橫版讀橫版的；
     * 該方向沒拖過就回 -1、用預設位置（上面中間、貼著頂列下面）。
     * 遷移：v2.7 只有一組座標，使用者是在直版拖的，舊值算進直版——
     * 直版沒拖過時退回舊值；橫版不退回舊值（舊值是直版拖的，橫版用它
     * 一樣會撞按鈕）。只管預覽水印，存檔水印完全不動。 */
    var previewWatermarkOffsetXPortrait: Float
        get() {
            val v = prefs.getFloat(KEY_PREVIEW_WATERMARK_X_PORTRAIT, -1f)
            return if (v < 0f) prefs.getFloat(KEY_PREVIEW_WATERMARK_X, -1f) else v
        }
        set(value) { prefs.edit().putFloat(KEY_PREVIEW_WATERMARK_X_PORTRAIT, value).apply() }
    var previewWatermarkOffsetYPortrait: Float
        get() {
            val v = prefs.getFloat(KEY_PREVIEW_WATERMARK_Y_PORTRAIT, -1f)
            return if (v < 0f) prefs.getFloat(KEY_PREVIEW_WATERMARK_Y, -1f) else v
        }
        set(value) { prefs.edit().putFloat(KEY_PREVIEW_WATERMARK_Y_PORTRAIT, value).apply() }
    var previewWatermarkOffsetXLandscape: Float
        get() = prefs.getFloat(KEY_PREVIEW_WATERMARK_X_LANDSCAPE, -1f)
        set(value) { prefs.edit().putFloat(KEY_PREVIEW_WATERMARK_X_LANDSCAPE, value).apply() }
    var previewWatermarkOffsetYLandscape: Float
        get() = prefs.getFloat(KEY_PREVIEW_WATERMARK_Y_LANDSCAPE, -1f)
        set(value) { prefs.edit().putFloat(KEY_PREVIEW_WATERMARK_Y_LANDSCAPE, value).apply() }

    companion object {
        /** v3.0 起預設標籤為空，不再預設標籤。 */
        const val DEFAULT_LABEL = ""
        /** v3.0 之前的預設標籤，遷移用：讀到它就視為空（見 migratedLabel）。 */
        const val OLD_DEFAULT_LABEL = "#巡邏拍照"
        private const val KEY_RETENTION_DAYS = "retention_days"
        private const val KEY_WATERMARK = "watermark_enabled"
        // v3.2：拍照聲開關鍵。
        private const val KEY_SHUTTER_SOUND = "shutter_sound_enabled"
        private const val KEY_WATERMARK_LABEL = "watermark_label"
        // v3.0：標籤遷移是否已做過（只遷移一次）。
        private const val KEY_LABEL_V3_MIGRATED = "watermark_label_v3_migrated"
        private const val KEY_WATERMARK_POSITION = "watermark_position"
        private const val KEY_WATERMARK_AUTO_ROTATE = "watermark_auto_rotate"
        private const val KEY_WATERMARK_SIZE = "watermark_size"
        private const val KEY_WATERMARK_COLOR = "watermark_color"
        private const val KEY_ASPECT_RATIO = "aspect_ratio"
        private const val KEY_FLASH_MODE = "flash_mode"
        private const val KEY_LANGUAGE = "app_language"
        private const val KEY_LOCATION = "location_enabled"
        private const val KEY_PREVIEW_WATERMARK_X = "preview_watermark_offset_x"
        private const val KEY_PREVIEW_WATERMARK_Y = "preview_watermark_offset_y"
        // v2.8：直版、橫版各一組拖動位置鍵。
        private const val KEY_PREVIEW_WATERMARK_X_PORTRAIT = "preview_watermark_offset_x_portrait"
        private const val KEY_PREVIEW_WATERMARK_Y_PORTRAIT = "preview_watermark_offset_y_portrait"
        private const val KEY_PREVIEW_WATERMARK_X_LANDSCAPE = "preview_watermark_offset_x_landscape"
        private const val KEY_PREVIEW_WATERMARK_Y_LANDSCAPE = "preview_watermark_offset_y_landscape"

        /**
         * v3.0 標籤遷移（純函式，方便單元測試）：還沒遷移過、且存的值是
         * 舊預設標籤時回傳空字串；已遷移過（使用者自己打的）
         * 或存的值不是舊預設時回傳原值。
         */
        fun migratedLabel(stored: String?, alreadyMigrated: Boolean): String {
            val value = stored ?: DEFAULT_LABEL
            return if (!alreadyMigrated && value == OLD_DEFAULT_LABEL) DEFAULT_LABEL else value
        }
    }
}

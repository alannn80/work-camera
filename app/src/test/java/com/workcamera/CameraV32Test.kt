package com.workcamera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * v3.2 回歸測試：鎖住阿源 2026-12-12 凌晨回報的兩個小要求——
 * 1. 拍照聲加開關、聲音調小一點（MediaActionSound 固定最大聲太吵，
 *    改 SoundPool 播系統快門音效、音量一半，設定裡可關）；
 * 2. 按拍照時螢幕閃一下（原生相機的視覺回饋，全螢幕遮罩快閃；
 *    v3.2 原為閃爍，v3.7 阿源要求改黑閃，見 CameraV37Test）。
 * 測試在 app 模組目錄下執行。
 */
class CameraV32Test {

    private fun read(relative: String): String {
        val f = File(relative)
        assertTrue("找不到 $relative（測試需在 app 模組目錄下執行）", f.exists())
        return f.readText()
    }

    @Test
    fun shutterSoundToggleExistsAndDefaultsOn() {
        val settings = read("src/main/java/com/workcamera/AppSettings.kt")
        assertTrue(
            "設定必須有拍照聲開關 shutterSoundEnabled",
            settings.contains("var shutterSoundEnabled: Boolean")
        )
        assertTrue(
            "拍照聲開關預設必須是開（true）",
            settings.contains("prefs.getBoolean(KEY_SHUTTER_SOUND, true)")
        )
        val dialog = read("src/main/java/com/workcamera/ui/SettingsDialog.kt")
        assertTrue(
            "設定頁必須有「拍照聲」開關",
            dialog.contains("Text(I18n.tr(\"拍照聲\"))") && dialog.contains("Switch(")
        )
        assertTrue(
            "設定頁的拍照聲開關必須存回設定",
            dialog.contains("settings.shutterSoundEnabled = shutterSoundEnabled")
        )
    }

    @Test
    fun shutterSoundUsesSoundPoolAtHalfVolume() {
        val sound = read("src/main/java/com/workcamera/ShutterSound.kt")
        assertTrue(
            "快門聲必須用 SoundPool 播（音量可控）",
            sound.contains("SoundPool")
        )
        assertTrue(
            "快門聲音量必須是 0.7f（v4.5 鎖定 70%）",
            sound.contains("const val VOLUME = 0.7f")
        )
        assertTrue(
            "必須播系統快門音效（原生相機那個「卡扎」，不用下載音檔）",
            sound.contains("/system/media/audio/ui/camera_click.ogg")
        )
        assertTrue(
            "系統音效不存在時必須有退路（合成音效），不能沒聲音",
            sound.contains("playSynthesizedClick")
        )
        assertTrue(
            "播放時必須用一半音量播",
            sound.contains("soundPool.play(soundId, VOLUME, VOLUME")
        )
        val camera = read("src/main/java/com/workcamera/ui/CameraScreen.kt")
        assertTrue(
            "拍照成功時快門聲必須看開關，關掉就沒聲音",
            camera.contains("if (settings.shutterSoundEnabled)")
        )
        assertTrue(
            "不得再用 MediaActionSound（音量固定最大、調不小）",
            !camera.contains("MediaActionSound")
        )
    }

    @Test
    fun shutterFlashOverlayExists() {
        val src = read("src/main/java/com/workcamera/ui/CameraScreen.kt")
        assertTrue(
            "閃爍必須用 Animatable 控制透明度",
            src.contains("Animatable(0f)") && src.contains("flashAlpha")
        )
        assertTrue(
            "閃爍淡出必須約 100–150 毫秒",
            src.contains("tween(140)")
        )
        assertTrue(
            "閃爍必須是全螢幕黑色遮罩（v3.7 黑閃）",
            src.contains("Color.Black.copy(alpha = flashAlpha.value)")
        )
        assertTrue(
            "閃爍遮罩必須疊在版面最上層（直向橫向共用一層）",
            src.contains("拍照閃爍遮罩")
        )
        assertTrue(
            "按下拍照鍵就要立刻觸發閃爍（不等存檔完成）",
            src.contains("triggerFlash()")
        )
        val takePhotoStart = src.indexOf("val takePhoto")
        val takePictureAt = src.indexOf("capture.takePicture(", takePhotoStart)
        val triggerAt = src.indexOf("triggerFlash()", takePhotoStart)
        assertTrue(
            "閃爍觸發必須在拍照流程裡、按下拍照鍵的瞬間（takePicture 之前）",
            takePhotoStart >= 0 && triggerAt > takePhotoStart && triggerAt < takePictureAt
        )
        val overlayAt = src.indexOf("if (flashAlpha.value > 0f)")
        assertTrue("閃爍遮罩必須存在", overlayAt >= 0)
        val overlayBlock = src.substring(overlayAt, minOf(overlayAt + 400, src.length))
        assertTrue(
            "閃爍遮罩不得擋操作（不能有 clickable 吃掉觸摸）",
            !overlayBlock.contains("clickable")
        )
    }

    /**
     * 最小 PNG 讀取器（純 JVM，不用 javax.imageio——單元測試編譯時
     * java.desktop 模組不在 classpath 上，ImageIO 解析不到）：
     * 只支援我們產的圖（8-bit、非交錯、RGB 或 RGBA），讀 IHDR 尺寸、
     * 解 IDAT、還原 scanline filter，回傳 RGB 像素陣列。
     */
    private object Png {
        fun read(file: File): Triple<Int, Int, IntArray> {
            val bytes = file.readBytes()
            require(bytes.size > 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte()) {
                "不是 PNG"
            }
            var pos = 8
            var width = 0
            var height = 0
            var colorType = 0
            val idat = java.io.ByteArrayOutputStream()
            while (pos + 8 <= bytes.size) {
                val len = ((bytes[pos].toInt() and 0xFF) shl 24) or
                    ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
                    ((bytes[pos + 2].toInt() and 0xFF) shl 8) or
                    (bytes[pos + 3].toInt() and 0xFF)
                val type = String(bytes, pos + 4, 4, Charsets.US_ASCII)
                val dataStart = pos + 8
                when (type) {
                    "IHDR" -> {
                        width = ((bytes[dataStart].toInt() and 0xFF) shl 24) or
                            ((bytes[dataStart + 1].toInt() and 0xFF) shl 16) or
                            ((bytes[dataStart + 2].toInt() and 0xFF) shl 8) or
                            (bytes[dataStart + 3].toInt() and 0xFF)
                        height = ((bytes[dataStart + 4].toInt() and 0xFF) shl 24) or
                            ((bytes[dataStart + 5].toInt() and 0xFF) shl 16) or
                            ((bytes[dataStart + 6].toInt() and 0xFF) shl 8) or
                            (bytes[dataStart + 7].toInt() and 0xFF)
                        require(bytes[dataStart + 8].toInt() == 8) { "只支援 8-bit PNG" }
                        colorType = bytes[dataStart + 9].toInt()
                        require(colorType == 2 || colorType == 6) { "只支援 RGB/RGBA PNG" }
                        require(bytes[dataStart + 12].toInt() == 0) { "不支援交錯 PNG" }
                    }
                    "IDAT" -> idat.write(bytes, dataStart, len)
                    "IEND" -> break
                }
                pos = dataStart + len + 4
            }
            val channels = if (colorType == 2) 3 else 4
            val stride = width * channels
            val raw = ByteArray(height * (stride + 1))
            val inflater = java.util.zip.Inflater()
            inflater.setInput(idat.toByteArray())
            var filled = 0
            while (filled < raw.size) {
                filled += inflater.inflate(raw, filled, raw.size - filled)
            }
            inflater.end()
            val pixels = IntArray(width * height)
            var prev = ByteArray(stride)
            for (y in 0 until height) {
                val rowStart = y * (stride + 1)
                val filter = raw[rowStart].toInt()
                val row = raw.copyOfRange(rowStart + 1, rowStart + 1 + stride)
                for (i in row.indices) {
                    val a = if (i >= channels) row[i - channels].toInt() and 0xFF else 0
                    val b = prev[i].toInt() and 0xFF
                    val c = if (i >= channels) prev[i - channels].toInt() and 0xFF else 0
                    val v = row[i].toInt() and 0xFF
                    val recon = when (filter) {
                        0 -> v
                        1 -> v + a
                        2 -> v + b
                        3 -> v + (a + b) / 2
                        4 -> {
                            val p = a + b - c
                            val pa = kotlin.math.abs(p - a)
                            val pb = kotlin.math.abs(p - b)
                            val pc = kotlin.math.abs(p - c)
                            v + if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c
                        }
                        else -> throw IllegalStateException("不支援的 filter $filter")
                    }
                    row[i] = (recon and 0xFF).toByte()
                }
                for (x in 0 until width) {
                    val r = row[x * channels].toInt() and 0xFF
                    val g = row[x * channels + 1].toInt() and 0xFF
                    val b = row[x * channels + 2].toInt() and 0xFF
                    pixels[y * width + x] = (r shl 16) or (g shl 8) or b
                }
                prev = row
            }
            return Triple(width, height, pixels)
        }
    }

    @Test
    fun launcherIconUsesPickedIndustrialCamera() {
        // v3.2：啟動圖示換成阿源挑的 1 號（橘色鏡頭圈的工業風相機）。
        // 黃黑警示條紋那張不用。
        val fg = File("src/main/res/mipmap-xxxhdpi/ic_launcher_foreground.png")
        assertTrue("adaptive 前景必須是 432x432 PNG", fg.exists())
        val (fw, fh, _) = Png.read(fg)
        assertEquals("adaptive 前景必須是 432x432", 432, fw)
        assertEquals("adaptive 前景必須是 432x432", 432, fh)
        for (name in listOf("ic_launcher.xml", "ic_launcher_round.xml")) {
            val xml = read("src/main/res/mipmap-anydpi-v26/$name")
            assertTrue(
                "$name 前景必須用新圖（@mipmap/ic_launcher_foreground）",
                xml.contains("@mipmap/ic_launcher_foreground")
            )
            assertTrue(
                "$name 背景必須用跟圖底色一樣的深灰（專用顏色 ic_launcher_background_dark）",
                xml.contains("@color/ic_launcher_background_dark")
            )
            assertTrue(
                "$name 不得再用舊的藍色背景",
                !xml.contains("@color/ic_launcher_background\"")
            )
        }
        // 各密度 legacy 圖示都要有（舊啟動器／捷徑的退路），尺寸照規範。
        val sizes = mapOf("mdpi" to 48, "hdpi" to 72, "xhdpi" to 96, "xxhdpi" to 144, "xxxhdpi" to 192)
        for ((density, size) in sizes) {
            for (icon in listOf("ic_launcher.png", "ic_launcher_round.png")) {
                val f = File("src/main/res/mipmap-$density/$icon")
                assertTrue("必須有 mipmap-$density/$icon", f.exists())
                val (w, h, _) = Png.read(f)
                assertEquals("mipmap-$density/$icon 必須是 ${size}x$size", size, w)
                assertEquals("mipmap-$density/$icon 必須是 ${size}x$size", size, h)
            }
        }
        val colors = read("src/main/res/values/colors.xml")
        assertTrue(
            "圖示背景色必須是跟圖底色一樣的鋼灰 #4A4B4F（v3.3：舊的 #222124 在深色桌布上看不見邊界）",
            colors.contains("<color name=\"ic_launcher_background_dark\">#4A4B4F</color>")
        )
        assertTrue(
            "原本的藍色 ic_launcher_background 不得被改掉（狀態列還在用它）",
            colors.contains("<color name=\"ic_launcher_background\">#1565C0</color>")
        )
        val manifest = read("src/main/AndroidManifest.xml")
        assertTrue("必須指定圓形圖示 roundIcon", manifest.contains("android:roundIcon=\"@mipmap/ic_launcher_round\""))
        assertTrue("App 名稱必須維持「工作相機」", manifest.contains("android:label=\"工作相機\""))
    }

    @Test
    fun launcherIconCameraFitsSafeZone() {
        // adaptive icon 安全區是中央 66dp 圓（前景 432px 下半徑 132px）：
        // 相機主體最遠的像素離中心不得超過 132px，任何形狀的遮罩
        // （圓形、方圓形、水滴形）都不會裁到主體。
        val fg = File("src/main/res/mipmap-xxxhdpi/ic_launcher_foreground.png")
        assertTrue("找不到 adaptive 前景 PNG", fg.exists())
        val (width, height, pixels) = Png.read(fg)
        val bgR = 0x4A
        val bgG = 0x4B
        val bgB = 0x4F
        var maxRadius = 0.0
        for (y in 0 until height) {
            for (x in 0 until width) {
                val rgb = pixels[y * width + x]
                val r = (rgb shr 16) and 0xFF
                val g = (rgb shr 8) and 0xFF
                val b = rgb and 0xFF
                if (kotlin.math.abs(r - bgR) + kotlin.math.abs(g - bgG) + kotlin.math.abs(b - bgB) > 30) {
                    val d = kotlin.math.hypot((x - 216).toDouble(), (y - 216).toDouble())
                    if (d > maxRadius) maxRadius = d
                }
            }
        }
        assertTrue(
            "相機主體最遠像素離中心必須在安全區半徑 132px 內（實際 $maxRadius)",
            maxRadius <= 132.0
        )
    }

    @Test
    fun synthesizedClickIsShortAndHalfVolume() {
        // 合成「卡扎」聲是純函式，不用 Android 框架就能測：
        // 總長 100ms、振幅上限是音量 0.5、兩段 burst 中間有靜音間隔。
        val data = ShutterSound.synthesizeClickData(44100, 0.5f)
        assertEquals("合成音效總長必須是 100ms（44100Hz 下 4410 個取樣）", 4410, data.size)
        var maxAbs = 0
        for (s in data) maxAbs = maxOf(maxAbs, abs(s.toInt()))
        assertTrue(
            "合成音效最大振幅不得超過音量 0.5（$maxAbs / 32767）",
            maxAbs <= (0.5f * Short.MAX_VALUE).toInt()
        )
        // 間隔區（35–60ms）必須是靜音，兩段 burst 才分得開、聽起來像「卡扎」。
        var gapMax = 0
        for (i in 35 * 44100 / 1000 until 60 * 44100 / 1000) {
            gapMax = maxOf(gapMax, abs(data[i].toInt()))
        }
        assertEquals("兩段 burst 中間必須是靜音", 0, gapMax)
        // 第二段 burst 必須比第一段小聲一點（機械快門的兩段聲不一樣大）。
        var firstMax = 0
        for (i in 0 until 30 * 44100 / 1000) firstMax = maxOf(firstMax, abs(data[i].toInt()))
        var secondMax = 0
        for (i in 65 * 44100 / 1000 until 90 * 44100 / 1000) {
            secondMax = maxOf(secondMax, abs(data[i].toInt()))
        }
        assertTrue("第一段 burst 必須比第二段大聲", firstMax > secondMax)
        assertTrue("第一段 burst 必須真的有聲音", firstMax > 1000)
        assertTrue("第二段 burst 必須真的有聲音", secondMax > 1000)
    }
}

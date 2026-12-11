package com.workcamera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v3.3 回歸測試：鎖住阿源 2026-12-12 01:33 回報的閃退與圖示問題——
 * 1. 按拍照立刻閃退：v3.2 的白閃動畫用 lifecycleScope 啟動 Animatable，
 *    裡面沒有 MonotonicFrameClock，animateTo() 直接拋
 *    IllegalStateException。改用 rememberCoroutineScope()（自帶時鐘），
 *    並把 triggerFlash 整段包 try/catch，白閃出錯也不能再閃退；
 * 2. 繼續按就當機：takePicture 同步拋錯或 processPhoto 出錯時
 *    isCapturing 沒放開，拍照鍵一直被擋住。改 try/catch 保證放開；
 * 3. 圖示邊邊透明：底色 #222124 在深色桌布上看不見邊界。改成鋼灰
 *    #4A4B4F，前景圖、背景層、各密度 legacy／round 全部同步，
 *    且全部 PNG 必須是 RGB（無 alpha 通道）、角落必須是底色。
 * 測試在 app 模組目錄下執行。
 */
class CameraV33Test {

    private fun read(relative: String): String {
        val f = File(relative)
        assertTrue("找不到 $relative（測試需在 app 模組目錄下執行）", f.exists())
        return f.readText()
    }

    // 最小 PNG 讀取器（v3.2 同款，java.desktop 不在測試 classpath，
    // 不能用 javax.imageio）：讀尺寸、像素與 IHDR 色彩型別。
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

        /** IHDR 色彩型別：2 = RGB（無 alpha 通道，整張不透明），6 = RGBA。 */
        fun colorType(file: File): Int {
            val bytes = file.readBytes()
            require(bytes.size > 25) { "不是 PNG" }
            return bytes[25].toInt() and 0xFF
        }
    }

    @Test
    fun flashAnimationUsesComposeScopeWithFrameClock() {
        // v3.2 閃退的根本原因：triggerFlash 用 lifecycleScope 啟動
        // Animatable.animateTo()，那個 scope 沒有 MonotonicFrameClock，
        // 按一下就拋 IllegalStateException。必須用 Compose 的 scope
        //（rememberCoroutineScope，自帶 MonotonicFrameClock）啟動動畫。
        val src = read("src/main/java/com/workcamera/ui/CameraScreen.kt")
        assertTrue(
            "白閃動畫必須用 rememberCoroutineScope()（自帶 MonotonicFrameClock）",
            src.contains("val flashScope = rememberCoroutineScope()")
        )
        assertTrue(
            "白閃動畫必須由 flashScope 啟動",
            src.contains("flashJob = flashScope.launch {")
        )
        assertTrue(
            "白閃動畫絕對不能再用 lifecycleScope（cameraScope）啟動，" +
                "那裡沒有 MonotonicFrameClock，一按就閃退",
            !src.contains("flashJob = cameraScope.launch")
        )
        assertTrue(
            "白閃動畫必須還在（Animatable 淡出 140ms）",
            src.contains("flashAlpha.animateTo(0f, tween(140))")
        )
    }

    @Test
    fun flashFailureCannotCrashTheApp() {
        // triggerFlash 整段包 try/catch：動畫出錯就把遮罩關掉，
        // 絕對不能讓白閃再把 App 弄閃退。
        val src = read("src/main/java/com/workcamera/ui/CameraScreen.kt")
        val start = src.indexOf("fun triggerFlash()")
        assertTrue("找不到 triggerFlash()", start >= 0)
        val end = src.indexOf("val takePhoto", start)
        assertTrue("找不到 takePhoto（triggerFlash 段落邊界）", end > start)
        val body = src.substring(start, end)
        assertTrue("triggerFlash 外層必須包 try/catch", body.contains("try {"))
        assertTrue("triggerFlash 動畫失敗必須有 catch", body.contains("catch (_: Exception)"))
        assertTrue(
            "動畫失敗時必須把白遮罩關掉（snapTo(0f)），不要一直白著",
            body.contains("flashAlpha.snapTo(0f)")
        )
        assertTrue(
            "被下一次白閃取消是正常的，CancellationException 要重新拋出",
            body.contains("catch (e: CancellationException)")
        )
    }

    @Test
    fun shutterCannotGetStuckWhileCapturing() {
        // 連按、takePicture 同步拋錯、processPhoto 出錯，isCapturing
        // 都必須放開，不然拍照鍵一直被擋住（看起來像當機）。
        val src = read("src/main/java/com/workcamera/ui/CameraScreen.kt")
        val start = src.indexOf("val takePhoto")
        assertTrue("找不到 takePhoto", start >= 0)
        val end = src.indexOf("fun applyZoom", start)
        assertTrue("找不到 applyZoom（takePhoto 段落邊界）", end > start)
        val body = src.substring(start, end)
        assertTrue(
            "拍照進行中必須擋住重複按（isCapturing 檢查）",
            body.contains("if (isCapturing) return@takePhoto")
        )
        assertTrue(
            "takePicture 必須包 try/catch，同步拋錯也要放開 isCapturing",
            body.contains("} catch (e: Exception) {") && body.contains("isCapturing = false")
        )
        val resets = Regex("isCapturing = false").findAll(body).count()
        assertTrue(
            "isCapturing = false 至少要有 3 處（存檔完成、onError、takePicture 拋錯），實際 $resets",
            resets >= 3
        )
        assertTrue(
            "processPhoto 必須包 try/catch，處理失敗不能從協程炸出來閃退",
            body.contains("Watermark.processPhoto(") && body.contains("catch (_: Exception)")
        )
    }

    @Test
    fun shutterSoundNeverCrashes() {
        // 快門聲任何錯誤都不能讓 App 閃退：play() 抓 Throwable、
        // release 後不再碰 SoundPool、合成音效 buffer 用系統最小值保底。
        val src = read("src/main/java/com/workcamera/ShutterSound.kt")
        assertTrue(
            "play() 必須抓 Throwable（不只 Exception），快門聲出錯不能閃退",
            src.contains("catch (_: Throwable)")
        )
        assertTrue(
            "必須有 released 旗標，release 後不再用 SoundPool",
            src.contains("private var released: Boolean") && src.contains("if (released) return")
        )
        assertTrue(
            "合成音效 buffer 必須用 getMinBufferSize 保底，" +
                "不然 MODE_STATIC build() 會拋 IllegalArgumentException",
            src.contains("AudioTrack.getMinBufferSize(") && src.contains("maxOf(data.size * 2")
        )
    }

    @Test
    fun iconFilesAreFullyOpaque() {
        // 圖示邊邊透明的根治：全部圖示 PNG 必須是 RGB（色彩型別 2，
        // 沒有 alpha 通道），整張圖不透明到邊邊角角；四個角落必須是
        // 鋼灰底色 #4A4B4F（v3.3：舊的 #222124 在深色桌布上看不見邊界）。
        val densities = listOf("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")
        for (density in densities) {
            for (icon in listOf("ic_launcher.png", "ic_launcher_round.png")) {
                val f = File("src/main/res/mipmap-$density/$icon")
                assertTrue("必須有 mipmap-$density/$icon", f.exists())
                assertEquals(
                    "$icon（$density）必須是 RGB PNG（色彩型別 2），不得有 alpha 通道",
                    2, Png.colorType(f)
                )
                val (w, h, pixels) = Png.read(f)
                val bg = (0x4A shl 16) or (0x4B shl 8) or 0x4F
                for ((cx, cy) in listOf(0 to 0, w - 1 to 0, 0 to h - 1, w - 1 to h - 1)) {
                    assertEquals(
                        "$icon（$density）角落 ($cx,$cy) 必須是鋼灰底色 #4A4B4F，不得透出桌布",
                        bg, pixels[cy * w + cx]
                    )
                }
            }
        }
        val fg = File("src/main/res/mipmap-xxxhdpi/ic_launcher_foreground.png")
        assertTrue("必須有 adaptive 前景圖", fg.exists())
        assertEquals(
            "adaptive 前景圖必須是 RGB PNG（色彩型別 2），不得有 alpha 通道",
            2, Png.colorType(fg)
        )
        val (fw, fh, fpixels) = Png.read(fg)
        val bg = (0x4A shl 16) or (0x4B shl 8) or 0x4F
        for ((cx, cy) in listOf(0 to 0, fw - 1 to 0, 0 to fh - 1, fw - 1 to fh - 1)) {
            assertEquals(
                "adaptive 前景圖角落 ($cx,$cy) 必須是鋼灰底色 #4A4B4F",
                bg, fpixels[cy * fw + cx]
            )
        }
        val colors = read("src/main/res/values/colors.xml")
        assertTrue(
            "adaptive 背景層必須是鋼灰 #4A4B4F，且跟前景圖底色一致",
            colors.contains("<color name=\"ic_launcher_background_dark\">#4A4B4F</color>")
        )
    }
}

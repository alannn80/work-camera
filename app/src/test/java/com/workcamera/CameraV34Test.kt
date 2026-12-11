package com.workcamera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v3.4 回歸測試：鎖住「拍照聲完全沒聲音」的修復。
 * v3.3 沒聲音的原因（阿源 2026-12-12 01:54 回報，開關開或關都沒聲音）：
 * 1. SoundPool.play() 播失敗回傳 0、不拋例外，v3.3 沒檢查回傳值，
 *    播失敗就直接 return，永遠不掉到合成音效，靜悄悄沒聲音。
 * 2. v3.3 用 USAGE_ASSISTANCE_SONIFICATION（系統音量串流），
 *    在 POCO／HyperOS 上那路音量常被關小或聽不見。
 * 3. 只有系統音效一個 SoundPool 樣本，系統音效檔在這支手機上
 *    可能根本不存在，loaded 永遠 false，每次都走 AudioTrack 退路，
 *    那條退路錯誤全吞掉、沒檢查 write 回傳值，壞了也看不出來。
 * 測試在 app 模組目錄下執行。
 */
class CameraV34Test {

    private fun read(relative: String): String {
        val f = File(relative)
        assertTrue("找不到 $relative（測試需在 app 模組目錄下執行）", f.exists())
        return f.readText()
    }

    @Test
    fun synthesizedWavIsValid() {
        // 合成音效包成的 WAV 必須是標準格式，SoundPool 才載得進去：
        // 44 位元組檔頭＋100ms PCM，RIFF／WAVE／fmt ／data 標記、
        // 取樣率 44100、單聲道 16-bit，PCM 內容跟 synthesizeClickData 一致。
        val wav = ShutterSound.buildClickWav(44100, 0.5f)
        val pcm = ShutterSound.synthesizeClickData(44100, 0.5f)
        assertEquals("WAV 總長必須是 44 位元組檔頭＋100ms PCM", 44 + pcm.size * 2, wav.size)
        fun ascii(at: Int, s: String) {
            assertEquals(
                "WAV 標記必須是 $s",
                s, String(wav, at, s.length, Charsets.US_ASCII)
            )
        }
        ascii(0, "RIFF")
        ascii(8, "WAVE")
        ascii(12, "fmt ")
        ascii(36, "data")
        fun intLE(at: Int): Int =
            (wav[at].toInt() and 0xFF) or ((wav[at + 1].toInt() and 0xFF) shl 8) or
                ((wav[at + 2].toInt() and 0xFF) shl 16) or ((wav[at + 3].toInt() and 0xFF) shl 24)
        fun shortLE(at: Int): Int =
            (wav[at].toInt() and 0xFF) or ((wav[at + 1].toInt() and 0xFF) shl 8)
        assertEquals("RIFF 大小必須是 36＋PCM 位元組數", 36 + pcm.size * 2, intLE(4))
        assertEquals("WAV 必須是 PCM 格式", 1, shortLE(20))
        assertEquals("WAV 必須是單聲道", 1, shortLE(22))
        assertEquals("WAV 取樣率必須是 44100", 44100, intLE(24))
        assertEquals("WAV 必須是 16-bit", 16, shortLE(34))
        assertEquals("data 大小必須是 PCM 位元組數", pcm.size * 2, intLE(40))
        // PCM 內容必須跟 synthesizeClickData 一字不差（小端序）。
        for (i in pcm.indices) {
            assertEquals("WAV 的 PCM 第 $i 個取樣必須跟合成資料一致", pcm[i].toInt(), shortLE(44 + i * 2).let {
                if (it >= 32768) it - 65536 else it
            })
        }
    }

    @Test
    fun shutterSoundPreloadsBothSamplesAndChecksPlayResult() {
        // 兩個聲音都要預載進 SoundPool（系統音效＋合成音效 WAV），
        // 載好才播；play() 回傳 0 一定要換下一個試，不能直接 return。
        val src = read("src/main/java/com/workcamera/ShutterSound.kt")
        assertTrue(
            "合成音效必須寫成 WAV 預載進 SoundPool（不能只靠 AudioTrack 退路）",
            src.contains("buildClickWav") && src.contains("synthSoundId")
        )
        assertTrue(
            "SoundPool.load 必須是非同步追蹤（OnLoadCompleteListener 記載好的 sampleId）",
            src.contains("setOnLoadCompleteListener") && src.contains("loadedIds")
        )
        assertTrue(
            "播系統音效必須檢查 play() 回傳值（回傳 0＝播失敗，要換下一個試）",
            src.contains("soundPool.play(soundId, VOLUME, VOLUME") &&
                src.contains("if (streamId != 0) return")
        )
        assertTrue(
            "系統音效播失敗必須換播合成音效（SoundPool 裡預載的 WAV）",
            src.contains("soundPool.play(synthSoundId, VOLUME, VOLUME")
        )
        val playStart = src.indexOf("fun play()")
        val sysAt = src.indexOf("soundPool.play(soundId", playStart)
        val synthAt = src.indexOf("soundPool.play(synthSoundId", playStart)
        val fallbackAt = src.indexOf("playSynthesizedClick()", playStart)
        assertTrue(
            "播放順序必須是系統音效 → 合成音效 → AudioTrack 退路",
            playStart >= 0 && sysAt > playStart && synthAt > sysAt && fallbackAt > synthAt
        )
    }

    @Test
    fun shutterSoundUsesAudibleMediaStream() {
        // v3.3 的 USAGE_ASSISTANCE_SONIFICATION 走系統音量串流，
        // 在 POCO／HyperOS 上常被關小或聽不見；必須改走媒體串流。
        val src = read("src/main/java/com/workcamera/ShutterSound.kt")
        assertTrue(
            "快門聲必須走媒體串流（USAGE_MEDIA），跟媒體音量走、一定聽得到",
            src.contains("AudioAttributes.USAGE_MEDIA")
        )
        assertTrue(
            "不得再用系統音量串流（USAGE_ASSISTANCE_SONIFICATION）——註解裡說明舊做法不算",
            !src.contains("setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)")
        )
    }

    @Test
    fun audioTrackFallbackChecksWritesAndLogs() {
        // 最後退路（AudioTrack）不能再靜悄悄失敗：串流模式、write 回傳值
        // 一定要檢查、失敗要 Log；buffer 仍要用系統最小值保底。
        val src = read("src/main/java/com/workcamera/ShutterSound.kt")
        assertTrue(
            "最後退路必須用 AudioTrack 串流模式（MODE_STREAM）",
            src.contains("AudioTrack.MODE_STREAM")
        )
        assertTrue(
            "AudioTrack write 的回傳值一定要檢查（負值＝寫失敗）",
            src.contains("val written = track.write(") && src.contains("written < 0")
        )
        assertTrue(
            "播放失敗必須 Log 留痕，不能再靜悄悄沒聲音",
            src.contains("Log.w(TAG")
        )
        assertTrue(
            "合成音效 buffer 仍必須用 getMinBufferSize 保底",
            src.contains("AudioTrack.getMinBufferSize(") && src.contains("maxOf(data.size * 2")
        )
    }

    @Test
    fun shutterSoundStillGatedBySwitch() {
        // 開關開著按拍照一定有聲音、關掉一定沒聲音：播放只在
        // settings.shutterSoundEnabled 為 true 時叫，開關預設開。
        val camera = read("src/main/java/com/workcamera/ui/CameraScreen.kt")
        assertTrue(
            "拍照成功時快門聲必須看開關，關掉就沒聲音",
            camera.contains("if (settings.shutterSoundEnabled)") &&
                camera.contains("shutterSound.play()")
        )
        val sound = read("src/main/java/com/workcamera/ShutterSound.kt")
        assertTrue(
            "ShutterSound 必須接 Context（合成音效 WAV 寫進快取預載）",
            sound.contains("class ShutterSound(context: Context)")
        )
        assertTrue(
            "CameraScreen 必須把 applicationContext 傳給 ShutterSound",
            camera.contains("ShutterSound(context.applicationContext)")
        )
    }
}

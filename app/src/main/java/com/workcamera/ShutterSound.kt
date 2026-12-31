package com.workcamera

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.SoundPool
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Collections
import kotlin.math.exp
import kotlin.random.Random

/**
 * v3.4 快門聲：修 v3.3「完全沒聲音」。
 *
 * v3.3 沒聲音的原因（阿源 2026-12-12 01:54 回報，開關開或關都沒聲音）：
 * 1. SoundPool.play() 播失敗時回傳 0、不會拋例外，v3.3 沒檢查回傳值，
 *    播失敗就直接 return，永遠不會掉到合成音效，靜悄悄沒聲音。
 * 2. v3.3 用 USAGE_ASSISTANCE_SONIFICATION（系統音量串流），
 *    在 POCO／HyperOS 上這路音量常被關小或聽不見；改走媒體串流
 *    （USAGE_MEDIA），跟媒體音量走，一定聽得到。
 * 3. 只有系統音效一個 SoundPool 樣本：/system/media/audio/ui/camera_click.ogg
 *    在這支手機上可能根本不存在，loaded 永遠是 false，每次都走
 *    AudioTrack 執行緒退路；那條退路錯誤全吞掉、沒檢查 write 回傳值、
 *    也沒 log，壞了也看不出來。
 * 開關本身沒壞（預設開、設定頁會存、拍照成功時會讀），所以開關開關
 * 都一樣沒聲音——是聲音路徑本身壞了。
 *
 * v3.4 改法：
 * - 聲音預載一次：系統音效＋合成音效（寫成 WAV 檔）兩個都載進
 *   SoundPool，OnLoadCompleteListener 逐個記住載好了；播的時候只播
 *   已載好的，play() 回傳 0 就換下一個試。
 * - 播的順序：系統音效 → 合成音效（SoundPool）→ AudioTrack 串流
 *   模式最後退路；三層都試過才放棄，開關開著按拍照一定有「卡扎」聲。
 * - 音量固定一半（VOLUME = 0.5f），開關在設定裡（預設開），
 *   關掉就完全沒聲音。開關要真的能關掉，不要做成強制音效。
 * - 失敗要 Log.w 留痕（不要再靜悄悄失敗），但任何錯誤都不能讓 App 閃退。
 */
class ShutterSound(context: Context) {

    private val appContext: Context = context.applicationContext
    private val audioManager: AudioManager? =
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    /** v4.5 音量鎖定：播放前暫存的媒體音量，播完還原（-1＝沒在鎖定中）。 */
    @Volatile private var savedStreamVolume: Int = -1
    private var restoreVolumeRunnable: Runnable? = null

    /**
     * v4.5：把媒體串流音量暫時拉到最大（鎖定），400ms 後還原成原本的。
     * 連按拍照時只記第一次的原音量、還原時間往後延，不會把音量留在最大。
     */
    private fun lockVolumeToMax() {
        val am = audioManager ?: return
        try {
            if (savedStreamVolume < 0) {
                savedStreamVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            }
            am.setStreamVolume(
                AudioManager.STREAM_MUSIC,
                am.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
                0
            )
            restoreVolumeRunnable?.let { mainHandler.removeCallbacks(it) }
            val restore = Runnable {
                val saved = savedStreamVolume
                savedStreamVolume = -1
                if (saved >= 0) {
                    try {
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, saved, 0)
                    } catch (_: Exception) {
                    }
                }
            }
            restoreVolumeRunnable = restore
            mainHandler.postDelayed(restore, 400)
        } catch (_: Exception) {
            // 拉音量失敗就照原本音量播，不影響拍照。
        }
    }

    companion object {
        private const val TAG = "ShutterSound"
        /** v4.5 快門聲音量：固定 70%（鎖定），不受手機媒體音量影響。
         * 播放前先把媒體串流音量暫時拉到最大、播完還原，
         * 再以 VOLUME=0.7 播放，實際音量永遠是 70%。 */
        const val VOLUME = 0.7f
        /** 系統快門音效（原生相機用的就是這個檔案）。 */
        const val SYSTEM_SHUTTER_PATH = "/system/media/audio/ui/camera_click.ogg"
        /** 合成音效寫成的 WAV 檔名（放 App 快取，預載進 SoundPool 用）。 */
        const val SYNTH_WAV_NAME = "shutter_click.wav"

        /**
         * 合成的「卡扎」聲（純函式，方便單元測試）：兩段短促噪音 burst，
         * 第一段 30ms 較大聲、間隔 35ms 後第二段 25ms 較小聲，
         * 各自指數衰減，聽起來像機械快門。總長 100ms。
         * 振幅上限就是 volume（0.5f 時最大聲只有原來的一半）。
         */
        fun synthesizeClickData(sampleRate: Int = 44100, volume: Float = VOLUME): ShortArray {
            val totalMs = 100
            val total = sampleRate * totalMs / 1000
            val data = ShortArray(total)
            val random = Random(1234)
            // 一階低通：白噪音直接播太尖，濾一下才像機械「卡扎」。
            var filtered = 0f
            fun burst(startMs: Int, durationMs: Int, peak: Float) {
                val start = sampleRate * startMs / 1000
                val n = sampleRate * durationMs / 1000
                for (i in 0 until n) {
                    val noise = random.nextFloat() * 2f - 1f
                    filtered += 0.25f * (noise - filtered)
                    val envelope = exp(-4.0 * i / n).toFloat()
                    data[start + i] = (filtered * envelope * peak * Short.MAX_VALUE).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort()
                }
            }
            burst(0, 30, volume)
            burst(65, 25, volume * 0.7f)
            return data
        }

        /**
         * 把合成的「卡扎」聲包成標準 WAV（16-bit PCM、單聲道，
         * 純函式、不用 Android 框架就能測）：44 位元組檔頭＋PCM 資料。
         * SoundPool 只能載檔案／資源，不能直接吃 PCM 陣列，
         * 所以先寫成 WAV 檔再 load，合成音效也能走 SoundPool 播。
         */
        fun buildClickWav(sampleRate: Int = 44100, volume: Float = VOLUME): ByteArray {
            val pcm = synthesizeClickData(sampleRate, volume)
            val dataSize = pcm.size * 2
            val out = ByteArrayOutputStream(44 + dataSize)
            fun writeAscii(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
            fun writeIntLE(v: Int) {
                out.write(v and 0xFF)
                out.write((v shr 8) and 0xFF)
                out.write((v shr 16) and 0xFF)
                out.write((v shr 24) and 0xFF)
            }
            fun writeShortLE(v: Int) {
                out.write(v and 0xFF)
                out.write((v shr 8) and 0xFF)
            }
            writeAscii("RIFF")
            writeIntLE(36 + dataSize)
            writeAscii("WAVE")
            writeAscii("fmt ")
            writeIntLE(16)
            writeShortLE(1) // PCM
            writeShortLE(1) // 單聲道
            writeIntLE(sampleRate)
            writeIntLE(sampleRate * 2) // byte rate
            writeShortLE(2) // block align
            writeShortLE(16) // bits per sample
            writeAscii("data")
            writeIntLE(dataSize)
            val buf = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
            for (s in pcm) buf.putShort(s)
            out.write(buf.array())
            return out.toByteArray()
        }
    }

    // v3.4：改走媒體串流（USAGE_MEDIA）。v3.3 用
    // USAGE_ASSISTANCE_SONIFICATION（系統音量串流），在 POCO／HyperOS
    // 上那路音量常被關小或聽不見；媒體串流跟媒體音量走，一定聽得到。
    private val soundPool: SoundPool? = try {
        SoundPool.Builder()
            .setMaxStreams(2)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
    } catch (e: Exception) {
        Log.w(TAG, "SoundPool 建立失敗", e)
        null
    }

    /** 系統快門音效的 sampleId（0＝沒載）。 */
    private var soundId: Int = 0
    /** 合成音效（WAV）的 sampleId（0＝沒載）。 */
    private var synthSoundId: Int = 0
    /** 已經載好的 sampleId（SoundPool.load 是非同步的，載好才標記）。 */
    private val loadedIds = Collections.synchronizedSet(mutableSetOf<Int>())

    // v3.3：release 之後就不再碰 SoundPool（釋放後再 play 會拋錯）。
    @Volatile
    private var released: Boolean = false

    init {
        if (soundPool != null) {
            soundPool.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) {
                    loadedIds.add(sampleId)
                } else {
                    Log.w(TAG, "快門音效載入失敗 sampleId=$sampleId status=$status")
                }
            }
            // 系統快門音效存在才載入。
            val file = File(SYSTEM_SHUTTER_PATH)
            if (file.exists()) {
                soundId = soundPool.load(SYSTEM_SHUTTER_PATH, 1)
                if (soundId == 0) Log.w(TAG, "系統快門音效 load 失敗（回傳 0）")
            } else {
                Log.w(TAG, "系統快門音效不存在：$SYSTEM_SHUTTER_PATH，改用合成音效")
            }
            // 合成音效：不管系統音效在不在，一定預載一次，
            // 系統音效不在或播失敗時保證還有聲音。
            try {
                val wavFile = File(context.cacheDir, SYNTH_WAV_NAME)
                wavFile.writeBytes(buildClickWav(44100, 1f))
                synthSoundId = soundPool.load(wavFile.absolutePath, 1)
                if (synthSoundId == 0) Log.w(TAG, "合成音效 load 失敗（回傳 0）")
            } catch (e: Exception) {
                Log.w(TAG, "合成音效預載失敗", e)
            }
        }
    }

    /**
     * 播放快門聲（音量一半）。順序：系統音效 → 合成音效（SoundPool）
     * → AudioTrack 串流模式最後退路。play() 回傳 0 代表播失敗，
     * 一定要換下一個試，不能直接 return（v3.3 就是這樣靜悄悄沒聲音的）。
     * 三層都失敗才放棄；失敗要 Log，不要再靜悄悄失敗。
     */
    fun play() {
        // v3.3：快門聲整段包住，任何錯誤（包含 Error）都不能讓 App 閃退；
        // 沒聲音就沒聲音，拍照流程照走。
        if (released) return
        // v4.5：音量鎖定 70%——先把媒體音量拉到最大再以 0.7 播放，
        // 手機音量開多大都不影響快門聲大小，播完自動還原。
        lockVolumeToMax()
        try {
            if (soundPool != null && soundId != 0 && loadedIds.contains(soundId)) {
                val streamId = soundPool.play(soundId, VOLUME, VOLUME, 1, 0, 1f)
                if (streamId != 0) return
                Log.w(TAG, "系統快門音效 play 失敗（回傳 0），改播合成音效")
            }
            if (soundPool != null && synthSoundId != 0 && loadedIds.contains(synthSoundId)) {
                val streamId = soundPool.play(synthSoundId, VOLUME, VOLUME, 1, 0, 1f)
                if (streamId != 0) return
                Log.w(TAG, "合成音效 play 失敗（回傳 0），改走 AudioTrack")
            }
            playSynthesizedClick()
        } catch (_: Throwable) {
            // 快門聲出任何問題都忽略，絕對不能影響拍照。
        }
    }

    fun release() {
        released = true
        try {
            soundPool?.release()
        } catch (_: Exception) {
        }
    }

    /**
     * 最後退路：合成的「卡扎」聲走 AudioTrack 串流模式播，
     * 背景執行緒播完就釋放。v3.3 的 MODE_STATIC 版寫完不檢查回傳值、
     * 錯誤全吞掉，壞了也看不出來；這裡改串流模式、write 的回傳值
     * 一定要檢查、失敗要 Log。
     */
    private fun playSynthesizedClick() {
        Thread {
            try {
                val sampleRate = 44100
                val data = synthesizeClickData(sampleRate, VOLUME)
                // v3.3：buffer 不能小於系統要求的最小值，
                // 不然 build() 直接拋 IllegalArgumentException。
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                val bufSize = maxOf(data.size * 2, if (minBuf > 0) minBuf else 0)
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(bufSize)
                    .build()
                track.play()
                // 串流模式：write 寫多少算多少，回傳值一定要檢查，
                // 寫失敗（負值）就停下來、不要靜悄悄播空氣。
                var offset = 0
                while (offset < data.size) {
                    val written = track.write(data, offset, data.size - offset)
                    if (written < 0) {
                        Log.w(TAG, "AudioTrack write 失敗：$written")
                        break
                    }
                    if (written == 0) {
                        Thread.sleep(5)
                        continue
                    }
                    offset += written
                }
                // 播完再釋放（100ms 的音，留 150ms 緩衝）。
                Thread.sleep(150)
                try {
                    track.stop()
                } catch (_: Exception) {
                }
                track.release()
            } catch (t: Throwable) {
                Log.w(TAG, "合成音效播放失敗", t)
            }
        }.start()
    }
}

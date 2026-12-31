package com.workcamera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v4.5：錄影、定位（可開關，水印下面一行定位位置）、
 * 語言增加簡體中文與英文、快門聲固定 70% 音量鎖定。
 */
class CameraV45Test {

    private fun read(path: String): String {
        val f = File(path)
        assertTrue("找不到 $path", f.exists())
        return f.readText()
    }

    @Test
    fun shutterVolumeLockedAt70Percent() {
        assertEquals(0.7f, ShutterSound.VOLUME, 0.0001f)
        val src = read("src/main/java/com/workcamera/ShutterSound.kt")
        assertTrue("播放前必須把媒體音量拉到最大（鎖定）",
            src.contains("getStreamMaxVolume(AudioManager.STREAM_MUSIC)"))
        assertTrue("播完必須還原原本音量",
            src.contains("savedStreamVolume"))
    }

    @Test
    fun i18nHasSimplifiedAndEnglish() {
        I18n.language = AppLanguage.ZH_TW
        assertEquals("設定", I18n.tr("設定"))
        I18n.language = AppLanguage.ZH_CN
        assertEquals("设置", I18n.tr("設定"))
        assertEquals("录影", I18n.tr("錄影"))
        I18n.language = AppLanguage.EN
        assertEquals("Settings", I18n.tr("設定"))
        assertEquals("Video", I18n.tr("錄影"))
        assertEquals("Deleted 3 items", I18n.tr("已刪除 %s 張", 3))
        I18n.language = AppLanguage.ZH_TW
    }

    @Test
    fun videoRecordingWired() {
        val cam = read("src/main/java/com/workcamera/ui/CameraScreen.kt")
        assertTrue("必須綁 VideoCapture", cam.contains("VideoCapture.withOutput"))
        assertTrue("必須有開始／停止錄影", cam.contains("toggleRecording"))
        assertTrue("影片存 App 內部相簿", cam.contains("PhotoStore.newVideoFile"))
        val gradle = read("build.gradle.kts")
        assertTrue("必須加 camera-video 依賴", gradle.contains("camera-video"))
        val manifest = read("src/main/AndroidManifest.xml")
        assertTrue("錄影收音權限", manifest.contains("RECORD_AUDIO"))
    }

    @Test
    fun locationToggleAndWatermarkLine() {
        val settings = read("src/main/java/com/workcamera/AppSettings.kt")
        assertTrue("定位開關設定", settings.contains("locationEnabled"))
        assertTrue("語言設定", settings.contains("AppLanguage"))
        val cam = read("src/main/java/com/workcamera/ui/CameraScreen.kt")
        assertTrue("定位位置顯示在水印下面", cam.contains("currentAddress"))
        assertTrue("座標換地址", cam.contains("Geocoder"))
        val manifest = read("src/main/AndroidManifest.xml")
        assertTrue("定位權限", manifest.contains("ACCESS_FINE_LOCATION"))
        val dialog = read("src/main/java/com/workcamera/ui/SettingsDialog.kt")
        assertTrue("設定裡有語言選擇", dialog.contains("AppLanguage.values()"))
        assertTrue("設定裡有定位開關", dialog.contains("locationEnabled"))
    }

    @Test
    fun galleryHandlesVideo() {
        val store = read("src/main/java/com/workcamera/PhotoStore.kt")
        assertTrue("相簿要列出 mp4", store.contains(".mp4"))
        val gallery = read("src/main/java/com/workcamera/ui/GalleryScreen.kt")
        assertTrue("影片要在 App 裡播放", gallery.contains("VideoView"))
    }
}

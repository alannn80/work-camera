package com.workcamera

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v3.1 回歸測試：鎖住阿源 2026-12-11 22:44 回報的兩個修復點——
 * 1. 自動銷毀天數 1–7 天全部點得到（設定頁那一排原本放不下，5–7 天被切在
 *    對話框外面）；2. 看大圖可左右滑動切換上一張／下一張，不用回相簿重點。
 * 測試在 app 模組目錄下執行。
 */
class GalleryV31Test {

    private fun read(relative: String): String {
        val f = File(relative)
        assertTrue("找不到 $relative（測試需在 app 模組目錄下執行）", f.exists())
        return f.readText()
    }

    @Test
    fun retentionDaysRowIsScrollableSoAllSevenDaysAreReachable() {
        val src = read("src/main/java/com/workcamera/ui/SettingsDialog.kt")
        // 七顆按鈕必須是 1..7 天
        assertTrue("保留天數必須是 0..7（0 是不刪除）", src.contains("for (days in 0..7)"))
        // 那一排必須可以左右滑動，5–7 天才點得到
        assertTrue(
            "保留天數那一排必須加 horizontalScroll，否則 5–7 天被切在對話框外面",
            src.contains("horizontalScroll(rememberScrollState())")
        )
        // 選中的那天照舊用 FilterChip 的 selected 狀態標示（紫色）
        assertTrue(
            "選中的天數必須用 FilterChip selected 標示",
            src.contains("selected = retentionDays == days")
        )
    }

    @Test
    fun photoViewerIsSwipeablePager() {
        val src = read("src/main/java/com/workcamera/ui/GalleryScreen.kt")
        assertTrue(
            "看大圖必須用 HorizontalPager 才能左右滑",
            src.contains("HorizontalPager(")
        )
        assertTrue(
            "必須 import HorizontalPager",
            src.contains("import androidx.compose.foundation.pager.HorizontalPager")
        )
        assertTrue(
            "必須用 rememberPagerState 記住目前頁數",
            src.contains("rememberPagerState(")
        )
        assertTrue(
            "必須 import rememberPagerState",
            src.contains("import androidx.compose.foundation.pager.rememberPagerState")
        )
        // 頁數 = 照片總數，初始頁是點開的那張
        assertTrue(
            "pager 頁數必須是照片總數",
            src.contains("rememberPagerState(initialPage = startIndex) { photos.size }")
        )
        assertTrue(
            "初始頁必須是點開的那張照片在清單裡的位置",
            src.contains("indexOfFirst { it.file.absolutePath == photo.file.absolutePath }")
        )
        // 點開不同照片時 pager 要從那張開始，不沿用上一次的頁數
        assertTrue(
            "必須用 key 讓點開不同照片時 pager 重新從那張開始",
            src.contains("key(photo.file.absolutePath)")
        )
    }

    @Test
    fun viewerActionsFollowCurrentPagePhoto() {
        val src = read("src/main/java/com/workcamera/ui/GalleryScreen.kt")
        val viewerStart = src.indexOf("viewing?.let")
        assertTrue("找不到看大圖對話框", viewerStart >= 0)
        val viewerBlock = src.substring(viewerStart, src.indexOf("deleting?.let", viewerStart))
        // 目前那張照片由 pager 目前頁數決定
        assertTrue(
            "目前照片必須跟著 pager 目前頁數走",
            viewerBlock.contains("photos.getOrNull(pagerState.currentPage) ?: photo")
        )
        // 日期、分享、刪除、存到手機相簿全部用目前那張，不能還用點開那張
        assertTrue(
            "日期必須顯示目前滑到的那張",
            viewerBlock.contains("Date(currentPhoto.timestampMillis)")
        )
        assertTrue(
            "分享必須分享目前滑到的那張",
            viewerBlock.contains("currentPhoto.file")
        )
        assertTrue(
            "刪除必須刪除目前滑到的那張",
            viewerBlock.contains("deleting = currentPhoto")
        )
        assertTrue(
            "存到手機相簿必須存目前滑到的那張",
            viewerBlock.contains("saveSingleToPhoneAlbum(currentPhoto)")
        )
    }

    @Test
    fun viewerShowsOnePhotoPerPage() {
        val src = read("src/main/java/com/workcamera/ui/GalleryScreen.kt")
        val viewerStart = src.indexOf("viewing?.let")
        assertTrue("找不到看大圖對話框", viewerStart >= 0)
        val viewerBlock = src.substring(viewerStart, src.indexOf("deleting?.let", viewerStart))
        // 每頁一張照片，用該頁的照片檔顯示
        assertTrue(
            "pager 每頁必須顯示該頁的照片",
            viewerBlock.contains("val pagePhoto = photos[page]")
        )
        assertTrue(
            "pager 每頁必須顯示該頁的照片檔",
            viewerBlock.contains("model = pagePhoto.file")
        )
    }
}

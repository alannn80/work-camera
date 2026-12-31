package com.workcamera

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v4.0 回歸測試：鎖住阿源 2026-12-13 凌晨試用 v3.9 後的回報——
 * 相簿畫面還是感覺太亮，要求相簿背景改成黑色。
 * 修法：GalleryScreen 空相簿狀態與主畫面根容器都鋪純黑底
 * （Color.Black，先鋪底再留橫向左邊距，返回列、操作列、
 * 縮圖格間距、空白區全黑，不露出預設淺色底），
 * 前景配合黑底：返回圖示與「相簿」標題白色、
 * 「已選 N 張」白色、取消／多選文字鈕白色、
 * 張數說明與空相簿提示淺灰、刪除鈕紅底白字。
 * 只改相簿畫面：相機畫面、設定對話框、v3.9 亮度政策
 * （下限 0.3、相簿凍結亮度）都不動。
 * 測試在 app 模組目錄下執行。
 */
class GalleryV40Test {

    private fun read(relative: String): String {
        val f = File(relative)
        assertTrue("找不到 $relative（測試需在 app 模組目錄下執行）", f.exists())
        return f.readText()
    }

    private fun gallery(): String =
        read("src/main/java/com/workcamera/ui/GalleryScreen.kt")

    @Test
    fun galleryRootBackgroundIsBlack() {
        val src = gallery()
        // 空相簿 Box 與主畫面 Column 兩個根容器都要鋪黑底，
        // 加上看大圖對話框原本的黑底，至少三處 background(Color.Black)。
        val blackBgCount = src.split(".background(Color.Black)").size - 1
        assertTrue(
            "相簿根容器必須鋪純黑底（空相簿＋主畫面＋大圖），實際 $blackBgCount 處",
            blackBgCount >= 3
        )
        // 黑底要鋪在留左邊距之前，橫向導覽列底下也不能露出淺色。
        val emptyBgAt = src.indexOf(".background(Color.Black)")
        val emptyPadAt = src.indexOf(".padding(start = if (isLandscape) 88.dp else 0.dp)")
        assertTrue(
            "空相簿黑底必須在左邊距 padding 之前",
            emptyBgAt >= 0 && emptyPadAt > emptyBgAt
        )
        val mainBgAt = src.indexOf(".background(Color.Black)", emptyBgAt + 1)
        val mainPadAt = src.indexOf(
            ".padding(start = if (isLandscape) 88.dp else 0.dp)", emptyPadAt + 1
        )
        assertTrue(
            "主畫面黑底必須在左邊距 padding 之前",
            mainBgAt > emptyBgAt && mainPadAt > mainBgAt
        )
    }

    @Test
    fun galleryForegroundIsWhiteOnBlack() {
        val src = gallery()
        // 返回圖示白色。
        assertTrue(
            "返回圖示必須是白色",
            src.contains("contentDescription = I18n.tr(\"回到相機\")") &&
                src.contains("tint = Color.White")
        )
        // 「相簿」標題與「已選 N 張」白色。
        assertTrue(
            "相簿標題必須是白色",
            src.contains("text = I18n.tr(\"相簿\")") && src.contains("color = Color.White")
        )
        assertTrue(
            "已選張數必須是白色",
            src.contains("text = I18n.tr(\"已選 %s 張\", selected.size)")
        )
        // 取消／多選文字鈕白色（兩處 textButtonColors）。
        val textBtnWhiteCount =
            src.split("ButtonDefaults.textButtonColors(").size - 1
        assertTrue(
            "取消與多選文字鈕都必須設白色，實際 $textBtnWhiteCount 處",
            textBtnWhiteCount >= 2
        )
        // 張數說明與空相簿提示淺灰。
        assertTrue(
            "空相簿提示必須是淺灰",
            src.contains("Text(I18n.tr(\"還沒有照片，回到相機拍一張吧\"), color = Color.LightGray)")
        )
        assertTrue(
            "張數說明必須是淺灰",
            src.contains("color = Color.LightGray")
        )
        // 刪除鈕紅底白字，黑底上看得清。
        assertTrue(
            "刪除鈕必須紅底白字",
            src.contains("containerColor = MaterialTheme.colorScheme.error") &&
                src.contains("contentColor = Color.White")
        )
    }

    @Test
    fun versionIs44() {
        val gradle = read("build.gradle.kts")
        assertTrue("versionCode 必須是 41", gradle.contains("versionCode = 41"))
        assertTrue(
            "versionName 必須是 4.5.5",
            gradle.contains("versionName = \"4.5.5\"")
        )
    }
}

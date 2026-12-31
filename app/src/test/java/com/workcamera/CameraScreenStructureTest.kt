package com.workcamera

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v1.8 回歸測試：拍照鍵消失的真正原因是 ShutterButton 的 Icon 沒有指定
 * tint，沿用淺色主題的深色 LocalContentColor，黑圖示壓在黑底上完全看不見
 * （v1.7 截圖裡拍照鍵其實有排進版面，只是看不見）。這組測試直接讀原始碼，
 * 鎖住：拍照鍵圖示有明確 tint、橫向拍照鍵不在可捲動容器裡、
 * 預覽用 FIT_CENTER 完整顯示且比例跟存檔裁切一致（v2.2 所見即所得，
 * v1.8 的 FILL_CENTER 會把預覽裁掉、跟照片對不上）。
 * v2.3 再鎖：存檔旋轉角在存檔當下用顯示旋轉重算、裁切跟轉正後照片
 * 本身的橫直走、解析度逐檔降級重試、橫向變焦按鈕在固定區、
 * 變焦重套不會把檔位偷偷壓回 1.0x。
 * v2.6 改鎖：targetRotation（Preview 和 ImageCapture 都要）以顯示旋轉
 * （系統值）為準，不再用感應器 listener；
 * v2.5 的橫直防呆補轉已拿掉（只比框的橫直就轉點陣圖會把內容轉歪）；
 * 預覽水印固定放上面中間，存檔水印維持設定（右上）不動。
 * v2.8 改鎖：顯示旋轉改變不再重新綁定（只改 ImageCapture.targetRotation，
 * 預覽由 PreviewView 自己處理轉向）；預覽水印直版、橫版分開存位置，
 * 轉向不互竄、不撞按鈕。
 * 測試在 app 模組目錄下執行。
 */
class CameraScreenStructureTest {

    private fun source(): String {
        val f = File("src/main/java/com/workcamera/ui/CameraScreen.kt")
        assertTrue("找不到 CameraScreen.kt（測試需在 app 模組目錄下執行）", f.exists())
        return f.readText()
    }

    /** 從 startIndex 起找第一個 '{'，回傳 brace-matched 的完整區塊文字。 */
    private fun extractBlock(src: String, startIndex: Int): String {
        val open = src.indexOf('{', startIndex)
        assertTrue("找不到區塊開頭", open >= 0)
        var depth = 0
        var i = open
        while (i < src.length) {
            when (src[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return src.substring(open, i + 1)
                }
            }
            i++
        }
        throw IllegalStateException("括號不平衡")
    }

    @Test
    fun shutterIconHasExplicitTint() {
        val src = source()
        val body = extractBlock(src, src.indexOf("fun ShutterButton"))
        assertTrue(
            "拍照鍵圖示必須明確指定 tint（黑底黑圖示會看不見，v1.7 的 bug）",
            body.contains("tint =")
        )
    }

    @Test
    fun landscapeShutterIsInFixedSection() {
        // v2.4：橫向版面不再有可捲動的上段——比例＋閃光燈移到頂列，
        // 右側只剩變焦＋拍照鍵＋縮圖＋相簿的固定列，全部放得下、不用捲動。
        // 拍照鍵必須在固定列裡，絕對不能放在可捲動容器裡（會被捲出螢幕）。
        val src = source()
        // 注意：預覽水印裡也有 if (isLandscape)（v2.0 橫向字體乘 2/3），
        // 要用 "if (isLandscape) {" 才抓得到橫向版面分支。
        val landscape = extractBlock(src, src.indexOf("if (isLandscape) {"))
        assertTrue(
            "橫向版面不得再有可捲動容器（v2.3 比例只剩「1:1」就是可捲動區被擠掉）",
            !landscape.contains("verticalScroll")
        )
        assertTrue("橫向版面必須有拍照鍵", landscape.contains("ShutterButton"))
        assertTrue("橫向必須有固定區放拍照鍵", landscape.contains("固定區"))
    }

    @Test
    fun previewUsesFitCenter() {
        // v2.2 所見即所得：預覽改回 FIT_CENTER 完整顯示、不裁切；
        // 比例跟螢幕不一樣時留黑邊是對的，黑邊以外的才是照片會存下來的範圍。
        // v1.8 的 FILL_CENTER 會把預覽裁掉，預覽跟照片永遠對不上。
        val src = source()
        assertTrue(
            "預覽必須用 FIT_CENTER 完整顯示、不裁切",
            src.contains("scaleType = PreviewView.ScaleType.FIT_CENTER")
        )
        assertTrue(
            "不應再用 FILL_CENTER（會裁掉預覽、跟照片對不上）",
            !src.contains("scaleType = PreviewView.ScaleType.FILL_CENTER")
        )
    }

    @Test
    fun previewAspectRatioMatchesSavedCrop() {
        // v2.2：Preview 必須設跟存檔裁切一樣的有效比例，不然預覽跟照片
        // 永遠對不上（橫拍 3:4 預覽是整個感光元件的 16:9、照片卻裁成 4:3）。
        // 而且 Preview 絕對不能設 target resolution：同一個 use case
        // 同時設 setTargetResolution 和 setTargetAspectRatio 會閃退（v1.2 的教訓）。
        val src = source()
        assertTrue("Preview 必須設目標比例", src.contains("setTargetAspectRatio"))
        assertTrue(
            "Preview 目標比例必須跟有效裁切比例一致",
            src.contains("PhotoRotation.cameraXAspectRatio")
        )
        val previewStart = src.indexOf("Preview.Builder()")
        assertTrue("找不到 Preview.Builder()", previewStart >= 0)
        val previewEnd = src.indexOf("val candidateSizes", previewStart)
        assertTrue("找不到 Preview 區塊結尾", previewEnd > previewStart)
        val previewBlock = src.substring(previewStart, previewEnd)
        assertTrue(
            "Preview 必須設 aspect ratio",
            previewBlock.contains("setTargetAspectRatio")
        )
        assertTrue(
            "Preview 不能設 target resolution（跟 aspect ratio 同設會閃退）",
            !previewBlock.contains("setTargetResolution")
        )
    }

    @Test
    fun imageCaptureStillOnlyTargetResolution() {
        // v2.2：ImageCapture 維持只設 setTargetResolution（4096×2304），
        // 絕對不能加 setTargetAspectRatio。
        val src = source()
        val captureStart = src.indexOf("fun buildCapture")
        assertTrue("找不到 buildCapture", captureStart >= 0)
        val captureEnd = src.indexOf("val capture = buildCapture", captureStart)
        assertTrue("找不到 buildCapture 區塊結尾", captureEnd > captureStart)
        val captureBlock = src.substring(captureStart, captureEnd)
        assertTrue(
            "ImageCapture 必須設目標解析度",
            captureBlock.contains("setTargetResolution")
        )
        assertTrue(
            "ImageCapture 不能設 aspect ratio（跟 resolution 同設會閃退）",
            !captureBlock.contains("setTargetAspectRatio")
        )
    }

    @Test
    fun rotationDoesNotRebindCamera() {
        // v2.8：轉向不要整個重綁（之前顯示旋轉一變就 unbind 再 bind、
        // 還逐檔試解析度，預覽每次轉向都頓一下、黑一下）。轉向只改
        // targetRotation：ImageCapture 由專用的 LaunchedEffect 直接改，
        // 預覽由 PreviewView 自己處理轉向；CameraX 的目標比例跟方向無關
        // （9:16↔16:9 都是 RATIO_16_9，見 PhotoRotationTest），所以轉向
        // 時綁定不用重跑。只有選的比例改變才重新綁定。
        // （舊版測試 previewRebindsOnOrientationChange 鎖的是 v2.2／v2.6
        // 「轉向就重綁」，v2.8 明確改掉，改寫成鎖新行為。）
        val src = source()
        assertTrue(
            "綁定 effect 不得以顯示旋轉為 key（轉向不能觸發重綁）",
            !src.contains("LaunchedEffect(aspectRatio, effectiveRatio, flashMode, previewView, hasPermission, displayRotation)")
        )
        assertTrue(
            "綁定 effect 仍須以選的比例為 key（比例改變才重綁）",
            src.contains("LaunchedEffect(aspectRatio, flashMode, previewView, hasPermission, videoMode)")
        )
        assertTrue(
            "顯示旋轉改變必須直接改 ImageCapture 的 targetRotation（不用重綁的路徑）",
            src.contains("imageCapture?.targetRotation = displayRotation")
        )
        assertTrue(
            "綁定時 Preview 比例仍跟存檔裁切一致（所見即所得不能丟）",
            src.contains("PhotoRotation.cameraXAspectRatio(aspectRatio, deviceDegrees)")
        )
    }

    @Test
    fun watermarkStaysInsideDisplayedPhoto() {
        // v2.2：預覽改 FIT_CENTER 後比例不同會有黑邊，水印必須落在照片
        // 實際顯示的範圍內，不能壓在黑邊上。
        val src = source()
        val overlay = extractBlock(src, src.indexOf("fun WatermarkPreviewOverlay"))
        assertTrue(
            "預覽水印必須用有效裁切比例算顯示範圍",
            overlay.contains("effectiveCropRatio")
        )
        assertTrue(
            "預覽水印必須限制在顯示範圍內",
            overlay.contains("displayWidth") && overlay.contains("displayHeight")
        )
        assertTrue(
            "水印字體基準必須是顯示範圍的寬",
            overlay.contains("val w = displayWidth")
        )
    }

    @Test
    fun controlsAreTranslucentWhite() {
        val src = source()
        assertTrue("控制列必須是半透明白底", src.contains("Color.White.copy(alpha"))
        assertTrue(
            "控制列不得再用實心黑底",
            !src.contains(".background(Color.Black)")
        )
    }

    @Test
    fun previewWatermarkFontIsHalfSize() {
        // v1.9 曾把預覽水印字體縮一半（1.9%）；v4.1 用戶要求
        // 預覽浮水印字體放大一倍，回到預覽寬的 3.8%。
        // 只改預覽的，存檔照片上的水印大小不動。
        val src = source()
        val overlay = extractBlock(src, src.indexOf("fun WatermarkPreviewOverlay"))
        assertTrue(
            "預覽水印字體必須是預覽寬的 3.8%（v4.1 放大一倍）",
            overlay.contains("w * 0.038f")
        )
        assertTrue(
            "預覽水印不得再用 1.9%（v4.1 之前的舊大小）",
            !overlay.contains("w * 0.019f * settings.watermarkSize.factor")
        )
    }

    @Test
    fun savedWatermarkSizeUnchanged() {
        // 存檔照片上的水印基準不動（仍是照片寬的 3.8%），
        // v1.9 只縮預覽的；v2.0 把公式抽成 watermarkTextSize，
        // 基準仍是 0.038f，再乘尺寸檔倍率與橫向 2/3。
        val f = File("src/main/java/com/workcamera/Watermark.kt")
        assertTrue("找不到 Watermark.kt（測試需在 app 模組目錄下執行）", f.exists())
        val src = f.readText()
        assertTrue(
            "存檔水印字體基準必須維持照片寬的 3.8%",
            src.contains("photoWidth * 0.038f")
        )
        assertTrue(
            "橫向照片水印必須再乘 2/3（小三分之一）",
            src.contains("2f / 3f")
        )
    }

    @Test
    fun cropRatioFollowsOrientation() {
        // v1.9：裁切比例要跟著拍照當下的方向走，拍照時必須把
        // deviceDegrees 傳進 processPhoto。
        val src = source()
        assertTrue(
            "拍照時必須把裝置方向傳給 processPhoto",
            src.contains("deviceDegrees = deviceDegrees")
        )
    }

    @Test
    fun takePhotoPassesWatermarkSize() {
        // v2.0：拍照時必須把水印大小檔位傳給 processPhoto，
        // 不然設定頁選了小／大，存檔照片還是中的大小。
        val src = source()
        assertTrue(
            "拍照時必須把水印大小傳給 processPhoto",
            src.contains("watermarkSize = settings.watermarkSize")
        )
    }

    @Test
    fun previewWatermarkFollowsSizeSetting() {
        // v2.0：預覽水印也要跟著水印大小設定走（小 2/3、中 1、大 4/3），
        // 橫向預覽再乘 2/3，跟存檔水印同一套算法。
        val src = source()
        val overlay = extractBlock(src, src.indexOf("fun WatermarkPreviewOverlay"))
        assertTrue(
            "預覽水印字體必須乘上尺寸檔倍率",
            overlay.contains("settings.watermarkSize.factor")
        )
        assertTrue(
            "橫向預覽水印必須再乘 2/3",
            overlay.contains("2f / 3f")
        )
        assertTrue(
            "預覽水印字體基準是預覽寬的 3.8%（v4.1 放大一倍）",
            overlay.contains("w * 0.038f")
        )
    }

    @Test
    fun settingsDialogHasWatermarkSizeOptions() {
        // v2.0：設定頁必須有「水印大小」小／中／大三檔，且按完成要存起來。
        val f = File("src/main/java/com/workcamera/ui/SettingsDialog.kt")
        assertTrue("找不到 SettingsDialog.kt（測試需在 app 模組目錄下執行）", f.exists())
        val src = f.readText()
        assertTrue("設定頁必須有水印大小選項", src.contains("水印大小"))
        assertTrue(
            "水印大小必須用 WatermarkSize 三檔",
            src.contains("WatermarkSize.values()")
        )
        assertTrue(
            "按完成必須把水印大小存進設定",
            src.contains("settings.watermarkSize = watermarkSize")
        )
    }

    @Test
    fun zoomUsesSetZoomRatioWithClamp() {
        // v2.1：變焦三檔 0.6x／1.0x／2.0x，必須用 setZoomRatio 且夾到範圍。
        val src = source()
        assertTrue("變焦必須呼叫 setZoomRatio", src.contains("setZoomRatio"))
        assertTrue("變焦必須夾到裝置支援範圍", src.contains("Zoom.clampZoom"))
        assertTrue("變焦三檔必須存在", src.contains("Zoom.LEVELS"))
        assertTrue(
            "變焦必須讀 cameraInfo.zoomState 的支援範圍",
            src.contains("cameraInfo.zoomState")
        )
        assertTrue("變焦按鈕必須存在", src.contains("ZoomButtons"))
        assertTrue("變焦按鈕必須標示目前檔位", src.contains("zoomLevel == level"))
        assertTrue(
            "重新綁定後變焦要重套，不然會跳回 1.0x",
            src.contains("boundCamera = camera")
        )
    }

    @Test
    fun shutterSoundPlaysOnPhotoSaved() {
        // v3.2：MediaActionSound 的 SHUTTER_CLICK 音量固定最大、調不小，
        // 已改成 SoundPool 播系統快門音效、音量一半，設定裡有關閉開關。
        // 舊測試鎖的是本次任務明確要求拿掉的機制，改鎖新機制。
        val src = source()
        assertTrue("必須用 SoundPool 播快門聲（音量可控）", src.contains("ShutterSound"))
        assertTrue(
            "快門聲必須在拍照成功時播放",
            src.contains("shutterSound.play()")
        )
        assertTrue(
            "快門聲必須看設定開關，關掉就沒聲音",
            src.contains("settings.shutterSoundEnabled")
        )
        assertTrue(
            "不得再用 MediaActionSound（音量固定最大、調不小）",
            !src.contains("MediaActionSound")
        )
    }

    @Test
    fun multiSelectDeleteHasConfirmDialog() {
        // v2.1：相簿多選要有刪除，先跳確認、確認後刪檔、格子更新。
        val f = File("src/main/java/com/workcamera/ui/GalleryScreen.kt")
        assertTrue("找不到 GalleryScreen.kt（測試需在 app 模組目錄下執行）", f.exists())
        val src = f.readText()
        assertTrue("多選模式必須有刪除按鈕", src.contains("confirmDeleteSelected = true"))
        assertTrue(
            "多選刪除必須先跳確認對話框",
            src.contains("刪除選取的照片")
        )
        assertTrue("多選刪除必須真的刪檔", src.contains("deleteSelected()"))
        assertTrue("刪完必須更新相簿格子", src.contains("refresh()"))
    }

    @Test
    fun targetRotationDrivenByDisplayRotation() {
        // v2.6：方向從源頭對——targetRotation（Preview 和 ImageCapture
        // 都要）改以顯示旋轉（系統值）為準，不再用感應器 listener 的值。
        // 感應器在實機上連續多版都不可靠（快門當下還是舊值，橫拍存成
        // 直版；v2.5 事後比橫直補轉 90 度又把內容轉歪成 20:58:28 那張）。
        // v2.8：顯示旋轉改變不再重新綁定——ImageCapture 的 targetRotation
        // 由專用的 LaunchedEffect 直接改，預覽由 PreviewView 自己處理轉向；
        // 只有選的比例改變才重綁（見 rotationDoesNotRebindCamera）。
        val src = source()
        assertTrue(
            "必須監聽顯示旋轉變化（DisplayManager.DisplayListener）",
            src.contains("DisplayManager.DisplayListener")
        )
        assertTrue(
            "必須從 context.display 讀顯示旋轉",
            src.contains("context.display")
        )
        assertTrue(
            "裝置方向必須由顯示旋轉換算回來",
            src.contains("PhotoRotation.deviceDegreesFromDisplayRotation(displayRotation)")
        )
        assertTrue(
            "顯示旋轉改變必須直接改 ImageCapture 的 targetRotation（不用重綁）",
            src.contains("imageCapture?.targetRotation = displayRotation")
        )
        val previewStart = src.indexOf("Preview.Builder()")
        assertTrue("找不到 Preview.Builder()", previewStart >= 0)
        val previewEnd = src.indexOf("val candidateSizes", previewStart)
        assertTrue("找不到 Preview 區塊結尾", previewEnd > previewStart)
        assertTrue(
            "Preview 的 targetRotation 必須用顯示旋轉",
            src.substring(previewStart, previewEnd).contains("setTargetRotation(displayRotation)")
        )
        val captureStart = src.indexOf("fun buildCapture")
        assertTrue("找不到 buildCapture", captureStart >= 0)
        val captureEnd = src.indexOf("val capture = buildCapture", captureStart)
        assertTrue("找不到 buildCapture 區塊結尾", captureEnd > captureStart)
        assertTrue(
            "ImageCapture 的 targetRotation 必須用顯示旋轉",
            src.substring(captureStart, captureEnd).contains("setTargetRotation(displayRotation)")
        )
        assertTrue(
            "不得再用感應器 listener 當方向來源",
            !src.contains("OrientationEventListener")
        )
        assertTrue(
            "不得再用感應器度數算 targetRotation",
            !src.contains("surfaceRotationFor(deviceDegrees)")
        )
    }

    @Test
    fun savePathDoesNotGuessDirectionFromSensors() {
        // v2.6：存檔不再用感應器／顯示旋轉／Configuration 三來源交叉猜方向
        // （v2.4 的 resolveSaveDegrees）——方向在綁定時就由顯示旋轉決定、
        // 寫進 EXIF，processPhoto 直接按 EXIF 轉正；事後不靠補轉。
        val src = source()
        assertTrue(
            "不得再用三來源交叉決定存檔方向",
            !src.contains("resolveSaveDegrees")
        )
        assertTrue(
            "不得再在存檔當下重算旋轉角",
            !src.contains("rotationAtSave")
        )
        assertTrue(
            "不得再用舊的顯示旋轉轉度數 helper",
            !src.contains("currentDisplayDegrees")
        )
        val f = File("src/main/java/com/workcamera/Watermark.kt")
        assertTrue("找不到 Watermark.kt（測試需在 app 模組目錄下執行）", f.exists())
        val wsrc = f.readText()
        assertTrue(
            "processPhoto 不得再吃旋轉角參數",
            !wsrc.contains("rotationDegrees")
        )
        assertTrue(
            "processPhoto 不得再吃顯示旋轉參數",
            !wsrc.contains("displayDegrees")
        )
        assertTrue(
            "processPhoto 不得再吃螢幕橫直參數",
            !wsrc.contains("isDisplayLandscape")
        )
    }

    @Test
    fun savedCropFollowsSelectedRatioAndDisplayOrientation() {
        // v2.7：存檔裁切比例必須跟「選的比例＋顯示旋轉」走（預覽用的同一個
        // 比例），不再看轉正後照片本身的橫直。9:16 直拍在實機上解碼後點陣圖
        // 是橫的，舊的 cropCenterUpright 看點陣圖是橫的就翻成 16:9，
        // 直拍 9:16 存成橫向（21:22:24 那張）。自動翻轉開著或關著都用
        // 同一個裁切（cropCenter，effectiveCropRatio），不再分兩條路。
        val f = File("src/main/java/com/workcamera/Watermark.kt")
        assertTrue("找不到 Watermark.kt（測試需在 app 模組目錄下執行）", f.exists())
        val src = f.readText()
        assertTrue(
            "必須用選的比例＋顯示旋轉裁切（cropCenter）",
            src.contains("cropCenter(upright, aspectRatio, deviceDegrees)")
        )
        assertTrue(
            "不得再有按照片本身橫直裁切的函式（v2.7 已刪除）",
            !src.contains("fun cropCenterUpright")
        )
        assertTrue(
            "存檔管線不得再用點陣圖橫直決定裁切比例",
            !src.contains("cropRatioForBitmap")
        )
        assertTrue(
            "不得再按自動翻轉開關分兩條裁切路",
            !src.contains("if (autoRotate) cropCenterUpright")
        )
    }

    @Test
    fun resolutionRetriesStepwiseBeforeFallback() {
        // v2.3：拍照解析度逐檔降級重試——候選 JPEG 尺寸由大到小排，
        // 依序綁定、成功就停；全部失敗才退回不指定解析度。
        // 之前只試最大一個、失敗就直接掉到 CameraX 預設小尺寸，
        // 橫拍照片只剩 1296×729。
        val src = source()
        assertTrue(
            "必須有候選解析度清單（由大到小）",
            src.contains("getCandidateJpegSizes")
        )
        assertTrue(
            "綁定必須逐檔嘗試候選解析度",
            src.contains("for (candidateSize in candidateSizes + null)")
        )
        assertTrue(
            "舊的只取最大一個的函式必須移除",
            !src.contains("getTargetJpegSize")
        )
    }

    @Test
    fun landscapeZoomButtonsAreInFixedSection() {
        // v2.3：橫向變焦三檔必須在固定區（跟拍照鍵同一區），不能放在
        // 可捲動的上段——橫向操作列總高超過螢幕時，可捲動區會被推到
        // 螢幕外，0.6x／1.0x／2.0x 在橫向就看不到也按不到（v2.2 實測）。
        // v2.4：右側固定列不再有可捲動的上段（比例＋閃光燈已移到頂列），
        // 變焦跟拍照鍵都在同一個固定列裡。
        val src = source()
        val landscape = extractBlock(src, src.indexOf("if (isLandscape) {"))
        assertTrue(
            "橫向版面不得再有可捲動容器",
            !landscape.contains("verticalScroll")
        )
        assertTrue(
            "橫向版面必須有變焦按鈕",
            landscape.contains("ZoomButtons")
        )
        assertTrue(
            "變焦按鈕必須跟拍照鍵在同一固定區",
            landscape.contains("ZoomButtons") && landscape.contains("ShutterButton")
        )
    }

    @Test
    fun landscapeRatioButtonsAreInTopRow() {
        // v2.4：橫向比例只剩「1:1」——v2.3 把變焦移到右側固定區後，
        // 固定區太高、可捲動的上段只剩約 67dp，只夠顯示第一個比例按鈕。
        // 修法：比例＋閃光燈移到橫向頂列（橫排，跟直向頂列一樣），
        // 三個選項全都看得到、目前選擇有標示；右側固定列不再放比例。
        val src = source()
        val landscape = extractBlock(src, src.indexOf("if (isLandscape) {"))
        assertTrue(
            "橫向頂列必須有比例按鈕（橫排）",
            landscape.contains("RatioButtons(vertical = false")
        )
        assertTrue(
            "橫向頂列必須有閃光燈按鈕",
            landscape.contains("FlashButton")
        )
        assertTrue(
            "比例按鈕不得再放在直向排列的右側操作列裡",
            !landscape.contains("RatioButtons(vertical = true")
        )
        assertTrue(
            "橫向頂列必須在右側操作列之前（頂列在上面、操作列在右邊）",
            landscape.indexOf("RatioButtons") < landscape.indexOf("ZoomButtons")
        )
        // RatioButtons 本身走訪 AspectRatio.values()，三個選項都會畫出來；
        // 目前選擇用藍字標示（跟直向同一套標示方式）。
        assertTrue(
            "比例按鈕必須列出全部選項",
            src.contains("for (ratio in AspectRatio.values())")
        )
        assertTrue(
            "比例按鈕必須標示目前選擇",
            src.contains("if (aspectRatio == ratio)")
        )
    }

    @Test
    fun noAspectGuardCorrectiveRotation() {
        // v2.6：拿掉 v2.5 的橫直防呆補轉——只比框的橫直就轉點陣圖，
        // 一定會把內容轉歪（20:58:28 那張：框是橫的、內容橫躺）。
        // 方向要從源頭（顯示旋轉驅動的 targetRotation → EXIF）對，
        // 事後不靠補轉；轉正仍以 EXIF 為準。
        val f = File("src/main/java/com/workcamera/Watermark.kt")
        assertTrue("找不到 Watermark.kt（測試需在 app 模組目錄下執行）", f.exists())
        val src = f.readText()
        assertTrue(
            "不得再有橫直防呆補轉",
            !src.contains("correctiveRotation")
        )
        assertTrue(
            "不得再比照片橫直跟螢幕橫直",
            !src.contains("!= isDisplayLandscape")
        )
        assertTrue(
            "轉正仍以 EXIF 為準",
            src.contains("rotateIfNeeded(decoded, orientation)")
        )
    }

    @Test
    fun galleryLandscapeClearsNavigationRail() {
        // v2.4：橫向相簿標題被左邊導覽列蓋住、縮圖被切掉——MainActivity
        // 的 NavigationRail 是浮在內容上面的（約 80dp 寬），相簿沒有留
        // 左邊距。修法：橫向時相簿內容往右讓 88dp；看圖對話框加不透明
        // 黑底，網格才不會從半透明對話框透出來、看起來像縮圖重疊。
        val f = File("src/main/java/com/workcamera/ui/GalleryScreen.kt")
        assertTrue("找不到 GalleryScreen.kt", f.exists())
        val src = f.readText()
        assertTrue(
            "橫向相簿必須留左邊距避開導覽列",
            src.contains("88.dp")
        )
        assertTrue(
            "橫向網格必須維持 5 欄、直向 4 欄（v3.6）",
            src.contains("if (isLandscape) 5 else 4")
        )
        assertTrue(
            "看圖對話框必須有不透明背景（網格才不會透出來像重疊）",
            src.contains(".background(Color.Black)")
        )
    }

    @Test
    fun zoomReapplyDoesNotResetToOne() {
        // v2.3：綁定重套變焦時，變焦範圍還沒從 zoomState 讀到（初始
        // min／max 都是 1.0x）不能拿去夾倍率，否則 0.6x／2.0x 會被
        // 偷偷重設回 1.0x；套用時也要同步更新 zoomRatio 狀態，
        // observer 才不會以為已經套好而跳過重套。
        val src = source()
        assertTrue(
            "必須追蹤變焦範圍是否已知",
            src.contains("zoomRangeKnown")
        )
        assertTrue(
            "範圍未知時不能重套變焦",
            src.contains("if (zoomRangeKnown)")
        )
    }

    @Test
    fun savedPhotoUsesExifOrientation() {
        // v2.5：轉正改以 JPEG 的 EXIF 方向為準——CameraX 拍照時把
        // targetRotation 寫進 EXIF（由 LaunchedEffect 跟著感應器持續
        // 更新，比快門／存檔當下現抓的值新）。不要再用 rotationDegrees
        // 去轉正，那個值在實機上連續三版都不可靠，橫拍 9:16 存成直版
        // 就是這樣來的（20:39:28 那張）。
        val f = File("src/main/java/com/workcamera/Watermark.kt")
        assertTrue("找不到 Watermark.kt（測試需在 app 模組目錄下執行）", f.exists())
        val src = f.readText()
        assertTrue(
            "自動翻轉開著時必須用 EXIF 轉正",
            src.contains("rotateIfNeeded(decoded, orientation)")
        )
        assertTrue(
            "不得再用感應器角度直接轉正（實機上不可靠）",
            !src.contains("rotateByDegrees(decoded, rotationDegrees)")
        )
        assertTrue(
            "轉正必須吃 EXIF 方向標籤",
            src.contains("ExifInterface.TAG_ORIENTATION")
        )
    }

    @Test
    fun landscapeTopRowClearsRightControls() {
        // v2.5：橫向頂列右邊只留 124dp，沒算右邊導航列寬度，右側操作列
        // 往左伸進頂列、蓋住閃光燈的「關」字（圖一）。頂列左右留白必須
        // 把系統列 insets 算進去：左邊導覽列＋缺口、右邊操作列＋導航列。
        val src = source()
        val landscape = extractBlock(src, src.indexOf("if (isLandscape) {"))
        assertTrue(
            "橫向頂列右邊留白必須算進導航列寬度",
            landscape.contains("132.dp + rightInset")
        )
        assertTrue(
            "橫向頂列左邊留白必須算進缺口寬度",
            landscape.contains("92.dp + leftInset")
        )
        assertTrue(
            "必須讀系統列 insets",
            src.contains("WindowInsets.systemBars.asPaddingValues()")
        )
    }

    @Test
    fun previewWatermarkIsTopCenter() {
        // v2.6：阿源指定預覽水印放上面中間；存檔水印維持設定（右上）
        // 不動，兩邊不再跟同一個位置設定走——預覽水印固定置中在頂部，
        // 不再看存檔水印的位置設定。上面中間只須往下避開頂列
        // （橫向頂列約 64dp、直向兩列約 120dp），置中不會撞到左右
        // 兩邊的控制列。仍限制在照片實際顯示範圍內、不壓黑邊。
        // v2.7：預設位置仍是上面中間，但改成 offset 定位（為了支援拖動），
        // 不再用 Alignment.TopCenter；拖動後的位置以相對座標存進設定，
        // 下次開 App 還在同一個位置。
        val src = source()
        val overlay = extractBlock(src, src.indexOf("fun WatermarkPreviewOverlay"))
        assertTrue(
            "預覽水印預設位置必須是上面中間（x 置中、y 貼著頂列下面）",
            overlay.contains("defaultOffsetPx") &&
                overlay.contains("(displayWpx - wmSizePx.width) / 2")
        )
        assertTrue(
            "預覽水印不得再跟著存檔水印的位置設定走",
            !overlay.contains("settings.watermarkPosition")
        )
        assertTrue(
            "上面中間的水印必須往下避開頂列",
            overlay.contains("64.dp") || overlay.contains("120.dp")
        )
        assertTrue(
            "預覽水印仍須限制在照片顯示範圍內",
            overlay.contains("displayWidth") && overlay.contains("displayHeight")
        )
        assertTrue(
            "預覽水印必須可以拖動（手勢掛在水印本身）",
            overlay.contains("detectDragGestures")
        )
        assertTrue(
            "拖動後的位置必須以相對座標存進設定（下次開 App 還在）",
            overlay.contains("previewWatermarkOffsetX") &&
                overlay.contains("previewWatermarkOffsetY")
        )
        assertTrue(
            "沒拖過時必須用預設位置（上面中間）",
            overlay.contains("customPos") && overlay.contains("defaultOffsetPx")
        )
    }

    @Test
    fun previewWatermarkLandscapeTopIsJustUnderTopBar() {
        // v2.7：橫向預覽水印要貼著頂列下面。頂列高 = 狀態列＋8＋40＋8
        // （64dp），水印頂部 = 頂列底＋8dp 空隙；原本 topOffset 外面又加了
        // margin（約 16dp），看起來在畫面上方三分之一處。橫向預設位置
        // 改成只用 topOffset，不再額外加 margin；直向不動。
        val src = source()
        val overlay = extractBlock(src, src.indexOf("fun WatermarkPreviewOverlay"))
        assertTrue(
            "橫向預設位置必須只用 topOffset（不再額外加 margin）",
            overlay.contains("if (isLandscape) topOffset else margin + topOffset")
        )
        assertTrue(
            "橫向頂列高度必須是 64dp（狀態列＋8＋40＋8）",
            overlay.contains("if (isLandscape) 64.dp else 120.dp")
        )
    }

    @Test
    fun previewWatermarkDraggableAndPersisted() {
        // v2.7 新需求：預覽水印可以手指拖動、放開固定位置。
        // 拖曳只響應從水印上開始的觸摸（手勢掛在水印 Box 本身），
        // 不會干擾拍照鍵和其他按鈕；位置以相對座標存進設定，下次開 App
        // 還在同一個位置；只動預覽水印，存檔水印完全不動。
        val src = source()
        val overlay = extractBlock(src, src.indexOf("fun WatermarkPreviewOverlay"))
        assertTrue(
            "拖曳手勢必須掛在水印 Box 本身（只響應從水印上開始的觸摸）",
            overlay.contains("detectDragGestures")
        )
        assertTrue(
            "放開時必須把位置換算成相對座標存進設定",
            overlay.contains("settings.previewWatermarkOffsetX") &&
                overlay.contains("settings.previewWatermarkOffsetY")
        )
        assertTrue(
            "拖動位置必須夾在照片顯示範圍內（不壓黑邊）",
            overlay.contains("clampOffset")
        )
        assertTrue(
            "拖動中水印必須即時跟著手指（offset 定位）",
            overlay.contains(".offset { displayedOffsetPx }")
        )
        // 存檔水印完全不動：Watermark.kt 不得讀預覽水印的拖動位置。
        val wf = File("src/main/java/com/workcamera/Watermark.kt")
        assertTrue("找不到 Watermark.kt（測試需在 app 模組目錄下執行）", wf.exists())
        assertTrue(
            "存檔水印不得讀預覽水印的拖動位置",
            !wf.readText().contains("previewWatermarkOffset")
        )
    }

    @Test
    fun previewWatermarkPositionSeparatePerOrientation() {
        // v2.8：預覽水印的拖動位置直版、橫版分開存。直版拖到右上角很安全，
        // 橫版右上角正好是閃光燈按鈕——共用一組座標轉向後水印互竄、被蓋住一半。
        // 轉向時讀目前方向存過的位置；該方向沒拖過就用預設（上面中間）。
        val src = source()
        val overlay = extractBlock(src, src.indexOf("fun WatermarkPreviewOverlay"))
        assertTrue(
            "讀取拖動位置必須看目前方向（直版讀直版、橫版讀橫版）",
            overlay.contains("if (isLandscape) settings.previewWatermarkOffsetXLandscape") &&
                overlay.contains("if (isLandscape) settings.previewWatermarkOffsetYLandscape")
        )
        assertTrue(
            "存拖動位置必須寫進目前方向的那一組",
            overlay.contains("settings.previewWatermarkOffsetXLandscape = fx") &&
                overlay.contains("settings.previewWatermarkOffsetXPortrait = fx")
        )
        assertTrue(
            "轉向時必須重讀目前方向存過的位置（remember 要 key isLandscape）",
            overlay.contains("remember(isLandscape)")
        )
        assertTrue(
            "該方向沒拖過仍用預設位置（上面中間）",
            overlay.contains("customPos") && overlay.contains("defaultOffsetPx")
        )
        // AppSettings 必須真的有兩組鍵、直版退回舊值遷移、橫版不退回。
        val settingsFile = File("src/main/java/com/workcamera/AppSettings.kt")
        assertTrue("找不到 AppSettings.kt（測試需在 app 模組目錄下執行）", settingsFile.exists())
        val settingsSrc = settingsFile.readText()
        assertTrue(
            "AppSettings 必須有直版、橫版兩組預覽水印座標鍵",
            settingsSrc.contains("KEY_PREVIEW_WATERMARK_X_PORTRAIT") &&
                settingsSrc.contains("KEY_PREVIEW_WATERMARK_X_LANDSCAPE") &&
                settingsSrc.contains("KEY_PREVIEW_WATERMARK_Y_PORTRAIT") &&
                settingsSrc.contains("KEY_PREVIEW_WATERMARK_Y_LANDSCAPE")
        )
        assertTrue(
            "直版沒拖過時必須退回 v2.7 的舊值（使用者是在直版拖的）",
            settingsSrc.contains("previewWatermarkOffsetXPortrait") &&
                settingsSrc.contains("prefs.getFloat(KEY_PREVIEW_WATERMARK_X, -1f)")
        )
        assertTrue(
            "橫版不得退回 v2.7 的舊值（舊值是直版拖的，橫版用它一樣撞按鈕）：" +
                "舊鍵 KEY_PREVIEW_WATERMARK_X 只准出現在舊屬性與直版退回處，共 2 次",
            settingsSrc.split("KEY_PREVIEW_WATERMARK_X, -1f").size - 1 == 2
        )
        // 存檔水印完全不動：Watermark.kt 不得讀預覽水印的拖動位置。
        val wf = File("src/main/java/com/workcamera/Watermark.kt")
        assertTrue("找不到 Watermark.kt（測試需在 app 模組目錄下執行）", wf.exists())
        assertTrue(
            "存檔水印不得讀預覽水印的拖動位置",
            !wf.readText().contains("previewWatermarkOffset")
        )
    }
}

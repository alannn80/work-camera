package com.workcamera.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.location.Location
import android.location.LocationListener
import android.location.Geocoder
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Size
import android.view.Surface
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import coil.compose.AsyncImage
import com.workcamera.AppSettings
import com.workcamera.AspectRatio
import com.workcamera.FlashMode
import com.workcamera.I18n
import com.workcamera.VideoWatermark
import com.workcamera.PhotoRotation
import com.workcamera.PhotoStore
import com.workcamera.ShutterSound
import com.workcamera.Watermark
import com.workcamera.Zoom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

@Composable
fun CameraScreen(
    settings: AppSettings,
    onOpenGallery: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    // 相機相關操作用 lifecycleScope：跟著 Activity 生命週期走，
    // 畫面重組或切換分頁也不會丟「The coroutine scope left the composition」。
    // 之前用 rememberCoroutineScope，畫面一離開 composition 再操作就丟這個例外。
    val cameraScope = lifecycleOwner.lifecycleScope
    // 橫向時版面改走側邊操作列；直向維持原本上下版面。
    val isLandscape =
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // 系統列 insets（v2.5）：橫向右邊是導航列（POCO 三鍵導航在右側），
    // 浮動控制列的左右留白必須把 insets 算進去——v2.4 頂列右邊只留
    // 124dp，沒算導航列寬度，右側操作列往左伸進頂列範圍、蓋住閃光燈
    // 的「關」字；預覽水印右邊的避讓也一樣少算，撞上變焦 pill。
    // 左右留白用 calculateLeft/RightPadding（LTR 版面），上下另外算。
    val systemBarsInsets = WindowInsets.systemBars.asPaddingValues()
    val leftInset = systemBarsInsets.calculateLeftPadding(LayoutDirection.Ltr)
    val rightInset = systemBarsInsets.calculateRightPadding(LayoutDirection.Ltr)
    // 半透明白色浮層（v1.8）：預覽全螢幕鋪滿，控制元件改成半透明白底＋
    // 深色圖示文字，浮在預覽上面，不再用實心黑底、不留黑邊。
    val overlayWhite = Color.White.copy(alpha = 0.65f)
    val overlayDarkText = Color(0xFF212121)
    val overlayAccent = Color(0xFF0D47A1)

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        if (!granted) {
            Toast.makeText(context, I18n.tr("需要相機權限才能拍照"), Toast.LENGTH_SHORT).show()
        }
    }

    var aspectRatio by remember { mutableStateOf(settings.aspectRatio) }
    var flashMode by remember { mutableStateOf(settings.flashMode) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var isCapturing by remember { mutableStateOf(false) }
    var lastPhoto by remember { mutableStateOf<File?>(null) }

    // ---- v4.5 錄影：拍照／錄影模式切換 ----
    var videoMode by remember { mutableStateOf(false) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var recordSeconds by remember { mutableStateOf(0) }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPermission = granted
        if (!granted) {
            Toast.makeText(
                context,
                I18n.tr("需要麥克風權限才能錄聲音，已改為無聲錄影"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // ---- v4.5 定位：設定裡可開關（預設關）----
    // 開啟後持續更新座標，預覽水印多一行座標，拍照時壓進水印並寫 EXIF。
    var locationOn by remember { mutableStateOf(settings.locationEnabled) }
    var currentLocation by remember { mutableStateOf<Location?>(null) }
    // v4.5：定位位置（地址），顯示在水印下面那一行；查不到地址就用座標。
    var currentAddress by remember { mutableStateOf<String?>(null) }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(
                context, I18n.tr("需要定位權限才能加座標"), Toast.LENGTH_SHORT
            ).show()
        }
    }
    // 設定關掉對話框後回到相機，同步定位開關狀態（每秒檢查一次）。
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            if (locationOn != settings.locationEnabled) {
                locationOn = settings.locationEnabled
            }
        }
    }
    DisposableEffect(locationOn) {
        if (!locationOn) {
            currentLocation = null
            return@DisposableEffect onDispose { }
        }
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            return@DisposableEffect onDispose { }
        }
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                currentLocation = location
            }
            @Deprecated("deprecated in API 29")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        try {
            // 先用最後已知位置墊著，再持續更新。
            val last = listOf(
                LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER
            ).mapNotNull { provider ->
                try { manager?.getLastKnownLocation(provider) } catch (_: Exception) { null }
            }.maxByOrNull { it.time }
            if (last != null) currentLocation = last
            for (provider in listOf(
                LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER
            )) {
                try {
                    manager?.requestLocationUpdates(provider, 2000L, 1f, listener)
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        }
        onDispose {
            try { manager?.removeUpdates(listener) } catch (_: Exception) { }
        }
    }
    // 座標換地址（背景執行緒查 Geocoder，位置變動才查）。
    var lastGeocodedLocation by remember { mutableStateOf<Location?>(null) }
    LaunchedEffect(currentLocation) {
        val loc = currentLocation ?: return@LaunchedEffect
        // 移動不到 50 公尺不重查地址，省電也避免 Geocoder 被打爆。
        val last = lastGeocodedLocation
        if (last != null && last.distanceTo(loc) < 50f && currentAddress != null) {
            return@LaunchedEffect
        }
        lastGeocodedLocation = loc
        cameraScope.launch(Dispatchers.IO) {
            try {
                @Suppress("DEPRECATION")
                val addresses = Geocoder(context, I18n.language.locale)
                    .getFromLocation(loc.latitude, loc.longitude, 1)
                val address = addresses?.firstOrNull()?.getAddressLine(0)
                if (!address.isNullOrBlank()) {
                    launch(Dispatchers.Main) { currentAddress = address }
                }
            } catch (_: Exception) {
                // 查不到地址就用座標顯示，不影響拍照。
            }
        }
    }
    fun locationLine(): String? {
        if (!locationOn) return null
        val loc = currentLocation ?: return I18n.tr("定位中…")
        // 水印下面那一行是定位位置（地址）；地址還沒查到先顯示座標。
        return currentAddress
            ?: String.format(Locale.US, "%.6f, %.6f", loc.latitude, loc.longitude)
    }

    // ---- v2.1 變焦：0.6x／1.0x／2.0x 三檔 ----
    // boundCamera 是綁定後回傳的 Camera，變焦範圍（min／max）從它的
    // zoomState 讀。POCO F6 Pro 的 0.6x 是超廣角鏡頭，若邏輯相機不支援
    // 0.6x，setZoomRatio 會夾到最小可用倍率，不會閃退。
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    // zoomLevel 是使用者選的檔位（按鈕標示用），zoomRatio 是實際套用的
    // 倍率（夾取後），兩個可能不一樣（例如 0.6x 被夾到 1.0x）。
    var zoomLevel by remember { mutableStateOf(1f) }
    var zoomRatio by remember { mutableStateOf(1f) }
    var minZoom by remember { mutableStateOf(1f) }
    var maxZoom by remember { mutableStateOf(1f) }
    // v2.3：變焦範圍是否已經從 cameraInfo.zoomState 讀到。
    // 範圍還沒回來時不能重套變焦（初始 min／max 都是 1.0x，
    // 拿去夾會把 0.6x／2.0x 偷偷重設回 1.0x）。
    var zoomRangeKnown by remember { mutableStateOf(false) }
    // v3.4 快門聲：SoundPool 只建一次、常駐；系統音效＋合成音效
    // （WAV）兩個都預載進去，播的時候只播已載好的，play() 回傳 0
    // 就換下一個試，最後還有 AudioTrack 退路——開關開著一定有聲音。
    // ShutterSound 要 Context（合成音效 WAV 寫進快取），給 applicationContext。
    val shutterSound = remember { ShutterSound(context.applicationContext) }
    DisposableEffect(Unit) {
        onDispose { shutterSound.release() }
    }

    // ---- 手機真正的拿法：用顯示旋轉（系統值），不靠感應器 ----
    // v2.6：方向從源頭對——targetRotation 改以顯示旋轉為準。螢幕轉了，
    // 顯示旋轉一定是對的；感應器 listener 在實機上連續多版都不可靠
    // （快門當下還是舊值，橫拍存成直版；v2.5 事後比橫直補轉 90 度，
    // 又把內容轉歪成 20:58:28 那張）。DisplayManager.DisplayListener
    // 在顯示旋轉一變就通知，比感應器更直接、也一定跟螢幕同步。
    // 裝置方向度數由顯示旋轉換算回來（0／90／180／270），給有效裁切
    // 比例、預覽比例、預覽水印轉向用；targetRotation 直接用顯示旋轉本身。
    val displayRotationState = remember { mutableStateOf(currentDisplayRotation(context)) }
    var displayRotation by displayRotationState
    DisposableEffect(Unit) {
        val manager = context.getSystemService(DisplayManager::class.java)
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {}
            override fun onDisplayRemoved(displayId: Int) {}
            override fun onDisplayChanged(displayId: Int) {
                val rotation = currentDisplayRotation(context)
                if (rotation != displayRotationState.value) {
                    displayRotationState.value = rotation
                }
            }
        }
        manager?.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        onDispose { manager?.unregisterDisplayListener(listener) }
    }
    val deviceDegrees = PhotoRotation.deviceDegreesFromDisplayRotation(displayRotation)
    // 後鏡頭感應器方向（一般手機是 90 度），用來算照片要轉幾度才正。
    val sensorOrientation = remember { getBackCameraSensorOrientation(context) }

    // 顯示旋轉一變就同步更新 ImageCapture 的 targetRotation（EXIF 正確），
    // 不用重新綁定相機（v2.8：綁定 effect 不再以顯示旋轉為 key，轉向只改
    // 這個欄位，預覽不中斷；預覽的轉向由 PreviewView 自己處理，
    // 見 updateDisplayRotationIfNeeded）。對照用 PhotoRotation：
    // 90 度（頂向右）是 ROTATION_270，寫反會讓橫向的 EXIF 方向差 180 度
    // （v1.6 的 bug，v1.7 已修正，見 PhotoRotationTest）。
    LaunchedEffect(displayRotation) {
        try {
            imageCapture?.targetRotation = displayRotation
            videoCapture?.targetRotation = displayRotation
        } catch (_: Exception) {
            // 還沒綁定或不支援，忽略
        }
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    // v2.2：預覽要用的有效比例（跟存檔裁切同一個），方向改變就跟著變；
    // 預覽水印的顯示範圍用它算（照片實際顯示的那塊區域）。v2.8 起它不再
    // 是綁定 effect 的 key——轉向時它會變，但 CameraX 的目標比例不變，
    // 不用重新綁定；只有選的比例改變才重綁（見下面綁定 effect 的註解）。
    val effectiveRatio = PhotoRotation.effectiveCropRatio(aspectRatio, deviceDegrees)

    // 比例或閃光燈改變時重新綁定相機。轉向不重綁（v2.8）：
    // 顯示旋轉只改 targetRotation，不改 CameraX 的目標比例——
    // cameraXAspectRatio 只看長邊／短邊的比（9:16↔16:9 都是 RATIO_16_9、
    // 3:4↔4:3 都是 RATIO_4_3，見 PhotoRotationTest），轉向時預覽比例
    // 不變；ImageCapture 的 targetRotation 由上面的 LaunchedEffect 直接
    // 改（不用重綁），預覽的轉向由 PreviewView 自己處理。
    // 之前顯示旋轉一變就整個 unbind 再 bind（還逐檔試解析度），預覽每次
    // 轉向都頓一下、黑一下；現在轉向只改一個欄位，預覽不中斷，短時間
    // 來回轉向也不會重複重綁。只有比例真的變了（選的比例改變）才重新綁定。
    // v1.3 注意：CameraX 禁止在同一個 use case 上同時設定
    // setTargetResolution 和 setTargetAspectRatio，兩個都設會在綁定時
    // 丟「Cannot use both setTargetResolution and setTargetAspectRatio」
    // 例外、相機起不來（v1.2 就是這樣壞的）。
    // 所以 Preview 只設 setTargetAspectRatio（跟存檔裁切同比例，
    // 預覽看到的跟拍出來的才一致，v2.2），ImageCapture 只設
    // setTargetResolution，兩個 use case 各用一種，絕對不混用。
    // 拍出來的照片一律再按選的比例置中裁切，保證輸出比例正確。
    LaunchedEffect(aspectRatio, flashMode, previewView, hasPermission, videoMode) {
        val view = previewView ?: return@LaunchedEffect
        if (!hasPermission) return@LaunchedEffect
        try {
            val provider = context.getCameraProvider()
            val preview = Preview.Builder()
                .setTargetAspectRatio(
                    PhotoRotation.cameraXAspectRatio(aspectRatio, deviceDegrees)
                )
                // v2.6：預覽的 targetRotation 也以顯示旋轉為準，
                // 跟 ImageCapture 用同一個方向來源，預覽跟照片才一致。
                .setTargetRotation(displayRotation)
                .build()
                .also { it.setSurfaceProvider(view.surfaceProvider) }
            // 畫質：上限 4096×2304（使用者指定）。v1.1 直接用後鏡頭最大
            // 8160×6144，CameraX 綁定預覽＋拍照時撐不住而啟動失敗。
            // 候選解析度由大到小排（裝置支援、寬不超過 4096 的 JPEG 尺寸，
            // 優先 4096×2304），依序嘗試綁定、成功就停；全部失敗才退回
            // 不指定解析度（v2.3：之前只試最大一個、失敗就直接退回
            // CameraX 預設小尺寸，橫拍照片只剩 1296×729；現在逐檔降級，
            // 盡量保住高解析度）。
            val candidateSizes = getCandidateJpegSizes(context)
            fun buildCapture(resolution: Size?): ImageCapture {
                val b = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setFlashMode(
                        if (flashMode == FlashMode.ON) ImageCapture.FLASH_MODE_ON
                        else ImageCapture.FLASH_MODE_OFF
                    )
                    // v2.6：targetRotation 以顯示旋轉為準（拍照前就正確，
                    // CameraX 寫進 EXIF 的方向才對，解碼轉正後內容是正的）。
                    .setTargetRotation(displayRotation)
                if (resolution != null) b.setTargetResolution(resolution)
                return b.build()
            }
            // 逐檔嘗試：每個候選解析度綁一次，成功就停；全部失敗就丟出
            // 最後一個錯誤（外層 catch 會顯示「相機啟動失敗」）。
            // 注意：Preview 只設 aspect ratio、ImageCapture 只設 resolution，
            // 兩個 use case 各用一種，絕對不混用（v1.2 的教訓）。
            var cameraOrNull: Camera? = null
            var lastBindError: Exception? = null
            if (videoMode) {
                // v4.5 錄影模式：綁 Preview＋VideoCapture（Recorder），
                // 畫質 FHD 優先、裝置不支援自動降 HD／SD。
                val recorder = Recorder.Builder()
                    .setQualitySelector(
                        QualitySelector.fromOrderedList(
                            listOf(Quality.FHD, Quality.HD, Quality.SD),
                            FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                        )
                    )
                    .build()
                val vc = VideoCapture.withOutput(recorder)
                vc.targetRotation = displayRotation
                videoCapture = vc
                // v4.5.2：錄影水印改錄完後製燒入（見 VideoWatermark），
                // 這裡只綁 Preview＋VideoCapture。
                provider.unbindAll()
                cameraOrNull = provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    vc
                )
            } else {
                for (candidateSize in candidateSizes + null) {
                    val capture = buildCapture(candidateSize)
                    imageCapture = capture
                    provider.unbindAll()
                    try {
                        cameraOrNull = provider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            capture
                        )
                        lastBindError = null
                        break
                    } catch (e: Exception) {
                        lastBindError = e
                    }
                }
            }
            val camera: Camera = cameraOrNull
                ?: throw (lastBindError ?: IllegalStateException("相機綁定失敗"))
            // v2.1 變焦：記下綁定的相機，讀變焦範圍，重新套用目前倍率。
            // 比例／閃光燈變更會重新綁定，變焦要跟著重套，不然會跳回 1.0x。
            boundCamera = camera
            val zoomStateNow = camera.cameraInfo.zoomState.value
            if (zoomStateNow != null) {
                minZoom = zoomStateNow.minZoomRatio
                maxZoom = zoomStateNow.maxZoomRatio
                zoomRangeKnown = true
            }
            // v2.3：範圍已知才重套（第一次綁定且 zoomState 還沒回來時跳過，
            // 等下面的 zoomState observer 回來再套；不要拿初始的
            // 1.0x／1.0x 範圍去夾，否則 0.6x／2.0x 會被偷偷重設回 1.0x）。
            // 套用時同步更新 zoomRatio 狀態，不然 observer 會以為已經套好而跳過。
            if (zoomRangeKnown) {
                val target = Zoom.clampZoom(zoomLevel, minZoom, maxZoom)
                if (target != zoomRatio) {
                    zoomRatio = target
                    try {
                        camera.cameraControl.setZoomRatio(target)
                    } catch (e: Exception) {
                        // 不支援變焦的裝置會失敗，忽略（就維持 1.0x）
                    }
                }
            }
            // 常亮模式：手電筒一直開著；其他模式確保關掉
            try {
                camera.cameraControl.enableTorch(flashMode == FlashMode.TORCH)
            } catch (e: Exception) {
                // 沒有閃光燈的裝置會失敗，忽略
            }
        } catch (e: CancellationException) {
            // LaunchedEffect 因比例／閃光燈變更被取消重跑，屬正常，不顯示錯誤
            throw e
        } catch (e: Exception) {
            if (e.message?.contains("left the composition") == true) {
                // 作用域問題不是相機真的壞掉，不當成啟動失敗顯示
            } else {
                Toast.makeText(context, I18n.tr("相機啟動失敗：%s", e.message), Toast.LENGTH_LONG).show()
            }
        }
    }

    // v2.1：綁定後監看 zoomState，範圍一讀到就更新 min／max；若目前套用的
    // 倍率跟選的檔位對不上（例如 0.6x 剛綁定時還不知道範圍、被夾到 1.0x），
    // 就按正確範圍重套一次。
    LaunchedEffect(boundCamera) {
        val cam = boundCamera ?: return@LaunchedEffect
        cam.cameraInfo.zoomState.observe(lifecycleOwner) { state ->
            minZoom = state.minZoomRatio
            maxZoom = state.maxZoomRatio
            // v2.3：範圍到手，標記已知（綁定重套時才敢用 min／max 夾倍率），
            // 並把 zoomRatio 同步成實際套用的值，綁定重套才不會以為已套好。
            zoomRangeKnown = true
            val target = Zoom.clampZoom(zoomLevel, minZoom, maxZoom)
            if (target != zoomRatio) {
                zoomRatio = target
                try {
                    cam.cameraControl.setZoomRatio(target)
                } catch (_: Exception) {
                }
            }
        }
    }

    if (!hasPermission) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(I18n.tr("需要相機權限才能使用工作相機"))
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text(I18n.tr("開啟相機權限"))
                }
            }
        }
        return
    }

    // v3.2：按拍照時螢幕白閃一下（原生相機的視覺回饋）：全螢幕白色
    // 遮罩瞬間出現、約 140 毫秒淡出。Animatable 控制透明度；
    // 直向橫向共用一層，疊在版面最上層（蓋住整個畫面、含控制列，
    // 原生相機閃的時候也是整片白）。遮罩沒有 clickable，不會吃掉觸摸、
    // 不擋操作；閃光燈開／關／常亮的設定不動（這是視覺回饋，不是 LED 閃光）。
    val flashAlpha = remember { Animatable(0f) }
    var flashJob by remember { mutableStateOf<Job?>(null) }
    // v3.3：白閃動畫必須用 Compose 的 scope（rememberCoroutineScope）啟動，
    // 它自帶 MonotonicFrameClock；v3.2 用 lifecycleScope 啟動，裡面沒有
    // MonotonicFrameClock，Animatable.animateTo() 直接拋
    // IllegalStateException 按一下就閃退——這就是 v3.2 閃退的原因。
    val flashScope = rememberCoroutineScope()
    fun triggerFlash() {
        try {
            // 連按時先取消上一次的閃（不然兩個動畫會搶同一個 Animatable）。
            flashJob?.cancel()
            flashJob = flashScope.launch {
                try {
                    flashAlpha.snapTo(0.85f)
                    flashAlpha.animateTo(0f, tween(140))
                } catch (e: CancellationException) {
                    // 被下一次白閃取消是正常的，讓它取消。
                    throw e
                } catch (_: Exception) {
                    // 動畫出錯：把遮罩關掉（不要一直白著），絕對不能閃退。
                    try {
                        flashAlpha.snapTo(0f)
                    } catch (_: Exception) {
                        // 關不掉就算了，畫面最多白一下，不影響拍照。
                    }
                }
            }
        } catch (_: Exception) {
            // 白閃啟動失敗也不影響拍照。
        }
    }

    // 拍照：直向橫向共用同一個。方向從源頭就對——targetRotation 由顯示旋轉
    // 決定，顯示旋轉一變就直接改 ImageCapture.targetRotation（不用重綁，
    // v2.8），CameraX 寫進 EXIF 的方向在拍照前就是正確的；processPhoto
    // 直接按 EXIF 轉正，不再事後用感應器／顯示旋轉／Configuration 交叉猜
    // 方向、也不補轉（v2.5 的防呆就是這樣把內容轉歪的）。
    val takePhoto: () -> Unit = takePhoto@ {
        val capture = imageCapture ?: return@takePhoto
        if (isCapturing) return@takePhoto
        isCapturing = true
        // v3.2：按下拍照鍵立刻白閃一下（原生相機的回饋），不等存檔完成。
        triggerFlash()
        // v3.5：快門聲跟白閃一起出——按下的瞬間就播，不要等 onImageSaved
        // 才播（拍照＋存檔要花時間，聲音永遠慢白閃一步）。開關關掉就沒
        // 聲音，白閃照常；音量一半、三層播放備援不動。
        if (settings.shutterSoundEnabled) {
            try {
                shutterSound.play()
            } catch (_: Exception) {
                // 播放失敗不影響拍照，忽略
            }
        }
        val photoFile = PhotoStore.newPhotoFile(context)
        val takenAt = System.currentTimeMillis()
        // v3.3：takePicture 同步拋錯時也要放開 isCapturing，不然拍照鍵
        // 會一直被擋住（看起來像當機）；processPhoto 出錯同理，不能讓
        // 未攔截的例外從 lifecycleScope 協程炸出來閃退。
        try {
            capture.takePicture(
                ImageCapture.OutputFileOptions.Builder(photoFile).build(),
                ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                        // v3.5：快門聲已經在按下的瞬間跟白閃一起播了，
                        // 這裡不再播（之前等存檔完才播，聲音永遠慢白閃一步）。
                        cameraScope.launch(Dispatchers.IO) {
                            // v2.9：拍完不再跳任何提示（阿源要求拿掉
                            // 拍完跳出的那個「已儲存」Toast）。
                            // 快門聲「卡扎」保留，那是拍照的回饋。
                            try {
                                Watermark.processPhoto(
                                    file = photoFile,
                                    takenAtMillis = takenAt,
                                    aspectRatio = aspectRatio,
                                    watermarkEnabled = settings.watermarkEnabled,
                                    label = settings.watermarkLabel,
                                    position = settings.watermarkPosition,
                                    autoRotate = settings.watermarkAutoRotate,
                                    // 裁切比例（v2.3）：自動翻轉開著時 processPhoto
                                    // 改依轉正後照片本身的橫直裁切（橫著拍選 9:16
                                    // 就裁 16:9），deviceDegrees 只是關掉自動翻轉
                                    // 時的退路（照片不轉正、方向只能靠它猜）；
                                    // v2.6 起 deviceDegrees 由顯示旋轉換算回來。
                                    deviceDegrees = deviceDegrees,
                                    // 水印大小檔位（v2.0）：存檔水印跟著設定走，
                                    // 橫向照片再小三分之一（見 Watermark.watermarkTextSize）。
                                    watermarkSize = settings.watermarkSize,
                                    // v4.5 定位：開啟且有座標才壓座標行＋寫 EXIF。
                                    watermarkColor = settings.watermarkColor,
                                    locationLine = if (locationOn && currentLocation != null)
                                        locationLine() else null,
                                    gpsLat = if (locationOn) currentLocation?.latitude else null,
                                    gpsLon = if (locationOn) currentLocation?.longitude else null
                                )
                            } catch (_: Exception) {
                                // 水印／裁切處理失敗：照片本身已存好，不影響，
                                // 只放開拍照鍵讓他能繼續拍。
                            }
                            launch(Dispatchers.Main) {
                                lastPhoto = photoFile
                                isCapturing = false
                            }
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        isCapturing = false
                        Toast.makeText(context, I18n.tr("拍照失敗：%s", exception.message), Toast.LENGTH_LONG).show()
                    }
                }
            )
        } catch (e: Exception) {
            isCapturing = false
            Toast.makeText(context, I18n.tr("拍照失敗：%s", e.message), Toast.LENGTH_LONG).show()
        }
    }

    // v4.5 錄影計時：錄影中每秒更新顯示秒數。
    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordSeconds = 0
            while (true) {
                delay(1000)
                recordSeconds++
            }
        }
    }

    // v4.5：開始／停止錄影。影片存 App 內部相簿（跟照片同一個目錄），
    // 有麥克風權限就收音、沒有就無聲錄影。錄影中切模式先停錄影。
    fun toggleRecording() {
        if (isRecording) {
            try { activeRecording?.stop() } catch (_: Exception) { }
            return
        }
        val vc = videoCapture ?: return
        val videoFile = PhotoStore.newVideoFile(context)
        val recordedAt = System.currentTimeMillis()
        try {
            var pending = vc.output.prepareRecording(
                context,
                FileOutputOptions.Builder(videoFile).build()
            )
            if (hasAudioPermission) {
                pending = pending.withAudioEnabled()
            }
            activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
                when (event) {
                    is VideoRecordEvent.Start -> {
                        isRecording = true
                    }
                    is VideoRecordEvent.Finalize -> {
                        isRecording = false
                        activeRecording = null
                        if (event.hasError()) {
                            Toast.makeText(
                                context,
                                I18n.tr("錄影失敗：%s", event.error),
                                Toast.LENGTH_LONG
                            ).show()
                            try { videoFile.delete() } catch (_: Exception) { }
                        } else if (settings.watermarkEnabled) {
                            // v4.5.2：錄完把水印燒進影片（後製轉檔），
                            // 成功才換掉原檔，失敗保留原影片。
                            Toast.makeText(
                                context, I18n.tr("水印處理中…"), Toast.LENGTH_SHORT
                            ).show()
                            val tempFile = File(
                                videoFile.parentFile,
                                videoFile.nameWithoutExtension + "_wm.mp4"
                            )
                            VideoWatermark.burnWatermark(
                                context = context,
                                input = videoFile,
                                output = tempFile,
                                recordedAtMillis = recordedAt,
                                label = settings.watermarkLabel,
                                locationLine = if (locationOn && currentLocation != null)
                                    locationLine() else null,
                                position = settings.watermarkPosition,
                                size = settings.watermarkSize,
                                color = settings.watermarkColor
                            ) { success ->
                                if (success) {
                                    try {
                                        videoFile.delete()
                                        tempFile.renameTo(videoFile)
                                    } catch (_: Exception) {
                                    }
                                } else {
                                    try { tempFile.delete() } catch (_: Exception) { }
                                }
                                lastPhoto = videoFile
                            }
                        } else {
                            lastPhoto = videoFile
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Toast.makeText(
                context, I18n.tr("錄影失敗：%s", e.message), Toast.LENGTH_LONG
            ).show()
        }
    }

    fun switchMode(toVideo: Boolean) {
        if (videoMode == toVideo) return
        if (isRecording) {
            try { activeRecording?.stop() } catch (_: Exception) { }
        }
        videoMode = toVideo
        if (toVideo && !hasAudioPermission) {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // v2.1 變焦：按檔位設定倍率，超出裝置支援範圍就夾到最小／最大。
    // CameraX 的 setZoomRatio 同時作用在預覽和拍照，預覽看到的跟拍
    // 出來的一致（不會再出現預覽一個樣子、拍出來更近的情況）。
    fun applyZoom(requested: Float) {
        val cam = boundCamera ?: return
        val clamped = Zoom.clampZoom(requested, minZoom, maxZoom)
        zoomRatio = clamped
        try {
            cam.cameraControl.setZoomRatio(clamped)
        } catch (_: Exception) {
            // 不支援變焦的裝置會失敗，忽略（就維持目前倍率）
        }
    }

    // 共用的小元件：直向橫向版面都會用到。
    // compact = true 時是橫向用的縮小版：橫向高度只有約 360dp，
    // 原本的尺寸（比例列約 144dp＋閃光燈 48dp＋拍照鍵 76dp＋縮圖 64dp
    // ＋相簿鍵 64dp）加起來超過 390dp，拍照鍵就被擠到螢幕外看不到
    // （v1.6 橫向截圖就是這樣）。縮小版總高約 350dp，放得下。
    @Composable
    fun RatioButtons(vertical: Boolean, compact: Boolean = false) {
        val buttons = @Composable {
            for (ratio in AspectRatio.values()) {
                TextButton(
                    onClick = {
                        aspectRatio = ratio
                        settings.aspectRatio = ratio
                    },
                    modifier = if (compact) Modifier.height(40.dp) else Modifier,
                    contentPadding = PaddingValues(
                        horizontal = if (compact) 4.dp else 8.dp, vertical = 0.dp
                    )
                ) {
                    Text(
                        text = ratio.label,
                        color = if (aspectRatio == ratio) overlayAccent else Color.DarkGray
                    )
                }
            }
        }
        if (vertical) {
            Column(
                modifier = Modifier
                    .background(overlayWhite, RoundedCornerShape(20.dp))
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) { buttons() }
        } else {
            Row(
                modifier = Modifier
                    .background(overlayWhite, RoundedCornerShape(20.dp))
                    .padding(horizontal = 4.dp)
            ) { buttons() }
        }
    }

    @Composable
    fun FlashButton(compact: Boolean = false) {
        TextButton(
            onClick = {
                flashMode = flashMode.next()
                settings.flashMode = flashMode
            },
            modifier = Modifier
                .background(overlayWhite, RoundedCornerShape(20.dp))
                .then(if (compact) Modifier.height(40.dp) else Modifier),
            contentPadding = PaddingValues(
                horizontal = if (compact) 8.dp else 12.dp, vertical = 0.dp
            )
        ) {
            Text(
                text = I18n.tr("閃光燈：%s", I18n.tr(flashMode.label)),
                color = if (flashMode == FlashMode.OFF) Color.DarkGray else overlayAccent
            )
        }
    }

    @Composable
    fun ZoomButtons(vertical: Boolean, compact: Boolean = false) {
        // v2.1 變焦三檔：0.6x 超廣角／1.0x／2.0x。目前選的檔位用藍字標示，
        // 跟比例按鈕一樣的標示方式。跟 RatioButtons 同一個結構：
        // 直向橫排、橫向直排，compact 是橫向用的縮小版。
        val buttons = @Composable {
            for (level in Zoom.LEVELS) {
                TextButton(
                    onClick = {
                        zoomLevel = level
                        applyZoom(level)
                    },
                    modifier = if (compact) Modifier.height(40.dp) else Modifier,
                    contentPadding = PaddingValues(
                        horizontal = if (compact) 4.dp else 8.dp, vertical = 0.dp
                    )
                ) {
                    Text(
                        text = Zoom.label(level),
                        color = if (zoomLevel == level) overlayAccent else Color.DarkGray
                    )
                }
            }
        }
        if (vertical) {
            Column(
                modifier = Modifier
                    .background(overlayWhite, RoundedCornerShape(20.dp))
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) { buttons() }
        } else {
            Row(
                modifier = Modifier
                    .background(overlayWhite, RoundedCornerShape(20.dp))
                    .padding(horizontal = 4.dp)
            ) { buttons() }
        }
    }

    @Composable
    fun ModeToggle(compact: Boolean = false) {
        // v4.5：拍照／錄影模式切換，錄影中顯示紅點＋計時。
        Row(
            modifier = Modifier
                .background(overlayWhite, RoundedCornerShape(20.dp))
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = { switchMode(false) },
                modifier = if (compact) Modifier.height(40.dp).width(52.dp) else Modifier,
                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)
            ) {
                Text(
                    text = I18n.tr("拍照"),
                    color = if (!videoMode) overlayAccent else Color.DarkGray
                )
            }
            TextButton(
                onClick = { switchMode(true) },
                modifier = if (compact) Modifier.height(40.dp).width(52.dp) else Modifier,
                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)
            ) {
                Text(
                    text = I18n.tr("錄影"),
                    color = if (videoMode) Color.Red else Color.DarkGray
                )
            }
            if (isRecording) {
                Text(
                    text = String.format(
                        Locale.US, "● %02d:%02d",
                        recordSeconds / 60, recordSeconds % 60
                    ),
                    color = Color.Red,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
        }
    }

    @Composable
    fun ThumbnailButton(compact: Boolean = false) {
        // 左：上一張照片圓形縮圖（還沒拍過就顯示相簿圖示），點了進相簿
        val thumbSize = if (compact) 48.dp else 64.dp
        val iconSize = if (compact) 24.dp else 32.dp
        Box(
            modifier = Modifier
                .size(thumbSize)
                .clip(CircleShape)
                .background(Color.LightGray)
                .clickable { onOpenGallery() },
            contentAlignment = Alignment.Center
        ) {
            if (lastPhoto != null) {
                AsyncImage(
                    model = lastPhoto,
                    contentDescription = I18n.tr("上一張照片"),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.PhotoLibrary,
                    contentDescription = I18n.tr("相簿"),
                    tint = overlayDarkText,
                    modifier = Modifier.size(iconSize)
                )
            }
        }
    }

    @Composable
    fun ShutterButton(compact: Boolean = false) {
        // v1.8 真正原因：之前這裡的 Icon 沒有指定 tint，沿用淺色主題的
        // 深色 LocalContentColor，黑圖示壓在黑底操作列上完全看不見——
        // v1.7 截圖裡拍照鍵其實有排進版面，只是看不見；縮小＋捲動沒修到
        // 顏色，所以還是「沒有拍照鍵」。這版改成深色圓鍵＋白色圖示，
        // tint 明確指定，在半透明白底上一定看得見。
        val buttonSize = if (compact) 60.dp else 76.dp
        val iconSize = if (compact) 32.dp else 40.dp
        Box(
            modifier = Modifier
                .size(buttonSize)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.92f))
                .clickable { if (videoMode) toggleRecording() else takePhoto() },
            contentAlignment = Alignment.Center
        ) {
            if (videoMode) {
                // v4.5 錄影鍵：紅色圓點開始、紅色方塊停止。
                Box(
                    modifier = Modifier
                        .size(iconSize)
                        .clip(if (isRecording) RoundedCornerShape(6.dp) else CircleShape)
                        .background(Color.Red)
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.PhotoCamera,
                    contentDescription = I18n.tr("拍照"),
                    tint = Color.White,
                    modifier = Modifier.size(iconSize)
                )
            }
        }
    }

    @Composable
    fun GalleryButton(compact: Boolean = false) {
        val buttonSize = if (compact) 48.dp else 64.dp
        val iconSize = if (compact) 30.dp else 40.dp
        IconButton(
            onClick = { onOpenGallery() },
            modifier = Modifier.size(buttonSize)
        ) {
            Icon(
                imageVector = Icons.Filled.PhotoLibrary,
                contentDescription = I18n.tr("相簿"),
                tint = overlayDarkText,
                modifier = Modifier.size(iconSize)
            )
        }
    }

    @Composable
    fun WatermarkPreviewOverlay() {
        // 預覽水印：構圖時就看得到水印會壓在哪裡、長什麼樣子。
        // 格式跟存檔的一樣（第一行年月日＋星期＋時分秒、第二行標籤），
        // 位置固定在上面中間（v2.6 阿源指定），不再跟存檔水印的位置設定走。
        // 字體大小是預覽寬的 3.8%（v4.1 放大一倍，之前是 1.9%），
        // 在橫向預覽上字大到幾乎佔滿整個寬度（v1.9 依使用者回報縮一半）。
        // 存檔照片上的水印大小不動（仍是照片寬的 3.8%，見 Watermark.kt）。
        // v2.0：預覽水印也跟著水印大小設定走（小 2/3、中 1、大 4/3），
        // 橫向預覽再乘 2/3，跟存檔水印同一套算法，預覽看到的就是存檔後的樣子。
        // v2.7：預覽水印可以手指拖動、放開固定位置（相對座標存進設定，
        // 下次開 App 還在）；橫向預設位置再往上、貼著頂列下面。
        // 拖動只影響預覽，存檔水印完全不動。
        if (!settings.watermarkEnabled) return
        // 每秒更新一次時間；順便讓設定變更（位置、標籤、開關）一秒內反映到預覽上。
        var now by remember { mutableStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) {
            while (true) {
                delay(1000)
                now = System.currentTimeMillis()
            }
        }
        val dateLine = SimpleDateFormat(
            I18n.watermarkDatePattern(), I18n.language.locale
        ).format(Date(now))
        val lines = mutableListOf(dateLine)
        if (settings.watermarkLabel.isNotBlank()) lines.add(settings.watermarkLabel)
        // v4.5：定位開啟時預覽水印多一行座標（還沒定位到顯示「定位中…」）。
        locationLine()?.let { lines.add(it) }
        // 存檔時水印轉幾度，預覽就跟著轉幾度：自動翻轉開著時存檔水印
        // 永遠正向，預覽也不轉；關掉時存檔水印會跟著方向歪，預覽就先
        // 轉給使用者看，存檔後長相跟預覽一致。
        val rotationZ = if (settings.watermarkAutoRotate) 0f
        else PhotoRotation.photoRotationDegrees(sensorOrientation, deviceDegrees).toFloat()
        // v2.6：預覽水印固定放上面中間（阿源指定）。存檔水印維持設定
        // （右上）不動，兩邊不再跟同一個位置設定走——這裡不再看
        // 存檔水印的位置設定。
        // v2.7：預覽水印可以手動拖動（新需求）。位置以相對座標（預覽顯示
        // 範圍寬高的比例）存進設定，下次開 App 還在同一個位置，直到使用者
        // 再拖動它。沒拖過就停在預設位置（上面中間、貼著頂列下面）。
        // 只動預覽水印，存檔水印完全不動（不要把拖動的位置套到存檔水印）。
        // 拖曳從水印本身開始才算——手勢偵測掛在水印 Box 上，拍照鍵和
        // 其他按鈕是另外的 composable，觸摸不會進到水印，不會被干擾。
        // 拖動位置以「水印黑框左上角在顯示範圍內的座標（px）」為準，
        // 拖動中即時跟著手指、放開就固定；存的是相對座標，轉向後位置
        // 按比例換算、還在同一個相對位置。
        // v2.8：直版、橫版的拖動位置分開存（各一組相對座標）。直版右上
        // 角沒按鈕很安全，橫版右上角正好是閃光燈按鈕——共用一組座標
        // 轉向後水印會互竄、被按鈕蓋住一半。轉向時 customPos 必須重讀
        // 目前方向存過的位置，所以 remember 一定要 key isLandscape，
        // 不然轉向後還留著舊方向的值；該方向沒拖過就用預設（上面中間、
        // 貼著頂列下面）。直版沒拖過時退回 v2.7 的舊值（使用者是在直版
        // 拖的），橫版不退回。
        var customPos by remember(isLandscape) {
            mutableStateOf(
                run {
                    val x = if (isLandscape) settings.previewWatermarkOffsetXLandscape
                    else settings.previewWatermarkOffsetXPortrait
                    val y = if (isLandscape) settings.previewWatermarkOffsetYLandscape
                    else settings.previewWatermarkOffsetYPortrait
                    if (x < 0f || y < 0f) null else x to y
                }
            )
        }
        // 水印黑框量到的實際尺寸（px）；拖動的夾取與相對座標換算都要用它。
        var wmSizePx by remember { mutableStateOf(IntSize.Zero) }
        // 拖動中才用 dragOffsetPx；放開後位置存進 customPos，拖動狀態就結束。
        var dragging by remember { mutableStateOf(false) }
        var dragOffsetPx by remember { mutableStateOf(IntOffset.Zero) }
        // 上方浮著設定＋比例＋閃光燈＋變焦兩列（直向），水印放上面時往下避開，
        // 不然會蓋住按鍵；橫向時左右兩邊浮著導覽列與操作列，水印放左右時
        // 往內避開，不要被浮層蓋住。
        // 直向兩列共約 112dp（v2.1 加了變焦列，原本只有一列是 64dp）。
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            // v2.2：預覽改 FIT_CENTER，比例跟螢幕不一樣時會有黑邊；
            // 水印要落在照片實際顯示的範圍內，不要壓在黑邊上。
            // 顯示範圍 = 把有效裁切比例（跟存檔照片同一個）置中放進整個預覽區，
            // 存檔照片的內容就是這塊區域；黑邊不算在內。
            val (cropW, cropH) = PhotoRotation.effectiveCropRatio(aspectRatio, deviceDegrees)
            val containerAspect = maxWidth / maxHeight
            val cropAspect = cropW.toFloat() / cropH
            val displayWidth =
                if (cropAspect > containerAspect) maxWidth else maxHeight * cropAspect
            val displayHeight =
                if (cropAspect > containerAspect) maxWidth / cropAspect else maxHeight
            // 黑邊高度（顯示範圍置中，上下各留一半）；水印往下避開頂列時，
            // 黑邊已經把水印往內推的部分不用重複算，只補不足的。
            val barVertical = (maxHeight - displayHeight) / 2
            // v2.6：上面中間只須往下避開頂列（橫向頂列約 64dp、
            // 直向兩列約 120dp），再多留 8dp 空隙，不然會撞到頂列
            // 的按鈕；置中不會撞到左右兩邊的控制列，不用左右避讓。
            // v2.7：橫向預覽水印再往上——貼著頂列下面。頂列高 = 狀態列＋
            // 8＋40＋8（64dp），水印頂部 = 頂列底＋8dp 空隙；原本 topOffset
            // 外面又加了 margin（約 16dp），看起來在畫面上方三分之一處。
            // 橫向預設位置改成只用 topOffset，不再額外加 margin。
            // 直向不動（兩列下面＋margin）。
            val topOffset = run {
                val topBar = if (isLandscape) 64.dp else 120.dp
                (topBar + statusTop - barVertical).coerceAtLeast(0.dp)
            }
            // v4.1：預覽水印字體放大一倍，= 預覽寬的 3.8% × 尺寸檔倍率
            // × 橫向 2/3（v1.9 曾縮一半成 1.9%，用戶覺得太小改回來），
            // 跟存檔水印同一套基準。v2.2：「預覽寬」改成照片顯示範圍的寬
            // （之前是整個預覽區的寬），字體才跟照片上的比例一致。
            val w = displayWidth
            val landscapeFactor = if (isLandscape) 2f / 3f else 1f
            val textSize = with(LocalDensity.current) {
                (w * 0.038f * settings.watermarkSize.factor * landscapeFactor).toSp()
            }
            val pad = w * 0.023f
            val margin = w * 0.019f
            val corner = w * 0.011f
            // v2.7：預覽水印改成 offset 定位（統一座標系，絕對左上角 px），
            // 為了支援拖動。預設位置 = 上面中間（x 置中、y 貼著頂列下面），
            // 跟 v2.6 之前用 Alignment.TopCenter＋padding 排出來的位置一樣，
            // 只是改成 offset 算（橫向 y 就是 topOffset，直向 y 是 margin＋topOffset）。
            val density = LocalDensity.current
            val displayWpx = with(density) { displayWidth.toPx() }
            val displayHpx = with(density) { displayHeight.toPx() }
            val defaultTopPx = with(density) {
                (if (isLandscape) topOffset else margin + topOffset).toPx()
            }
            val defaultOffsetPx = IntOffset(
                x = ((displayWpx - wmSizePx.width) / 2).roundToInt().coerceAtLeast(0),
                y = defaultTopPx.roundToInt().coerceAtLeast(0)
            )
            // 夾在顯示範圍內：水印整顆留在照片顯示範圍裡，不跑到黑邊上面。
            fun clampOffset(offsetPx: IntOffset): IntOffset {
                val maxX = (displayWpx - wmSizePx.width).roundToInt().coerceAtLeast(0)
                val maxY = (displayHpx - wmSizePx.height).roundToInt().coerceAtLeast(0)
                return IntOffset(
                    x = offsetPx.x.coerceIn(0, maxX),
                    y = offsetPx.y.coerceIn(0, maxY)
                )
            }
            // 拖動位置換算回相對座標（顯示範圍寬高的比例）存進設定，
            // 下次開 App 還在同一個位置。只存預覽水印的位置，存檔水印不動。
            // v2.8：存進目前方向的那一組座標（直版、橫版各記各的），
            // 轉向後讀另一組，不會互竄。
            fun saveCustomPos(offsetPx: IntOffset) {
                val maxX = (displayWpx - wmSizePx.width).coerceAtLeast(1f)
                val maxY = (displayHpx - wmSizePx.height).coerceAtLeast(1f)
                val fx = (offsetPx.x / maxX).coerceIn(0f, 1f)
                val fy = (offsetPx.y / maxY).coerceIn(0f, 1f)
                // v2.8：存進目前方向的那一組座標（直版、橫版各記各的），
                // 轉向後讀另一組，不會互竄。
                // 注意：這裡不能寫成 if (isLandscape) 後面接大括號的分支——
                // 結構測試用 indexOf 找橫向版面分支的第一個 if (isLandscape)
                // 大括號，這裡先出現會讓它抓錯區塊，所以用 when 寫。
                when {
                    isLandscape -> {
                        settings.previewWatermarkOffsetXLandscape = fx
                        settings.previewWatermarkOffsetYLandscape = fy
                    }
                    else -> {
                        settings.previewWatermarkOffsetXPortrait = fx
                        settings.previewWatermarkOffsetYPortrait = fy
                    }
                }
                customPos = fx to fy
            }
            // 目前位置：拖動中用拖動中的座標；拖過的用存的相對座標換算；
            // 沒拖過用預設位置。
            val displayedOffsetPx = when {
                dragging -> dragOffsetPx
                customPos != null -> {
                    val (fx, fy) = customPos!!
                    clampOffset(
                        IntOffset(
                            x = (fx * (displayWpx - wmSizePx.width)).roundToInt(),
                            y = (fy * (displayHpx - wmSizePx.height)).roundToInt()
                        )
                    )
                }
                else -> defaultOffsetPx
            }
            // 拖曳手勢在 pointerInput(Unit) 裡（只建一次），裡面讀到的
            // 必須是最新的值——用 rememberUpdatedState 抓，否則會讀到舊的。
            val latestDisplayedOffset by rememberUpdatedState(displayedOffsetPx)
            val latestClamp by rememberUpdatedState(::clampOffset)
            val latestSave by rememberUpdatedState(::saveCustomPos)
            // 外層 Box 就是照片的顯示範圍（置中），水印貼在它的角落，
            // 絕對不會跑到黑邊上面。
            Box(
                modifier = Modifier
                    .size(displayWidth, displayHeight)
                    .align(Alignment.Center)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset { displayedOffsetPx }
                        .onSizeChanged { wmSizePx = it }
                        .pointerInput(Unit) {
                            // 拖曳只響應從水印上開始的觸摸（手勢掛在水印 Box
                            // 本身），拍照鍵和其他按鈕是另外的 composable，
                            // 觸摸不會進到這裡，不會干擾拍照。
                            detectDragGestures(
                                onDragStart = {
                                    // 從目前位置開始拖（預設位置或上次拖到的
                                    // 地方），手指一動就跟著走，不會跳一下。
                                    dragging = true
                                    dragOffsetPx = latestClamp(latestDisplayedOffset)
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragOffsetPx = latestClamp(
                                        dragOffsetPx + IntOffset(
                                            dragAmount.x.roundToInt(),
                                            dragAmount.y.roundToInt()
                                        )
                                    )
                                },
                                onDragEnd = {
                                    dragging = false
                                    latestSave(dragOffsetPx)
                                },
                                onDragCancel = {
                                    // 取消就回到拖之前的位置（預設或上次存的）。
                                    dragging = false
                                }
                            )
                        }
                        .graphicsLayer { this.rotationZ = rotationZ }
                        .background(
                            Color.Black.copy(alpha = 150f / 255f),
                            RoundedCornerShape(corner)
                        )
                        .padding(horizontal = pad, vertical = pad * 0.7f)
                ) {
                    Column {
                        for (line in lines) {
                            Text(
                                text = line,
                                color = Color(settings.watermarkColor.argb),
                                fontSize = textSize,
                                // v4.1：上下兩行拉近，行高壓到字體的 1.05 倍
                                // （預設行高比較鬆，兩行之間空一大截）。
                                lineHeight = textSize * 1.05f,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun PreviewBox(modifier: Modifier) {
        Box(modifier = modifier) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).also {
                        // v2.2 所見即所得：改回 FIT_CENTER 完整顯示整個預覽畫面，
                        // 不裁切。比例跟螢幕不一樣時兩邊留黑邊，這是對的——
                        // 黑邊以外的才是照片會存下來的範圍（預覽比例已設成跟
                        // 存檔裁切一樣，見綁定時的 setTargetAspectRatio）。
                        // 9:16 直拍、16:9 橫拍時比例跟螢幕一樣，還是滿版、沒有黑邊。
                        // v1.8 曾改 FILL_CENTER 全螢幕填滿，但那會把預覽裁掉、
                        // 預覽跟照片永遠對不上，所以改回來。
                        it.scaleType = PreviewView.ScaleType.FIT_CENTER
                        previewView = it
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            // 預覽水印疊在預覽上面，不遮拍照鍵（拍照鍵在操作列，不在預覽區裡）。
            WatermarkPreviewOverlay()
        }
    }

    // v3.2：外層 Box 讓白閃遮罩可以疊在直向橫向版面的最上層
    // （一個遮罩、兩個方向共用），蓋住整個畫面。
    Box(modifier = Modifier.fillMaxSize()) {
        if (isLandscape) {
        // 橫向版面：預覽全螢幕鋪滿，控制列改成半透明白色浮層。
        // 頂列放比例＋閃光燈（橫排，跟直向頂列一樣），右側固定操作列放
        // 變焦＋拍照鍵＋縮圖＋相簿。v2.4：v2.3 把變焦移到右側固定區後，
        // 固定區太高、可捲動的上段只剩約 67dp，比例只剩「1:1」看得到；
        // 比例＋閃光燈改放頂列，三個選項全都看得到；右側只剩四組、
        // 總高約 318dp、橫向可用約 377dp，全部放得下，不再需要捲動。
        // 拍照鍵消失的真正原因（v1.7 截圖）：拍照鍵其實有排進版面，但圖示
        // 沒有指定 tint，沿用淺色主題的深色 LocalContentColor，黑圖示壓在
        // 黑底操作列上完全看不見；這版拍照鍵改深色圓鍵＋白色圖示（tint
        // 明確指定），在半透明白底上一定看得見。
        Box(modifier = Modifier.fillMaxSize()) {
            PreviewBox(modifier = Modifier.fillMaxSize())
            // 橫向頂列：比例＋閃光燈（橫排）。左右留空避開左側導覽列
            // （約 92dp）與右側操作列（約 124dp），不要被浮層蓋住。
            // v2.5：兩邊都要再加上系統列 insets——右邊是導航列寬度，
            // 沒算它右側操作列就往左伸進頂列、蓋住閃光燈的「關」字
            // （圖一）；左邊是螢幕缺口，同理。
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 92.dp + leftInset, end = 132.dp + rightInset, top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RatioButtons(vertical = false, compact = true)
                FlashButton(compact = true)
            }
            // 橫向右側固定操作列：變焦三檔＋拍照鍵＋縮圖＋相簿，
            // 全部固定、不可捲動，永遠看得到（v2.3 變焦放固定區的決定不變）。
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .padding(end = 12.dp, top = 8.dp, bottom = 8.dp)
                    .width(112.dp)
                    .background(overlayWhite, RoundedCornerShape(24.dp))
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ModeToggle(compact = true)
                ZoomButtons(vertical = true, compact = true)
                ShutterButton(compact = true)
                ThumbnailButton(compact = true)
                GalleryButton(compact = true)
            }
        }
    } else {
        // 直向版面：預覽全螢幕鋪滿，控制列改成半透明白色浮層。
        // 上方浮一列：設定＋比例＋閃光燈；下方浮一條操作列：縮圖／拍照／相簿。
        // 拍照鍵在固定高度的操作列裡，不捲動、不被預覽蓋住。
        Box(modifier = Modifier.fillMaxSize()) {
            PreviewBox(modifier = Modifier.fillMaxSize())
            // 上方浮動列：設定＋比例＋閃光燈（半透明白底、深色字），
            // 第二列是變焦三檔 0.6x／1.0x／2.0x（v2.1），置中。
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .size(48.dp)
                            .background(overlayWhite, CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = I18n.tr("設定"),
                            tint = overlayDarkText
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RatioButtons(vertical = false)
                        FlashButton()
                    }
                }
                ZoomButtons(vertical = false)
            }
            // v4.5：拍照／錄影模式切換（操作列上方置中）
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 112.dp)
            ) { ModeToggle() }
            // 下方浮動操作列：縮圖／拍照／相簿（半透明白底）
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                    .background(overlayWhite, RoundedCornerShape(28.dp))
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ThumbnailButton()
                ShutterButton()
                GalleryButton()
            }
        }
    }
        // v3.2：拍照閃爍遮罩（原生相機的視覺回饋），疊在最上層、
        // 蓋住整個畫面（含控制列）。alpha 是 0 時不畫；遮罩沒有
        // clickable，不會吃掉觸摸、不擋操作、不影響拍照和存檔。
        // v3.7：阿源要求白閃改黑閃，夜間拍照比較不刺眼。
        if (flashAlpha.value > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = flashAlpha.value))
            )
        }
    }
}

private suspend fun android.content.Context.getCameraProvider(): ProcessCameraProvider =
    suspendCancellableCoroutine { cont ->
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener(
            { cont.resume(future.get()) },
            ContextCompat.getMainExecutor(this)
        )
    }

/**
 * 拍照候選解析度（v2.3）：裝置支援、寬不超過 4096 的 JPEG 尺寸，
 * 由大到小排（優先 4096×2304）。綁定時依序嘗試、成功就停；
 * 全部失敗才退回不指定解析度。之前只取最大一個、綁定失敗就直接
 * 退回 CameraX 預設小尺寸（橫拍照片只剩 1296×729）。
 * 都沒有回傳空清單（呼叫端再補 null 當最後退路）。
 */
private fun getCandidateJpegSizes(context: Context): List<Size> {
    return try {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        for (id in manager.cameraIdList) {
            val chars = manager.getCameraCharacteristics(id)
            if (chars.get(CameraCharacteristics.LENS_FACING) !=
                CameraCharacteristics.LENS_FACING_BACK
            ) {
                continue
            }
            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                ?: continue
            val sizes = map.getOutputSizes(ImageFormat.JPEG) ?: continue
            return sizes.filter { it.width <= 4096 }
                .sortedByDescending { it.width * it.height }
                .take(8)
        }
        emptyList()
    } catch (e: Exception) {
        emptyList()
    }
}

/**
 * 目前的系統顯示旋轉（Surface.ROTATION_*，v2.6）：
 * 螢幕轉了它一定是對的，是 targetRotation 唯一的方向來源。
 * API 30+ 用 Context.getDisplay()；舊版才退回已廢棄的
 * WindowManager.defaultDisplay（新版裝置上不可靠，只當舊裝置退路）。
 * 拿不到就回傳 ROTATION_0。
 */
private fun currentDisplayRotation(context: Context): Int {
    return try {
        if (android.os.Build.VERSION.SDK_INT >=
            android.os.Build.VERSION_CODES.R
        ) {
            context.display?.rotation ?: Surface.ROTATION_0
        } else {
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
                ?.defaultDisplay?.rotation ?: Surface.ROTATION_0
        }
    } catch (_: Exception) {
        Surface.ROTATION_0
    }
}

/** 後鏡頭感應器方向（一般手機是 90 度），拿不到就預設 90。 */
private fun getBackCameraSensorOrientation(context: Context): Int {
    return try {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        for (id in manager.cameraIdList) {
            val chars = manager.getCameraCharacteristics(id)
            if (chars.get(CameraCharacteristics.LENS_FACING) !=
                CameraCharacteristics.LENS_FACING_BACK
            ) {
                continue
            }
            return chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        }
        90
    } catch (e: Exception) {
        90
    }
}


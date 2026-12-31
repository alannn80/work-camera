package com.workcamera

import android.content.Context
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import com.workcamera.ui.CameraScreen
import com.workcamera.ui.GalleryScreen
import com.workcamera.ui.SettingsDialog
import kotlin.math.abs

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // v1.8 全螢幕 edge-to-edge：內容畫到系統列後面，預覽邊到邊鋪滿；
        // 浮動控制列自己用 systemBars insets 避開系統列，不被蓋住。
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val settings = AppSettings(this)
        // v4.5：介面語言（繁體中文／简体中文／English）
        I18n.language = settings.language

        // 排程自動銷毀，並在啟動時先清一次過期照片
        CleanupWorker.schedule(this)
        Thread { PhotoStore.deleteExpired(this, settings.retentionDays) }.start()

        setContent {
            MaterialTheme {
                var screen by remember { mutableStateOf(Screen.Camera) }
                var showSettings by remember { mutableStateOf(false) }
                var language by remember { mutableStateOf(settings.language) }
                // v3.6：相機畫面保持螢幕常亮；v3.7 亮度改為自動＋下限；
                // v3.8 下限 0.5 改 0.4，亮度改為整個 App 都套用；
                // v3.9 下限再降到 0.3，曲線放緩、平滑加強。
                // 阿源回報：手機自動螢幕鎖定時間到，相機也會被關掉；
                // 手機自動調整亮度時，相機畫面也會跟著暗。
                // v3.6 修法是固定亮度 0.9，但阿源覺得太亮，
                // v3.7 改成用光線感應器跟著環境光自動調整、下限 0.5，
                // 試用後還是偏亮，v3.8 下限降到 0.4
                // （換算見 BrightnessPolicy.brightnessForLux）。
                // 另外阿源回報切到相簿亮度就降了：v3.7 亮度只套用在
                // 相機畫面，切相簿就還原系統亮度、夜間變暗；
                // v3.8 改為整個 App 前景期間都套用亮度政策，
                // 相機、相簿、設定打開時都維持，離開 App 才還原。
                // v3.8 試用後阿源回報切到相簿／相片時反而更亮，
                // 夜間整體還是太亮：v3.9 下限降到 0.3、曲線放緩，
                // 平滑係數也調小，切畫面或移動手機時亮度
                // 不會被環境光突然拉高。
                // 阿源並要求相簿亮度跟相機畫面完全一樣：v3.9 起
                // 光線感應器只在相機畫面顯示且設定未打開時才更新
                // 亮度；切到相簿（或設定打開）凍結在切換前最後的
                // 亮度值，不再依感應器更新、也不還原系統亮度，
                // 回到相機畫面才恢復感應器更新。
                // 常亮旗標維持原行為：只有「相機畫面顯示中且設定
                // 沒打開」時才加 FLAG_KEEP_SCREEN_ON（不觸發自動鎖定），
                // 切到相簿、打開設定就清除，恢復自動鎖定。
                DisposableEffect(screen, showSettings) {
                    val window = this@MainActivity.window
                    if (screen == Screen.Camera && !showSettings) {
                        window.addFlags(
                            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                        )
                    }
                    onDispose {
                        window.clearFlags(
                            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                        )
                    }
                }
                // v3.8：亮度政策整個 App 套用，不綁畫面。
                // DisposableEffect(Unit) 只在進 App 時註冊一次光線
                // 感應器，onDispose（離開 App／Activity 銷毀）才解除
                // 監聽並把亮度還原成系統預設
                // （BRIGHTNESS_OVERRIDE_NONE），不殘留、不影響其他 App。
                // v3.9：下限降到 0.3，平滑係數 0.25 改 0.15，
                // 反應慢一點，切畫面／移動手機時亮度不會突然拉高。
                // 感應器維持全 App 一次註冊，但 listener 只在相機
                // 畫面且設定未打開時才套用新亮度；切到相簿／開設定
                // 就凍結在最後的亮度值，相簿跟相機完全一樣亮。
                // 用 rememberUpdatedState 讓 listener 讀到最新畫面狀態。
                val screenState = rememberUpdatedState(screen)
                val showSettingsState = rememberUpdatedState(showSettings)
                DisposableEffect(Unit) {
                    val window = this@MainActivity.window
                    // v4.1：初始先設下限 0.1，等感應器讀數進來再往上調；
                    // 裝置沒有光線感應器時就固定在 0.1。
                    window.attributes = window.attributes.apply {
                        screenBrightness = 0.1f
                    }
                    val sensorManager = this@MainActivity
                        .getSystemService(Context.SENSOR_SERVICE)
                        as? SensorManager
                    val lightSensor =
                        sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)
                    var lightListener: SensorEventListener? = null
                    if (lightSensor != null) {
                        // 指數移動平均平滑，避免亮度跳動；
                        // v3.9 係數 0.25 改 0.15，反應慢一點，
                        // 切畫面／移動手機時不會被環境光突然拉高；
                        // 變化小於 0.01 不更新 window。
                        var smoothed = 0.1f
                        var applied = 0.1f
                        lightListener = object : SensorEventListener {
                            override fun onSensorChanged(
                                event: SensorEvent
                            ) {
                                // v3.9：只在相機畫面且設定未打開時
                                // 更新亮度；切到相簿／開設定就凍結
                                // 在最後的亮度值（平滑值也不動），
                                // 回相機再從凍結值平滑接續，不跳亮。
                                if (screenState.value != Screen.Camera ||
                                    showSettingsState.value
                                ) {
                                    return
                                }
                                val lux = event.values.firstOrNull()
                                    ?: return
                                val target = brightnessForLux(lux)
                                smoothed += (target - smoothed) * 0.15f
                                if (abs(smoothed - applied) >= 0.01f) {
                                    applied = smoothed
                                    window.attributes =
                                        window.attributes.apply {
                                            screenBrightness = smoothed
                                        }
                                }
                            }

                            override fun onAccuracyChanged(
                                sensor: Sensor?,
                                accuracy: Int
                            ) {
                            }
                        }
                        sensorManager?.registerListener(
                            lightListener,
                            lightSensor,
                            SensorManager.SENSOR_DELAY_NORMAL
                        )
                    }
                    onDispose {
                        lightListener?.let {
                            sensorManager?.unregisterListener(it)
                        }
                        window.attributes = window.attributes.apply {
                            screenBrightness =
                                WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                        }
                    }
                }
                // v1.8：相機畫面全螢幕，導覽列改成半透明白色浮在預覽上面。
                // 直向不再留 TopBar＋底部導覽列佔空間，相機畫面自己帶浮動
                // 控制列（設定＋比例＋閃光燈在上、縮圖／拍照／相簿在下），
                // 相簿頁自帶返回列；橫向左側導覽列浮在預覽上，不佔版面空間。
                val isLandscape =
                    LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

                val content: @Composable () -> Unit = {
                    when (screen) {
                        Screen.Camera -> CameraScreen(
                            settings = settings,
                            onOpenGallery = { screen = Screen.Gallery },
                            onOpenSettings = { showSettings = true }
                        )
                        Screen.Gallery -> GalleryScreen(
                            onBackToCamera = { screen = Screen.Camera }
                        )
                    }
                }

                key(language) {
                if (isLandscape) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        content()
                        NavigationRail(
                            modifier = Modifier
                                .fillMaxHeight()
                                .windowInsetsPadding(WindowInsets.systemBars),
                            containerColor = Color.White.copy(alpha = 0.65f),
                            contentColor = Color(0xFF212121),
                            header = {
                                IconButton(onClick = { showSettings = true }) {
                                    Icon(Icons.Filled.Settings, contentDescription = I18n.tr("設定"))
                                }
                            }
                        ) {
                            NavigationRailItem(
                                selected = screen == Screen.Camera,
                                onClick = { screen = Screen.Camera },
                                icon = { Icon(Icons.Filled.PhotoCamera, contentDescription = null) },
                                label = { Text(I18n.tr("相機")) }
                            )
                            NavigationRailItem(
                                selected = screen == Screen.Gallery,
                                onClick = { screen = Screen.Gallery },
                                icon = { Icon(Icons.Filled.PhotoLibrary, contentDescription = null) },
                                label = { Text(I18n.tr("相簿")) }
                            )
                        }
                    }
                } else {
                    // 直向：內容全螢幕（相機畫面自己帶浮動控制列；相簿自帶返回列）
                    Box(modifier = Modifier.fillMaxSize()) { content() }
                }
                }
                if (showSettings) {
                    SettingsDialog(
                        settings = settings,
                        onDismiss = { showSettings = false },
                        onSettingsChanged = { language = settings.language }
                    )
                }
            }
        }
    }

    private enum class Screen { Camera, Gallery }
}

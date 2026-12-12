package com.workcamera

import android.content.res.Configuration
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import com.workcamera.ui.CameraScreen
import com.workcamera.ui.GalleryScreen
import com.workcamera.ui.SettingsDialog

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // v1.8 全螢幕 edge-to-edge：內容畫到系統列後面，預覽邊到邊鋪滿；
        // 浮動控制列自己用 systemBars insets 避開系統列，不被蓋住。
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val settings = AppSettings(this)

        // 排程自動銷毀，並在啟動時先清一次過期照片
        CleanupWorker.schedule(this)
        Thread { PhotoStore.deleteExpired(this, settings.retentionDays) }.start()

        setContent {
            MaterialTheme {
                var screen by remember { mutableStateOf(Screen.Camera) }
                var showSettings by remember { mutableStateOf(false) }
                // v3.6：相機畫面保持螢幕常亮＋固定亮度。
                // 阿源回報：手機自動螢幕鎖定時間到，相機也會被關掉；
                // 手機自動調整亮度時，相機畫面也會跟著暗。
                // 修法：只有「相機畫面顯示中且設定沒打開」時，
                // 才加 FLAG_KEEP_SCREEN_ON（不觸發自動鎖定），並把
                // window 亮度固定在 0.9（夠亮看得清預覽、又不刺眼，
                // 不受系統自動亮度干擾）。切到相簿、打開設定、或
                // 離開 App 時，DisposableEffect 的 onDispose 一定會
                // 清除常亮旗標、把亮度還原成系統預設
                // （BRIGHTNESS_OVERRIDE_NONE），不殘留、不影響其他畫面。
                DisposableEffect(screen, showSettings) {
                    val window = this@MainActivity.window
                    if (screen == Screen.Camera && !showSettings) {
                        window.addFlags(
                            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                        )
                        window.attributes = window.attributes.apply {
                            screenBrightness = 0.9f
                        }
                    }
                    onDispose {
                        window.clearFlags(
                            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                        )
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
                                    Icon(Icons.Filled.Settings, contentDescription = "設定")
                                }
                            }
                        ) {
                            NavigationRailItem(
                                selected = screen == Screen.Camera,
                                onClick = { screen = Screen.Camera },
                                icon = { Icon(Icons.Filled.PhotoCamera, contentDescription = null) },
                                label = { Text("相機") }
                            )
                            NavigationRailItem(
                                selected = screen == Screen.Gallery,
                                onClick = { screen = Screen.Gallery },
                                icon = { Icon(Icons.Filled.PhotoLibrary, contentDescription = null) },
                                label = { Text("相簿") }
                            )
                        }
                    }
                } else {
                    // 直向：內容全螢幕（相機畫面自己帶浮動控制列；相簿自帶返回列）
                    Box(modifier = Modifier.fillMaxSize()) { content() }
                }
                if (showSettings) {
                    SettingsDialog(settings = settings, onDismiss = { showSettings = false })
                }
            }
        }
    }

    private enum class Screen { Camera, Gallery }
}

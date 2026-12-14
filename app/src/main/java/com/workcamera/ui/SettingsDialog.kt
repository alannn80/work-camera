package com.workcamera.ui

import android.content.Intent
import android.net.Uri

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.workcamera.AppSettings
import com.workcamera.PhotoStore
import com.workcamera.WatermarkPosition
import com.workcamera.WatermarkSize

@Composable
fun SettingsDialog(settings: AppSettings, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var retentionDays by remember { mutableStateOf(settings.retentionDays) }
    var shutterSoundEnabled by remember { mutableStateOf(settings.shutterSoundEnabled) }
    var watermarkEnabled by remember { mutableStateOf(settings.watermarkEnabled) }
    var watermarkLabel by remember { mutableStateOf(settings.watermarkLabel) }
    var watermarkPosition by remember { mutableStateOf(settings.watermarkPosition) }
    var watermarkAutoRotate by remember { mutableStateOf(settings.watermarkAutoRotate) }
    var watermarkSize by remember { mutableStateOf(settings.watermarkSize) }

    val photos = remember { PhotoStore.listPhotos(context) }
    val totalMb = remember { PhotoStore.totalSizeBytes(context) / 1024.0 / 1024.0 }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("設定") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text("照片保留天數")
                // v3.1：1–7 天七顆按鈕在對話框寬度內放不下（第 5 顆只露一點邊，
                // 5–7 天點不到），改成可左右滑動，七天全部點得到。
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // v4.3：最左邊加「不刪除」（0 天），選了照片不自動刪除。
                    for (days in 0..7) {
                        FilterChip(
                            selected = retentionDays == days,
                            onClick = { retentionDays = days },
                            label = {
                                Text(if (days == 0) "不刪除" else "${days}天")
                            }
                        )
                    }
                }
                Text(
                    text = if (retentionDays == 0) {
                        "照片不會自動刪除，要自己手動刪"
                    } else {
                        "超過天數的照片會自動刪除"
                    },
                    modifier = Modifier.padding(top = 4.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                // v3.2 拍照聲開關：預設開，關掉就完全沒聲音；
                // 開著時音量約一半（舊的固定最大聲太吵了）。
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("拍照聲")
                    Switch(
                        checked = shutterSoundEnabled,
                        onCheckedChange = { shutterSoundEnabled = it }
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("拍照加上時間水印")
                    Switch(
                        checked = watermarkEnabled,
                        onCheckedChange = { watermarkEnabled = it }
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = watermarkLabel,
                    onValueChange = { watermarkLabel = it },
                    label = { Text("水印第二行標籤") },
                    placeholder = { Text("可留空") },
                    supportingText = { Text("留空就不顯示第二行") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text("水印位置")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (pos in WatermarkPosition.values()) {
                        FilterChip(
                            selected = watermarkPosition == pos,
                            onClick = { watermarkPosition = pos },
                            label = { Text(pos.label) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text("水印大小")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (size in WatermarkSize.values()) {
                        FilterChip(
                            selected = watermarkSize == size,
                            onClick = { watermarkSize = size },
                            label = { Text(size.label) }
                        )
                    }
                }
                Text(
                    text = "中是現在的大小；小是中的三分之二，大是中的三分之四。橫向照片的水印會再小三分之一",
                    modifier = Modifier.padding(top = 4.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("水印自動翻轉")
                    Switch(
                        checked = watermarkAutoRotate,
                        onCheckedChange = { watermarkAutoRotate = it }
                    )
                }
                Text(
                    text = "開啟時橫拍直拍水印都會自動轉正；關掉就固定照原本方向壓",
                    modifier = Modifier.padding(top = 4.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text("已儲存 ${photos.size} 張照片，共 ${"%.1f".format(totalMb)} MB")
                Text("照片只存在這個 App 裡，不會出現在手機相簿")
                Spacer(modifier = Modifier.height(16.dp))
                // v4.4：設定底部加開源連結，點了用瀏覽器開 GitHub 倉庫。
                TextButton(
                    onClick = {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://github.com/alannn80/work-camera")
                            )
                        )
                    }
                ) {
                    Text("開源連結：github.com/alannn80/work-camera")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                settings.retentionDays = retentionDays
                settings.shutterSoundEnabled = shutterSoundEnabled
                settings.watermarkEnabled = watermarkEnabled
                settings.watermarkLabel = watermarkLabel.trim()
                settings.watermarkPosition = watermarkPosition
                settings.watermarkAutoRotate = watermarkAutoRotate
                settings.watermarkSize = watermarkSize
                Thread {
                    PhotoStore.deleteExpired(context, retentionDays)
                }.start()
                onDismiss()
            }) { Text("完成") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

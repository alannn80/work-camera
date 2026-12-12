package com.workcamera.ui

import android.content.res.Configuration
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.workcamera.Photo
import com.workcamera.PhotoStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(onBackToCamera: () -> Unit = {}) {
    val context = LocalContext.current
    // v3.6：相簿網格直向改 4 欄（原本 3 欄）、橫向維持 5 欄。
    // 橫向畫面比較寬，網格 5 欄才不會每張圖被拉得太寬。
    val isLandscape =
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var photos by remember { mutableStateOf<List<Photo>>(emptyList()) }
    var viewing by remember { mutableStateOf<Photo?>(null) }
    var deleting by remember { mutableStateOf<Photo?>(null) }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    // v2.1 多選刪除：先跳確認對話框，確認後才刪。
    var confirmDeleteSelected by remember { mutableStateOf(false) }

    fun refresh() {
        photos = PhotoStore.listPhotos(context)
    }

    fun exitSelection() {
        selecting = false
        selected = emptySet()
    }

    fun shareSelected() {
        if (selected.isEmpty()) return
        val uris = ArrayList(
            photos.filter { selected.contains(it.file.absolutePath) }
                .map { photo ->
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        photo.file
                    )
                }
        )
        val share = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(share, "分享照片到 LINE"))
        exitSelection()
    }

    // v2.9：多選存到手機相簿——選中的幾張各複製一份寫進 MediaStore，
    // 存完跳提示。App 內部的那份不動，自動銷毀照舊只刪內部的那份。
    fun saveSelectedToPhoneAlbum() {
        if (selected.isEmpty()) return
        val targets = photos.filter { selected.contains(it.file.absolutePath) }
        val count = PhotoStore.saveToPhoneAlbum(context, targets)
        Toast.makeText(context, "已存到手機相簿 $count 張", Toast.LENGTH_SHORT).show()
        exitSelection()
    }

    // v2.9：單張存到手機相簿（大圖對話框用），同上走 MediaStore。
    fun saveSingleToPhoneAlbum(photo: Photo) {
        if (PhotoStore.saveToPhoneAlbum(context, photo)) {
            Toast.makeText(context, "已存到手機相簿", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "儲存到手機相簿失敗", Toast.LENGTH_SHORT).show()
        }
    }

    // v2.1 多選刪除：刪 App 內部儲存的檔案，不動手機相簿
    // （照片本來就只存 App 內，不寫入手機相簿）。
    fun deleteSelected() {
        if (selected.isEmpty()) return
        var count = 0
        for (photo in photos.filter { selected.contains(it.file.absolutePath) }) {
            if (PhotoStore.deletePhoto(photo)) count++
        }
        Toast.makeText(context, "已刪除 $count 張", Toast.LENGTH_SHORT).show()
        exitSelection()
        refresh()
    }

    LaunchedEffect(Unit) { refresh() }

    BackHandler(enabled = selecting) { exitSelection() }
    // v1.8：直向不再有底部導覽列，系統返回鍵也要能回到相機，不要直接退出 App
    BackHandler(enabled = !selecting) { onBackToCamera() }

    if (photos.isEmpty()) {
        // v4.0：相簿背景改純黑（阿源覺得相簿畫面太亮，
        // 夜間看淺色底刺眼），空相簿狀態也一樣黑底白字。
        // v2.4：橫向時左側有 MainActivity 的導覽列浮在內容上面（約 80dp 寬），
        // 內容要留左邊距，不然文字和按鈕會被蓋住。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .padding(start = if (isLandscape) 88.dp else 0.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("還沒有照片，回到相機拍一張吧", color = Color.LightGray)
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = onBackToCamera) { Text("回到相機") }
            }
        }
        return
    }

    // v4.0：相簿背景改純黑——根容器先鋪黑底再留左邊距，
    // 返回列、操作列、縮圖格間距、格子下方空白全是黑的，
    // 不露出 MaterialTheme 預設淺色底；前景文字/圖示改白色系。
    // v2.4：橫向時左側導覽列浮在內容上面，整個相簿要往右讓 88dp，
    // 標題和第一欄縮圖才不會被蓋住（v2.3 實測標題被蓋、縮圖被切掉）。
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(start = if (isLandscape) 88.dp else 0.dp)
    ) {
        // 返回列：直向時 MainActivity 不再有底部導覽列，靠這顆回到相機
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBackToCamera) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "回到相機",
                    tint = Color.White
                )
            }
            Text(
                text = "相簿",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White
            )
        }
        if (selecting) {
            // v2.9：多選操作列改兩行——「分享／存到手機相簿／刪除」三顆按鈕
            // 加上「已選 N 張／取消」單行放不下（POCO 寬約 411dp 會被擠出螢幕），
            // 改成上面一行顯示張數＋取消、下面一行三顆按鈕各佔三分之一。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "已選 ${selected.size} 張",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = { exitSelection() },
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = Color.White
                        )
                    ) {
                        Text("取消")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { shareSelected() },
                        enabled = selected.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null)
                        Text("分享")
                    }
                    // v2.9 多選存到手機相簿：選中的幾張各存一份到手機相簿。
                    Button(
                        onClick = { saveSelectedToPhoneAlbum() },
                        enabled = selected.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null)
                        Text("存到手機相簿")
                    }
                    // v2.1 多選刪除：點了先跳確認對話框（跟單張刪除一樣），
                    // 確認後才刪。
                    Button(
                        onClick = { confirmDeleteSelected = true },
                        enabled = selected.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            // v4.0 黑底上確保刪除鈕文字是白的、看得清。
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = null)
                        Text("刪除")
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "共 ${photos.size} 張照片（只存在這個 App 裡，不會出現在手機相簿）",
                    modifier = Modifier.weight(1f),
                    color = Color.LightGray
                )
                TextButton(
                    onClick = { selecting = true },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = Color.White
                    )
                ) {
                    Text("多選")
                }
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(if (isLandscape) 5 else 4),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 2.dp),
            // v2.9：格子改密——間距由 4dp 縮到 2dp，縮圖幾乎貼在一起，
            // 接近小米相簿的密度（直向橫向都一樣）。
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(photos, key = { it.file.absolutePath }) { photo ->
                val path = photo.file.absolutePath
                val isSelected = selected.contains(path)
                Box(
                    modifier = Modifier
                        // v3.0：每格固定 1:1 方格（跟手機相簿一樣大），
                        // 縮圖用 ContentScale.Crop 置中裁切填滿，不留白。
                        .aspectRatio(1f)
                        .then(
                            if (isSelected) {
                                Modifier.border(
                                    3.dp,
                                    MaterialTheme.colorScheme.primary
                                )
                            } else Modifier
                        )
                        .combinedClickable(
                            onClick = {
                                if (selecting) {
                                    selected = if (isSelected) {
                                        selected - path
                                    } else {
                                        selected + path
                                    }
                                } else {
                                    viewing = photo
                                }
                            },
                            onLongClick = {
                                if (!selecting) {
                                    selecting = true
                                    selected = setOf(path)
                                }
                            }
                        )
                ) {
                    AsyncImage(
                        model = photo.file,
                        contentDescription = "照片",
                        // v3.0：縮圖置中裁切填滿方格（ContentScale.Crop），不留白。
                        // 之前用預設 Fit 按原始比例顯示，橫向照片上下留白、
                        // 直向照片左右留白，格子看起來還是很空。
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.25f))
                        )
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "已選取",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(28.dp)
                                .background(Color.White, CircleShape)
                        )
                    }
                }
            }
        }
    }

    viewing?.let { photo ->
        Dialog(
            onDismissRequest = { viewing = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            // v3.1：看大圖可左右滑切換照片——HorizontalPager，頁數 = 照片總數，
            // 初始頁是點開的那張；滑到第一張／最後一張不會再往外滑（pager 預設夾住）。
            // key 讓點開不同照片時 pager 從那張開始，不沿用上一次的頁數。
            key(photo.file.absolutePath) {
                val startIndex = photos
                    .indexOfFirst { it.file.absolutePath == photo.file.absolutePath }
                    .coerceAtLeast(0)
                val pagerState = rememberPagerState(initialPage = startIndex) { photos.size }
                // 下面日期、分享、刪除、存到手機相簿全部跟著目前滑到的那張走。
                val currentPhoto = photos.getOrNull(pagerState.currentPage) ?: photo
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .padding(8.dp)
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            IconButton(onClick = { viewing = null }) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = "關閉",
                                    tint = Color.White
                                )
                            }
                        }
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) { page ->
                            val pagePhoto = photos[page]
                            AsyncImage(
                                model = pagePhoto.file,
                                contentDescription = "照片大圖",
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Text(
                            text = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault())
                                .format(Date(currentPhoto.timestampMillis)),
                            color = Color.White,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Button(onClick = {
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    currentPhoto.file
                                )
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "image/jpeg"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(
                                    Intent.createChooser(share, "分享照片到 LINE")
                                )
                            }) {
                                Icon(Icons.Filled.Share, contentDescription = null)
                                Text("分享")
                            }
                            Button(onClick = { deleting = currentPhoto }) {
                                Icon(Icons.Filled.Delete, contentDescription = null)
                                Text("刪除")
                            }
                        }
                        // v2.9 單張存到手機相簿：整行一顆按鈕，不跟分享／刪除擠同一行。
                        Button(
                            onClick = { saveSingleToPhoneAlbum(currentPhoto) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null)
                            Text("儲存到手機相簿")
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }
        }
    }

    deleting?.let { photo ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("刪除這張照片？") },
            text = { Text("刪除後無法復原。") },
            confirmButton = {
                TextButton(onClick = {
                    if (PhotoStore.deletePhoto(photo)) {
                        Toast.makeText(context, "已刪除", Toast.LENGTH_SHORT).show()
                    }
                    deleting = null
                    viewing = null
                    refresh()
                }) { Text("刪除") }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("取消") }
            }
        )
    }

    // v2.1 多選刪除確認：跟單張刪除一樣的確認方式，確認後才刪檔。
    if (confirmDeleteSelected) {
        AlertDialog(
            onDismissRequest = { confirmDeleteSelected = false },
            title = { Text("刪除選取的照片？") },
            text = { Text("將刪除已選的 ${selected.size} 張照片，刪除後無法復原。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteSelected = false
                    deleteSelected()
                }) { Text("刪除") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteSelected = false }) { Text("取消") }
            }
        )
    }
}

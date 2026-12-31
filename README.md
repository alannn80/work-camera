# 工作相機 Work Camera

工作拍照專用的 Android 相機 App。照片和影片只存在 App 內部，不會出現在手機相簿；到期自動刪除，相簿每格顯示刪除倒數。

拍照／錄影都自動壓上時間水印（可加定位位置、五種顏色），比例、變焦、閃光燈一鍵切換，快門聲固定 70% 音量，螢幕常亮＋自動亮度。多選分享到 LINE、儲存到手機相簿，介面支援繁體中文／简体中文／English。

<p align="center">
  <img src="docs/promo-1-camera.jpg" width="260" alt="相機畫面">
  <img src="docs/promo-2-video.jpg" width="260" alt="錄影畫面">
  <img src="docs/promo-3-album.jpg" width="260" alt="相簿畫面">
</p>
<p align="center">
  <img src="docs/promo-4-settings.jpg" width="260" alt="設定畫面">
  <img src="docs/promo-5-privacy.jpg" width="260" alt="照片只存 App 內部">
  <img src="docs/promo-6-controls.jpg" width="260" alt="比例變焦閃光燈">
</p>

## 功能

- **照片只存 App 內部**：不寫入手機相簿、不進 DCIM，解除安裝會連照片一起刪除；要留的照片先分享出去
- **自動刪除**：拍照後 1～7 天自動刪除（預設 3 天），也可選「不刪除」永遠保留
- **時間水印**：照片和影片都壓上年月日、星期、時分秒（錄影時時間跟著走），可自訂位置、文字、大小、顏色（白／黃／綠／藍／紅色塊選擇）
- **比例切換**：1:1、3:4、9:16，橫拍自動轉正
- **變焦**：0.6x、1.0x、2.0x
- **閃光燈**：關、開、常亮
- **錄影**：拍照／錄影模式切換，影片一樣只存 App 內部相簿，可播放、分享、儲存到手機相簿
- **定位**：設定裡可開關（預設關），開啟後水印下面多一行定位位置（地址），座標也寫入 EXIF
- **語言**：繁體中文、简体中文、English，設定裡切換
- **拍照聲**：可開關，音量固定 70% 鎖定、不受手機音量影響；按拍照時螢幕會黑閃一下
- **相簿**：黑色背景，多選分享到 LINE、多選刪除、儲存到手機相簿、大圖左右滑切換
- **螢幕常亮與自動亮度**：相機畫面不自動鎖定；亮度依環境光自動調整（下限 0.1，暗處不刺眼），切到相簿維持相同亮度
- **預覽水印**：即時顯示（字體放大、上下行拉近），可拖動固定位置，直版、橫版各記自己的位置

## 安裝

到 [Releases](../../releases) 下載最新版 APK 直接安裝（需允許安裝未知來源）。

## 自行編譯

- Android Studio（或命令列 Gradle 8.7）
- JDK 17
- minSdk 26、targetSdk 34、Kotlin + CameraX + Jetpack Compose

```bash
chmod +x gradlew
./gradlew assembleDebug
```

編出來的 APK 在 `app/build/outputs/apk/debug/app-debug.apk`。

> 註：啟動圖示以 base64 文字檔保存在 `tools/launcher-icons/`，編譯時會自動解出，不用手動放 PNG；`gradle/wrapper/gradle-wrapper.jar` 是二進位檔，未包含在倉庫裡，若 `./gradlew` 提示找不到它，可從 [Gradle 官方倉庫](https://github.com/gradle/gradle/tree/master/gradle/wrapper)下載，或直接用 Android Studio 開啟專案編譯。

## 授權

MIT License，詳見 [LICENSE](LICENSE)。

import java.util.Base64
import java.util.Properties
import java.io.FileInputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.workcamera"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.workcamera"
        minSdk = 26
        targetSdk = 34
        versionCode = 41
        versionName = "4.5.5"
    }

    // v4.2：固定簽名。之前用臨時測試簽名，每次編譯簽名都可能不一樣，
    // 手機上必須先解除安裝才能裝新版。改用保存在 signing/ 的固定金鑰
    // （不進 GitHub），之後每一版簽名都相同，可直接覆蓋安裝、
    // 設定和照片都保留。沒有金鑰檔的環境（例如別人從 GitHub 下載
    // 原始碼）自動退回預設測試簽名，照樣編得起來。
    val keystorePropsFile = rootProject.file("signing/keystore.properties")
    val keystoreProps = Properties()
    if (keystorePropsFile.exists()) {
        FileInputStream(keystorePropsFile).use { keystoreProps.load(it) }
    }
    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("fixed") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            if (keystorePropsFile.exists()) {
                signingConfig = signingConfigs.getByName("fixed")
            }
        }
        release {
            isMinifyEnabled = false
            if (keystorePropsFile.exists()) {
                signingConfig = signingConfigs.getByName("fixed")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    // 啟動圖示以 base64 文字檔保存在 tools/launcher-icons/，
    // 編譯時自動解出到 build/generated-res/；若 src/main/res 已有同名 PNG 就不覆蓋。
    sourceSets {
        getByName("main") {
            res.srcDirs("src/main/res", "build/generated-res")
        }
    }
}

tasks.register("decodeLauncherIcons") {
    val iconsDir = rootProject.layout.projectDirectory.dir("tools/launcher-icons")
    val outDir = layout.buildDirectory.dir("generated-res")
    inputs.dir(iconsDir)
    outputs.dir(outDir)
    doLast {
        val out = outDir.get().asFile
        iconsDir.asFile.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".png.b64") }
            .forEach { file ->
                val rel = file.relativeTo(iconsDir.asFile).path.removeSuffix(".b64")
                if (project.file("src/main/res/$rel").exists()) return@forEach
                val target = out.resolve(rel)
                target.parentFile.mkdirs()
                target.writeBytes(Base64.getDecoder().decode(file.readText().trim()))
            }
    }
}

tasks.named("preBuild") {
    dependsOn("decodeLauncherIcons")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.camera:camera-core:1.4.2")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    implementation("androidx.camera:camera-video:1.4.2")
    implementation("androidx.media3:media3-transformer:1.4.1")
    implementation("androidx.media3:media3-effect:1.4.1")

    implementation("androidx.work:work-runtime-ktx:2.9.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("io.coil-kt:coil-compose:2.6.0")

    testImplementation("junit:junit:4.13.2")

    debugImplementation("androidx.compose.ui:ui-tooling")
}

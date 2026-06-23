# AudioRecordPlugin —— Android Library 构建说明

把本目录编译成 `AudioRecordPlugin.aar`，供 uni-app `nativeplugins/` 使用。

## 目录结构

```
android/
  build.gradle                  # library 构建脚本（工程根即 library）
  settings.gradle
  gradle.properties
  consumer-rules.pro            # 随 aar 带给宿主的防混淆规则
  proguard-rules.pro
  gradlew / gradlew.bat         # wrapper 启动脚本
  gradle/wrapper/
    gradle-wrapper.properties   # 指定 Gradle 8.2
    gradle-wrapper.jar          # Gradle wrapper（已就位）
  libs/
    README.md
    uniapp-v8-release.jar       # 离线 SDK 的 uniapp aar 抽出的 classes.jar（compileOnly）
  src/main/
    AndroidManifest.xml
    java/com/aj/audiorecord/
      AudioRecordModule.java
      AudioRecordService.java
      RecordStateManager.java
      RecordNotificationHelper.java
```

## 环境要求

- JDK 17（AGP 8.1 要求）
- Gradle 8.2（wrapper 已就位，`distributionUrl` 已指向腾讯云镜像，首次构建自动下载）
- AGP 8.1.4、compileSdk 34

> 若只能用 JDK 11 / AGP 7.4：把 `build.gradle` 里 `compileSdk`/`targetSdk` 改成 33、
> `JavaVersion.VERSION_17` 改成 `VERSION_11`、AGP 版本改成 `7.4.2`、
> `gradle-wrapper.properties` 的 gradle 版本改成 `7.6`。代码本身不依赖 API 34 专属符号。

## 依赖（compileOnly，均已就位，不打包进 aar）

- `libs/uniapp-v8-release.jar` —— 离线 SDK 的 `uniapp-v8-release.aar` 抽出的 `classes.jar`，
  含 `io.dcloud.feature.uniapp.*` 与父类 `com.taobao.weex.*`（提供 `UniModule/UniJSMethod/UniJSCallback`）。
  详见 `libs/README.md`。
- fastjson —— `build.gradle` 走 maven `com.alibaba:fastjson:1.2.83`（提供 `JSONObject`），无需本地文件。

`gradle-wrapper.jar` 已随仓库提供；换机后若缺失，用 Android Studio 打开 `android/` 或执行
`gradle wrapper --gradle-version 8.2` 重新生成。

## 构建

```bash
# Windows
cd android
.\gradlew.bat assembleRelease

# macOS / Linux
cd android
./gradlew assembleRelease
```

产物（文件名取自 settings.gradle 的 rootProject.name）：

```
android/build/outputs/aar/AudioRecordPlugin-release.aar
```

## 集成（离线 SDK + Android Studio，当前使用）

完整步骤见根目录 [README.md](../README.md) 的「二、集成到离线 SDK」。简版：

1. aar 改名 `AudioRecordPlugin.aar` → 宿主 `app/libs/`（已 `fileTree` 自动收）。
2. 宿主 `app/src/main/assets/dcloud_uniplugins.json` 注册模块
   （name=`AudioRecordPlugin`，class=`com.aj.audiorecord.AudioRecordModule`）。
3. 权限与 `<service>` 由插件 aar 的 Manifest 自动 merge，无需手改。
4. 把含 `record.vue` 的 uni-app 资源放进 `app/src/main/assets/apps/`，改 `dcloud_control.xml` 的 appid。
5. Android Studio `assembleDebug` 出 APK。

页面侧：`const audioPlugin = uni.requireNativePlugin('AudioRecordPlugin')`

> 本插件 aar **不自带** `dcloud_uniplugins.json`，注册以宿主工程的为准（单一来源，避免 assets 冲突）。

## 另一条路线：HBuilderX nativeplugins + 自定义基座（当前未使用）

把 aar 放进 `你的uniapp项目/nativeplugins/AudioRecordPlugin/android/AudioRecordPlugin.aar`，
并放上根目录的 `package.json`（描述 name/class），在 `manifest.json` 勾选插件、制作自定义调试基座。
此路线注册以 `package.json` 为准。

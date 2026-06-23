# AudioRecordPlugin

uni-app(Vue3)安卓原生插件：基于 **Android ForegroundService + MediaRecorder** 的**后台持续录音**。
纯 **Java** 实现，不用 Kotlin / UTS，不用第三方录音库，不用 `uni.getRecorderManager`。

- 点击“开始录音”后，切到其它 App 或 App 进入后台，录音继续。
- 录音中通知栏常驻“正在录音”。
- 结束录音返回文件路径 `filePath` 与时长 `duration`。
- 原生层维护状态机 `idle / recording / stopped`，App 回前台用 `getRecordState` 同步。

> 仅由用户主动点击启动，无暂停/继续、无波形、无后台自动启动、无无感录音。

---

## 目录结构

```
AudioRecordPlugin/
  README.md                       # 本文件（总说明）
  package.json                    # 插件描述（构建时拷进 nativeplugins/）
  pages/record/record.vue         # uni-app 页面示例
  nativeplugins/                  # ← 构建自动生成，HBuilderX 可直接使用
    AudioRecordPlugin/
      package.json
      android/AudioRecordPlugin.aar
  android/                        # Android Library 工程（出 aar）
    README.md                     # 构建说明
    build.gradle  settings.gradle  gradle.properties
    gradlew  gradlew.bat  gradle/wrapper/...   # Gradle wrapper（已配腾讯镜像）
    consumer-rules.pro  proguard-rules.pro
    libs/
      README.md
      uniapp-v8-release.jar       # 离线 SDK uniapp aar 抽出的 classes.jar（compileOnly）
    src/main/
      AndroidManifest.xml
      java/com/aj/audiorecord/
        AudioRecordModule.java        # 插件入口（startRecord/stopRecord/getRecordState）
        AudioRecordService.java       # 前台服务，持有 MediaRecorder
        RecordStateManager.java       # 单例状态机（状态/路径/时长）
        RecordNotificationHelper.java # 通知渠道 + “正在录音”通知
```

包名 `com.aj.audiorecord`，插件名（`requireNativePlugin` 用）`AudioRecordPlugin`。

---

## 原生方法 API

页面侧：`const audioPlugin = uni.requireNativePlugin('AudioRecordPlugin')`

### startRecord(options, callback)
入参（均可选）：`{ fileName, sampleRate=16000, bitRate=64000 }`，`fileName` 不传则用 `record_<时间戳>.m4a`。
- 成功：`{ success:true, status:"recording", message:"开始录音成功" }`
- 失败：`{ success:false, status:"idle"|"recording", message:"..." }`
  - 正在录音：`status:"recording", message:"当前正在录音"`
  - 缺麦克风权限：`message:"缺少录音权限，请开启麦克风权限"`
  - 缺通知权限(Android 13+)：`message:"缺少通知权限，请开启通知权限"`

### stopRecord(options, callback)
- 成功：`{ success:true, status:"stopped", filePath:"...", duration:<毫秒>, message:"录音结束" }`
- 失败（无录音）：`{ success:false, status:"idle", message:"当前没有正在进行的录音" }`

### getRecordState(options, callback)
- 返回：`{ success:true, status:"idle"|"recording"|"stopped", filePath:"", duration:<毫秒> }`
  - 录音中 `duration` 为实时时长，结束后为固定时长。

---

## 录音参数与文件位置

| 项 | 值 |
|---|---|
| AudioSource | `MIC` |
| OutputFormat | `MPEG_4` |
| AudioEncoder | `AAC` |
| 采样率 / 码率 | 默认 16000 / 64000（可传参覆盖） |
| 后缀 | `.m4a` |
| 保存目录 | `context.getExternalFilesDir("records")` |

示例路径：`/storage/emulated/0/Android/data/<包名>/files/records/record_<ts>.m4a`（应用专属目录，免存储权限，卸载即清）。

---

## 一、构建（产物直接是 HBuilderX 可用目录）

```powershell
cd android
.\gradlew.bat assembleRelease
```

`assembleRelease` 完成后会**自动**把 aar + 描述拷成 HBuilderX 标准插件目录：

```
nativeplugins/
  AudioRecordPlugin/
    package.json                  # 插件描述（id/name/class，integrateType=aar）
    android/
      AudioRecordPlugin.aar       # 干净 aar（Manifest 已含 service + 4 个权限）
```

依赖均为 `compileOnly`（只编译、不打包，运行时由宿主提供）：
- `libs/uniapp-v8-release.jar`（提供 `UniModule/UniJSMethod/UniJSCallback` 等，已就位）
- fastjson 走 maven `com.alibaba:fastjson:1.2.83`（提供 `JSONObject`）

详见 [android/README.md](android/README.md)。

---

## 二、在 HBuilderX 中使用（推荐）

1. 把 `nativeplugins/AudioRecordPlugin/` **整个目录**拷到你的 uni-app 项目根的 `nativeplugins/` 下：
   ```
   你的uniapp项目/nativeplugins/AudioRecordPlugin/   ← 直接拷过来
   ```
2. `manifest.json` → **App原生插件配置** → 选择本地插件 → 勾选 **AudioRecordPlugin**。
3. 菜单 **运行 → 制作自定义调试基座**（云端打包，权限/service 由 aar Manifest 自动合并）。
4. **运行 → 运行到手机或模拟器 → 选“自定义调试基座”** 运行，即可用
   `uni.requireNativePlugin('AudioRecordPlugin')` 调用。

> 普通标准基座不含本插件，必须用上面的“自定义调试基座”才能调到。

---

## 三、（可选）集成到离线 SDK + Android Studio

宿主工程示例：`HBuilder-HelloUniApp`（DCloud Android 离线 SDK）。

1. **放 aar**：把 `AudioRecordPlugin-release.aar` 改名 `AudioRecordPlugin.aar` 拷到宿主 `app/libs/`
   （宿主 `build.gradle` 已有 `implementation fileTree(include:['*.aar'], dir:'libs')`，自动收）。
2. **注册模块**：在宿主 `app/src/main/assets/dcloud_uniplugins.json` 写入：
   ```json
   {
     "nativePlugins": [
       { "plugins": [
         { "type": "module", "name": "AudioRecordPlugin",
           "class": "com.aj.audiorecord.AudioRecordModule" }
       ]}
     ]
   }
   ```
3. **权限 / service**：由插件 aar 的 `AndroidManifest.xml` 自动 merge 进宿主，无需手改。
4. **放页面资源**：HBuilderX 里把含 [pages/record/record.vue](pages/record/record.vue) 的 uni-app 工程
   「发行 → 生成本地打包App资源」，把得到的 `__UNI__XXXXXX` 目录放进宿主
   `app/src/main/assets/apps/`，并把 `app/src/main/assets/data/dcloud_control.xml` 的
   `appid` 改成该值。
5. **出包**：用 Android Studio `assembleDebug` 出 APK，安装到真机测试。

---

## 四、页面调用与权限

`record.vue` 要点：`onShow` 调 `getRecordState` 同步状态；开始前用 `plus.android.requestPermissions`
申请 `RECORD_AUDIO`（及 Android 13+ 的 `POST_NOTIFICATIONS`）。

> 分工：**插件只“检查”权限并在缺失时返回错误；权限“申请”在页面侧做。**

---

## 五、真机测试 checklist

1. 首次开始录音弹麦克风权限；允许后开始成功。
2. 通知栏显示“正在录音 / 安检助手正在录音”。
3. 切到其它 App / 回桌面，录音继续。
4. 回到 App（onShow）状态仍为 `recording`，时长在累计。
5. 点结束录音，返回 `filePath` + `duration`；文件真实存在且可播放。
6. 录音中再点开始 → “当前正在录音”；未录音点结束 → “当前没有正在进行的录音”。
7. 杀进程后服务随之结束（`START_NOT_STICKY` 不自动重启）；此时文件可能因未正常 `stop()` 而不完整。
8. 国产 ROM 省电策略可能杀前台服务，需引导用户允许后台运行 / 关闭电池优化。

---

## 六、常见问题（摘要）

- **为何不用 `getRecorderManager`**：它依附前台进程，App 退后台即被冻结，无法后台续录。
- **为何要前台服务 + 通知**：这是 Android 后台用麦克风的唯一合规方式，通知不可隐藏。
- **Android 13/14**：13+ 需通知权限；14+ 需 `foregroundServiceType="microphone"` 与
  `FOREGROUND_SERVICE_MICROPHONE` 权限（本插件 Manifest 已声明）。
- **上传后端**：用 stop 回调的 `filePath` 调 `uni.uploadFile` 即可。

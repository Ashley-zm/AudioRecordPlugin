# libs 目录说明

存放编译期依赖（`compileOnly`，**不打包进 aar**，运行时由宿主 App 提供）。

## 当前内容

| 文件 | 说明 |
|---|---|
| `uniapp-v8-release.jar` | 离线 SDK 的 `uniapp-v8-release.aar` 中抽出的 `classes.jar`，含 `io.dcloud.feature.uniapp.*`（`UniModule/UniJSMethod/UniJSCallback/UniSDKInstance`）及其父类 `com.taobao.weex.*`。 |

fastjson 不放这里：`build.gradle` 已用 maven `compileOnly 'com.alibaba:fastjson:1.2.83'` 提供 `JSONObject`。

## 为什么是 classes.jar 而不是 aar

本地 `.aar` 作为 `compileOnly` 在 AGP 8 下支持不稳；而 jar 在 `fileTree` 里始终可用。
既然只需编译期符号（不打包），直接用 aar 内的 `classes.jar` 最稳。

## 如何重新生成 uniapp-v8-release.jar

从离线 SDK（如 `UniPlugin-Hello-AS/app/libs/uniapp-v8-release.aar`）取 aar，解压取 `classes.jar`：

```powershell
# 把 aar 当 zip 解压，复制其中的 classes.jar 改名放到本目录
Expand-Archive uniapp-v8-release.aar -DestinationPath tmp -Force
Copy-Item tmp\classes.jar uniapp-v8-release.jar -Force
```

## 注意

- 这些依赖**绝不能**改成 `implementation`，否则与宿主 App 同名类冲突（`duplicate class`）。
- 升级离线 SDK 时，按上面的方法重新抽一次 `classes.jar` 覆盖即可。

# 这些规则会随 aar 带给宿主 App，确保打包混淆时本插件类不被删除/改名。
# DCloud 通过反射按类名加载 AudioRecordModule，因此必须 keep。

-keep class com.aj.audiorecord.** { *; }

# 保留 uni-app 原生插件注解
-keepattributes *Annotation*
-keep class io.dcloud.feature.uniapp.annotation.** { *; }

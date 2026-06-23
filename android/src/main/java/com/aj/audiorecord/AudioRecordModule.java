package com.aj.audiorecord;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import com.alibaba.fastjson.JSONObject;

import java.io.File;

import io.dcloud.feature.uniapp.annotation.UniJSMethod;
import io.dcloud.feature.uniapp.bridge.UniJSCallback;
import io.dcloud.feature.uniapp.common.UniModule;

/**
 * 录音原生插件模块。
 *
 * 通过 uni.requireNativePlugin('AudioRecordPlugin') 获取后调用，暴露三个方法：
 *   - startRecord(options, callback)
 *   - stopRecord(options, callback)
 *   - getRecordState(options, callback)
 *
 * 设计说明：
 * 1. 录音核心逻辑在 {@link AudioRecordService}（前台服务）中执行；本模块只做参数解析、
 *    权限检查、启停服务，以及把结果以统一 JSON 结构回调给 uni-app。
 * 2. 由于 start / stop 的真正结果在 Service 中产生，这里用静态字段保存 callback，
 *    待 Service 处理完成后通过 deliverStartResult / deliverStopResult 回传。
 * 3. 关于权限：本模块只“检查”权限并在缺失时返回错误；权限的“申请”由 uni-app 页面侧处理
 *    （见 record.vue 中 plus.android.requestPermissions 示例）。
 */
public class AudioRecordModule extends UniModule {

    /** 录音文件保存子目录：context.getExternalFilesDir("records") */
    private static final String RECORD_DIR = "records";

    /** 保存 startRecord 的回调，待 Service 启动录音后回调（一次性） */
    private static volatile UniJSCallback sStartCallback;
    /** 保存 stopRecord 的回调，待 Service 停止录音后回调（一次性） */
    private static volatile UniJSCallback sStopCallback;

    private static final Handler sMainHandler = new Handler(Looper.getMainLooper());

    /**
     * 开始录音。
     *
     * options 示例：{ "fileName": "record_xxx.m4a", "sampleRate": 16000, "bitRate": 64000 }
     * 成功回调：{ "success": true, "status": "recording", "message": "开始录音成功" }
     * 失败回调：{ "success": false, "status": "idle", "message": "失败原因" }
     */
    @UniJSMethod(uiThread = true)
    public void startRecord(JSONObject options, UniJSCallback callback) {
        Context context = getAppContext();
        if (context == null) {
            invoke(callback, buildResult(false, RecordStateManager.STATUS_IDLE, "上下文为空，无法录音"));
            return;
        }

        // 1. 状态校验：recording 状态下不允许再次开始
        String status = RecordStateManager.getInstance().getStatus();
        if (RecordStateManager.STATUS_RECORDING.equals(status)) {
            invoke(callback, buildResult(false, RecordStateManager.STATUS_RECORDING, "当前正在录音"));
            return;
        }

        // 2. 权限校验：RECORD_AUDIO（缺失则直接返回失败，不启动录音）
        if (!hasPermission(context, android.Manifest.permission.RECORD_AUDIO)) {
            invoke(callback, buildResult(false, RecordStateManager.STATUS_IDLE,
                    "缺少录音权限，请开启麦克风权限"));
            return;
        }

        // 3. 权限校验：Android 13（API 33）+ 需要 POST_NOTIFICATIONS（前台服务需展示通知）
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !hasPermission(context, "android.permission.POST_NOTIFICATIONS")) {
            invoke(callback, buildResult(false, RecordStateManager.STATUS_IDLE,
                    "缺少通知权限，请开启通知权限"));
            return;
        }

        // 4. 解析参数（带默认值与合法性兜底）
        int sampleRate = (options != null && options.containsKey("sampleRate"))
                ? options.getIntValue("sampleRate") : 16000;
        int bitRate = (options != null && options.containsKey("bitRate"))
                ? options.getIntValue("bitRate") : 64000;
        if (sampleRate <= 0) {
            sampleRate = 16000;
        }
        if (bitRate <= 0) {
            bitRate = 64000;
        }
        String fileName = options != null ? options.getString("fileName") : null;
        if (TextUtils.isEmpty(fileName)) {
            fileName = "record_" + System.currentTimeMillis() + ".m4a";
        }

        // 5. 构建输出文件路径：/Android/data/包名/files/records/xxx.m4a
        File dir = context.getExternalFilesDir(RECORD_DIR);
        if (dir == null) {
            invoke(callback, buildResult(false, RecordStateManager.STATUS_IDLE, "存储目录不可用"));
            return;
        }
        if (!dir.exists() && !dir.mkdirs()) {
            invoke(callback, buildResult(false, RecordStateManager.STATUS_IDLE, "创建录音目录失败"));
            return;
        }
        String filePath = new File(dir, fileName).getAbsolutePath();

        // 6. 预置状态为 recording（防止用户连续点击导致重复启动），保存回调等待 Service 结果
        RecordStateManager.getInstance().markRecording(filePath);
        sStartCallback = callback;

        // 7. 启动前台服务开始录音
        try {
            Intent intent = new Intent(context, AudioRecordService.class);
            intent.setAction(AudioRecordService.ACTION_START);
            intent.putExtra(AudioRecordService.EXTRA_FILE_PATH, filePath);
            intent.putExtra(AudioRecordService.EXTRA_SAMPLE_RATE, sampleRate);
            intent.putExtra(AudioRecordService.EXTRA_BIT_RATE, bitRate);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (Exception e) {
            // 启动失败：复位状态并立即回调失败
            RecordStateManager.getInstance().reset();
            sStartCallback = null;
            invoke(callback, buildResult(false, RecordStateManager.STATUS_IDLE,
                    "启动录音服务失败：" + e.getMessage()));
        }
    }

    /**
     * 结束录音。
     *
     * 成功回调：{ "success": true, "status": "stopped", "filePath": "...", "duration": 12345, "message": "录音结束" }
     * 失败回调：{ "success": false, "status": "idle", "message": "当前没有正在进行的录音" }
     */
    @UniJSMethod(uiThread = true)
    public void stopRecord(JSONObject options, UniJSCallback callback) {
        Context context = getAppContext();
        if (context == null) {
            invoke(callback, buildResult(false, RecordStateManager.STATUS_IDLE, "上下文为空"));
            return;
        }

        // 状态校验：非 recording 状态没有录音可停止
        String status = RecordStateManager.getInstance().getStatus();
        if (!RecordStateManager.STATUS_RECORDING.equals(status)) {
            invoke(callback, buildResult(false, RecordStateManager.STATUS_IDLE,
                    "当前没有正在进行的录音"));
            return;
        }

        // 保存回调，待 Service 停止录音后回传 filePath / duration
        sStopCallback = callback;
        try {
            Intent intent = new Intent(context, AudioRecordService.class);
            intent.setAction(AudioRecordService.ACTION_STOP);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (Exception e) {
            // 兜底：发送 stop 指令失败，直接复位状态并回调（仍带上已知的文件路径与时长）
            RecordStateManager.getInstance().markStopped();
            JSONObject result = buildResult(false, RecordStateManager.STATUS_STOPPED,
                    "停止录音失败：" + e.getMessage());
            result.put("filePath", RecordStateManager.getInstance().getFilePath());
            result.put("duration", RecordStateManager.getInstance().getDuration());
            sStopCallback = null;
            invoke(callback, result);
        }
    }

    /**
     * 获取当前录音状态，供 App 从后台返回前台后同步 UI。
     *
     * 返回：{ "success": true, "status": "idle|recording|stopped", "filePath": "...", "duration": 12345 }
     */
    @UniJSMethod(uiThread = true)
    public void getRecordState(JSONObject options, UniJSCallback callback) {
        RecordStateManager manager = RecordStateManager.getInstance();
        JSONObject result = new JSONObject();
        result.put("success", true);
        result.put("status", manager.getStatus());
        result.put("filePath", manager.getFilePath());
        result.put("duration", manager.getDuration());
        invoke(callback, result);
    }

    /* ============================ Service 回调入口 ============================ */

    /**
     * 由 {@link AudioRecordService} 调用，回传“开始录音”结果。
     */
    public static void deliverStartResult(boolean success, String status, String message) {
        UniJSCallback callback = sStartCallback;
        sStartCallback = null;
        if (callback == null) {
            return;
        }
        JSONObject result = new JSONObject();
        result.put("success", success);
        result.put("status", status);
        result.put("message", message);
        invokeOnMain(callback, result);
    }

    /**
     * 由 {@link AudioRecordService} 调用，回传“结束录音”结果。
     */
    public static void deliverStopResult(boolean success, String status,
                                         String filePath, long duration, String message) {
        UniJSCallback callback = sStopCallback;
        sStopCallback = null;
        if (callback == null) {
            return;
        }
        JSONObject result = new JSONObject();
        result.put("success", success);
        result.put("status", status);
        result.put("filePath", filePath == null ? "" : filePath);
        result.put("duration", duration);
        result.put("message", message);
        invokeOnMain(callback, result);
    }

    /* ============================ 工具方法 ============================ */

    /** 获取 ApplicationContext，避免持有 Activity 造成泄漏 */
    private Context getAppContext() {
        if (mUniSDKInstance == null || mUniSDKInstance.getContext() == null) {
            return null;
        }
        return mUniSDKInstance.getContext().getApplicationContext();
    }

    /** 检查运行时权限（仅做检查，不申请） */
    private boolean hasPermission(Context context, String permission) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return true;
        }
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    /** 构建统一的 JSON 返回结构 */
    private JSONObject buildResult(boolean success, String status, String message) {
        JSONObject result = new JSONObject();
        result.put("success", success);
        result.put("status", status);
        result.put("message", message);
        return result;
    }

    /** 同步回调（在当前 UI 线程，方法已声明 uiThread = true） */
    private void invoke(UniJSCallback callback, JSONObject result) {
        if (callback != null) {
            callback.invoke(result);
        }
    }

    /** 确保在主线程回调 JS（Service 回调可能不在主线程时使用） */
    private static void invokeOnMain(final UniJSCallback callback, final JSONObject result) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            callback.invoke(result);
        } else {
            sMainHandler.post(new Runnable() {
                @Override
                public void run() {
                    callback.invoke(result);
                }
            });
        }
    }
}

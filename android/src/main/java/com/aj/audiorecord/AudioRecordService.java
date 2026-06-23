package com.aj.audiorecord;

import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

/**
 * 录音前台服务。
 *
 * 职责：
 * 1. 以 ForegroundService 方式运行，保证 App 切到后台 / 切换到其它 App 后录音不中断。
 * 2. 收到 START action：先 startForeground 显示“正在录音”通知，再用 MediaRecorder 开始录音。
 * 3. 收到 STOP action：停止并释放 MediaRecorder，关闭通知并 stopSelf。
 * 4. onDestroy 兜底释放资源，避免泄漏。
 * 5. 录音结果通过 {@link AudioRecordModule#deliverStartResult} /
 *    {@link AudioRecordModule#deliverStopResult} 回传给 uni-app 的 callback。
 */
public class AudioRecordService extends Service {

    private static final String TAG = "AudioRecordService";

    public static final String ACTION_START = "com.aj.audiorecord.action.START";
    public static final String ACTION_STOP = "com.aj.audiorecord.action.STOP";

    public static final String EXTRA_FILE_PATH = "filePath";
    public static final String EXTRA_SAMPLE_RATE = "sampleRate";
    public static final String EXTRA_BIT_RATE = "bitRate";

    private MediaRecorder mRecorder;

    @Override
    public IBinder onBind(Intent intent) {
        // 不使用绑定方式
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || intent.getAction() == null) {
            // 系统异常重建等情况：不自动开始录音（杜绝无感录音），直接停止
            stopSelfSafely();
            return START_NOT_STICKY;
        }

        final String action = intent.getAction();
        if (ACTION_START.equals(action)) {
            String filePath = intent.getStringExtra(EXTRA_FILE_PATH);
            int sampleRate = intent.getIntExtra(EXTRA_SAMPLE_RATE, 16000);
            int bitRate = intent.getIntExtra(EXTRA_BIT_RATE, 64000);
            handleStart(filePath, sampleRate, bitRate);
        } else if (ACTION_STOP.equals(action)) {
            handleStop();
        }

        // START_NOT_STICKY：进程被杀后系统不自动重建服务，避免后台自动启动录音
        return START_NOT_STICKY;
    }

    /**
     * 开始录音：先进入前台显示通知，再初始化并启动 MediaRecorder。
     */
    private void handleStart(String filePath, int sampleRate, int bitRate) {
        // 1. 先进入前台（必须在 onStartCommand 后 5 秒内调用 startForeground，否则 ANR / 崩溃）
        try {
            RecordNotificationHelper.createChannel(this);
            startForegroundCompat();
        } catch (Exception e) {
            Log.e(TAG, "startForeground failed", e);
            releaseRecorder();
            RecordStateManager.getInstance().reset();
            AudioRecordModule.deliverStartResult(
                    false, RecordStateManager.STATUS_IDLE, "前台服务启动失败：" + e.getMessage());
            stopSelfSafely();
            return;
        }

        // 2. 初始化并启动 MediaRecorder
        try {
            // Android 12（API 31）+ 推荐使用带 Context 的构造方法
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                mRecorder = new MediaRecorder(this);
            } else {
                mRecorder = new MediaRecorder();
            }
            mRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            mRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            mRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            mRecorder.setAudioSamplingRate(sampleRate);
            mRecorder.setAudioEncodingBitRate(bitRate);
            mRecorder.setOutputFile(filePath);
            mRecorder.prepare();
            mRecorder.start();

            // 录音真正启动成功，确认状态与文件路径
            RecordStateManager.getInstance().setStatus(RecordStateManager.STATUS_RECORDING);
            RecordStateManager.getInstance().setFilePath(filePath);

            AudioRecordModule.deliverStartResult(
                    true, RecordStateManager.STATUS_RECORDING, "开始录音成功");
        } catch (Exception e) {
            Log.e(TAG, "start record failed", e);
            // MediaRecorder 初始化 / 启动失败：释放资源、复位状态、退出前台并停止服务
            releaseRecorder();
            RecordStateManager.getInstance().reset();
            stopForegroundCompat();
            AudioRecordModule.deliverStartResult(
                    false, RecordStateManager.STATUS_IDLE, "录音启动失败：" + e.getMessage());
            stopSelfSafely();
        }
    }

    /**
     * 结束录音：停止并释放 MediaRecorder，计算时长，关闭通知并停止服务。
     */
    private void handleStop() {
        boolean success = false;
        String message;
        try {
            if (mRecorder != null) {
                mRecorder.stop();
                success = true;
                message = "录音结束";
            } else {
                message = "录音器不存在，可能未在录音";
            }
        } catch (Exception e) {
            // stop 异常（例如录音时长过短）：仍按结束处理，但返回提示信息
            Log.e(TAG, "stop record failed", e);
            message = "录音结束异常：" + e.getMessage();
        } finally {
            // 无论是否异常，都必须释放 MediaRecorder，避免资源泄漏
            releaseRecorder();
        }

        // 计算时长、读取文件路径
        RecordStateManager.getInstance().markStopped();
        long duration = RecordStateManager.getInstance().getDuration();
        String filePath = RecordStateManager.getInstance().getFilePath();

        // 关闭通知 + 停止服务
        stopForegroundCompat();
        stopSelfSafely();

        AudioRecordModule.deliverStopResult(
                success, RecordStateManager.STATUS_STOPPED, filePath, duration, message);
    }

    /** 进入前台（兼容不同 Android 版本，Android 10+ 指定 microphone 类型） */
    private void startForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                    RecordNotificationHelper.NOTIFICATION_ID,
                    RecordNotificationHelper.buildNotification(this),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } else {
            startForeground(
                    RecordNotificationHelper.NOTIFICATION_ID,
                    RecordNotificationHelper.buildNotification(this));
        }
    }

    /** 退出前台并移除通知（兼容不同 Android 版本） */
    private void stopForegroundCompat() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(Service.STOP_FOREGROUND_REMOVE);
            } else {
                stopForeground(true);
            }
        } catch (Exception e) {
            Log.e(TAG, "stopForeground failed", e);
        }
    }

    private void stopSelfSafely() {
        try {
            stopSelf();
        } catch (Exception e) {
            Log.e(TAG, "stopSelf failed", e);
        }
    }

    /**
     * 释放 MediaRecorder 并置空，避免资源泄漏。
     */
    private void releaseRecorder() {
        if (mRecorder != null) {
            try {
                mRecorder.reset();
            } catch (Exception e) {
                Log.e(TAG, "recorder reset failed", e);
            }
            try {
                mRecorder.release();
            } catch (Exception e) {
                Log.e(TAG, "recorder release failed", e);
            }
            mRecorder = null;
        }
    }

    /**
     * 服务销毁兜底：释放 MediaRecorder。
     * 若被系统强制销毁但状态仍是 recording，则纠正为 stopped，避免状态卡死。
     */
    @Override
    public void onDestroy() {
        releaseRecorder();
        if (RecordStateManager.STATUS_RECORDING.equals(
                RecordStateManager.getInstance().getStatus())) {
            RecordStateManager.getInstance().markStopped();
        }
        super.onDestroy();
    }
}

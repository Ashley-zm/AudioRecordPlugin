package com.aj.audiorecord;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * 前台服务通知辅助类。
 *
 * 职责：
 * 1. 创建 NotificationChannel（兼容 Android 8.0 / API 26 及以上）。
 * 2. 构建“正在录音”前台通知。
 * 3. 点击通知栏可以回到 App。
 */
public class RecordNotificationHelper {

    /** 通知渠道 ID */
    public static final String CHANNEL_ID = "audio_record_channel";
    /** 通知渠道名称 */
    private static final String CHANNEL_NAME = "录音服务";
    /** 前台通知 ID（必须为非 0 的固定值） */
    public static final int NOTIFICATION_ID = 10086;

    /** 通知标题 */
    private static final String TITLE = "正在录音";
    /** 通知内容 */
    private static final String CONTENT = "安检助手正在录音";

    /**
     * 创建通知渠道。
     * Android 8.0（API 26）及以上必须创建渠道，否则前台通知无法显示、startForeground 会报错。
     */
    public static void createChannel(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager == null) {
                return;
            }
            NotificationChannel channel = manager.getNotificationChannel(CHANNEL_ID);
            if (channel == null) {
                // IMPORTANCE_LOW：不发声、不弹横幅，但会常驻状态栏，符合录音常驻通知场景
                channel = new NotificationChannel(
                        CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW);
                channel.setDescription("录音进行中的常驻通知");
                channel.setShowBadge(false);
                manager.createNotificationChannel(channel);
            }
        }
    }

    /**
     * 构建“正在录音”前台通知。点击后通过启动 Activity 回到 App。
     */
    public static Notification buildNotification(Context context) {
        // 点击通知回到 App（拉起应用的启动 Activity）
        Intent launchIntent =
                context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        if (launchIntent != null) {
            launchIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        }

        // Android 12（API 31）+ 创建 PendingIntent 必须显式指定可变性
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent contentIntent = PendingIntent.getActivity(
                context, 0, launchIntent == null ? new Intent() : launchIntent, flags);

        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder = new Notification.Builder(context, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(context);
        }

        // 小图标：优先使用 App 自身图标，取不到时退回系统内置麦克风图标
        int iconRes = context.getApplicationInfo().icon;
        if (iconRes == 0) {
            iconRes = android.R.drawable.ic_btn_speak_now;
        }

        builder.setContentTitle(TITLE)
                .setContentText(CONTENT)
                .setSmallIcon(iconRes)
                .setOngoing(true)               // 常驻，用户无法手动划掉
                .setWhen(System.currentTimeMillis())
                .setContentIntent(contentIntent);

        return builder.build();
    }
}

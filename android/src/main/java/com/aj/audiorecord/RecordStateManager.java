package com.aj.audiorecord;

/**
 * 录音状态管理器（单例）。
 *
 * 职责：
 * 1. 维护当前录音状态（idle / recording / stopped）。
 * 2. 保存当前录音文件路径 filePath。
 * 3. 保存录音开始时间 startTime，并计算录音时长 duration。
 * 4. 让 {@link AudioRecordModule} 与 {@link AudioRecordService} 共享同一份状态。
 *
 * 所有读写方法均使用 synchronized，保证跨线程访问安全。
 * 注意：状态保存在内存中，进程被杀死后会自动回到 idle（这是期望行为，避免无感续录）。
 */
public class RecordStateManager {

    /** 未录音 */
    public static final String STATUS_IDLE = "idle";
    /** 录音中 */
    public static final String STATUS_RECORDING = "recording";
    /** 录音已结束 */
    public static final String STATUS_STOPPED = "stopped";

    private static volatile RecordStateManager instance;

    private String status = STATUS_IDLE;
    private String filePath = "";
    private long startTime = 0L;
    private long duration = 0L;

    private RecordStateManager() {
    }

    /** 获取单例（双重检查锁） */
    public static RecordStateManager getInstance() {
        if (instance == null) {
            synchronized (RecordStateManager.class) {
                if (instance == null) {
                    instance = new RecordStateManager();
                }
            }
        }
        return instance;
    }

    /** 获取当前状态 */
    public synchronized String getStatus() {
        return status;
    }

    /** 设置当前状态 */
    public synchronized void setStatus(String status) {
        this.status = status;
    }

    /** 获取当前录音文件路径（无则返回空字符串） */
    public synchronized String getFilePath() {
        return filePath == null ? "" : filePath;
    }

    /** 设置当前录音文件路径 */
    public synchronized void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    /** 获取录音开始时间（毫秒时间戳） */
    public synchronized long getStartTime() {
        return startTime;
    }

    /**
     * 获取录音时长（毫秒）。
     * - 录音中：返回 当前时间 - 开始时间（实时时长）。
     * - 其它状态：返回结束时已固定的时长。
     */
    public synchronized long getDuration() {
        if (STATUS_RECORDING.equals(status) && startTime > 0) {
            return System.currentTimeMillis() - startTime;
        }
        return duration;
    }

    /**
     * 标记为“录音中”，记录文件路径与开始时间，并清零时长。
     */
    public synchronized void markRecording(String filePath) {
        this.status = STATUS_RECORDING;
        this.filePath = filePath;
        this.startTime = System.currentTimeMillis();
        this.duration = 0L;
    }

    /**
     * 标记为“已结束”，计算并固定录音时长。
     */
    public synchronized void markStopped() {
        if (startTime > 0) {
            this.duration = System.currentTimeMillis() - startTime;
        }
        this.status = STATUS_STOPPED;
    }

    /**
     * 重置为初始（idle）状态，清空所有数据。
     */
    public synchronized void reset() {
        this.status = STATUS_IDLE;
        this.filePath = "";
        this.startTime = 0L;
        this.duration = 0L;
    }
}

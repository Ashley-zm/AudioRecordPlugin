<template>
  <view class="container">
    <!-- 当前状态 -->
    <view class="status-card">
      <text class="label">当前状态</text>
      <text class="status" :class="statusClass">{{ statusText }}</text>
    </view>

    <!-- 录音时长 -->
    <view class="info" v-if="duration > 0">
      <text class="info-text">录音时长：{{ formatDuration(duration) }}</text>
    </view>

    <!-- 录音文件路径 -->
    <view class="info" v-if="filePath">
      <text class="info-label">录音文件：</text>
      <text class="file-path" selectable>{{ filePath }}</text>
    </view>

    <!-- 操作按钮 -->
    <view class="btn-group">
      <button
        class="btn start"
        :disabled="status === 'recording'"
        @click="onStart"
      >开始录音</button>

      <button
        class="btn stop"
        :disabled="status !== 'recording'"
        @click="onStop"
      >结束录音</button>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onShow } from '@dcloudio/uni-app'

// 获取原生插件实例（插件名称必须与 dcloud_uniplugins.json 中的 name 一致）
const audioPlugin = uni.requireNativePlugin('AudioRecordPlugin')

const status = ref('idle')   // idle | recording | stopped
const filePath = ref('')
const duration = ref(0)

const statusText = computed(() => {
  switch (status.value) {
    case 'recording': return '录音中'
    case 'stopped': return '已结束'
    default: return '未录音'
  }
})

const statusClass = computed(() => ({
  recording: status.value === 'recording',
  stopped: status.value === 'stopped'
}))

// 页面显示时（含从后台返回前台）调用 getRecordState 同步原生录音状态
onShow(() => {
  syncState()
})

/** 从原生层同步当前录音状态 */
function syncState() {
  if (!audioPlugin) return
  audioPlugin.getRecordState({}, (res) => {
    if (res && res.success) {
      status.value = res.status || 'idle'
      filePath.value = res.filePath || ''
      duration.value = res.duration || 0
    }
  })
}

/**
 * Android 运行时权限申请。
 * 说明：权限的「申请」在页面侧处理；原生插件只负责「检查」并在缺失时返回错误。
 */
function requestAndroidPermissions() {
  return new Promise((resolve) => {
    // #ifdef APP-PLUS
    if (uni.getSystemInfoSync().platform !== 'android') {
      resolve(true)
      return
    }
    const permissions = ['android.permission.RECORD_AUDIO']
    // Android 13（API 33）+ 需要通知权限
    const osVer = parseInt(plus.os.version) || 0
    if (osVer >= 13) {
      permissions.push('android.permission.POST_NOTIFICATIONS')
    }
    plus.android.requestPermissions(
      permissions,
      (e) => {
        // 只要 RECORD_AUDIO 被授予即可继续；通知权限若缺失，插件会再次提示
        const grantedRecord = e.granted.indexOf('android.permission.RECORD_AUDIO') >= 0
        resolve(grantedRecord)
      },
      () => resolve(false)
    )
    // #endif
    // #ifndef APP-PLUS
    resolve(true)
    // #endif
  })
}

/** 开始录音 */
async function onStart() {
  if (!audioPlugin) {
    uni.showToast({ title: '原生插件未加载（请使用自定义基座）', icon: 'none' })
    return
  }
  const ok = await requestAndroidPermissions()
  if (!ok) {
    uni.showModal({
      title: '提示',
      content: '请在系统设置中开启麦克风 / 通知权限后重试',
      showCancel: false
    })
    return
  }
  audioPlugin.startRecord(
    {
      fileName: `record_${Date.now()}.m4a`,
      sampleRate: 16000,
      bitRate: 64000
    },
    (res) => {
      if (res && res.success) {
        status.value = res.status
        filePath.value = ''
        duration.value = 0
        uni.showToast({ title: res.message || '开始录音', icon: 'none' })
      } else {
        uni.showToast({ title: (res && res.message) || '开始录音失败', icon: 'none' })
        // 失败后同步一次真实状态，避免 UI 与原生层不一致
        syncState()
      }
    }
  )
}

/** 结束录音 */
function onStop() {
  if (!audioPlugin) return
  audioPlugin.stopRecord({}, (res) => {
    if (res && res.success) {
      status.value = res.status
      filePath.value = res.filePath || ''
      duration.value = res.duration || 0
      uni.showToast({ title: res.message || '录音结束', icon: 'none' })
    } else {
      uni.showToast({ title: (res && res.message) || '结束录音失败', icon: 'none' })
      syncState()
    }
  })
}

/** 毫秒 -> mm:ss */
function formatDuration(ms) {
  const totalSec = Math.floor(ms / 1000)
  const m = String(Math.floor(totalSec / 60)).padStart(2, '0')
  const s = String(totalSec % 60).padStart(2, '0')
  return `${m}:${s}`
}
</script>

<style>
.container {
  padding: 40rpx;
}

.status-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 60rpx 0;
  background-color: #f5f6fa;
  border-radius: 20rpx;
  margin-bottom: 40rpx;
}

.label {
  font-size: 28rpx;
  color: #888;
  margin-bottom: 16rpx;
}

.status {
  font-size: 56rpx;
  font-weight: bold;
  color: #333;
}

.status.recording {
  color: #e74c3c;
}

.status.stopped {
  color: #27ae60;
}

.info {
  margin-bottom: 24rpx;
}

.info-text {
  font-size: 30rpx;
  color: #333;
}

.info-label {
  font-size: 28rpx;
  color: #888;
}

.file-path {
  font-size: 26rpx;
  color: #3498db;
  word-break: break-all;
}

.btn-group {
  margin-top: 60rpx;
}

.btn {
  margin-bottom: 30rpx;
  color: #fff;
  border-radius: 12rpx;
}

.btn.start {
  background-color: #e74c3c;
}

.btn.stop {
  background-color: #34495e;
}

.btn[disabled] {
  background-color: #ccc;
  color: #fff;
}
</style>

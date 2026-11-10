package com.focus.tomato.core

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.focus.tomato.domain.model.Phase

/**
 * 提示音与振动播放器。
 *
 * 为什么用 MediaPlayer 而不是 SoundPool：提示音每次只播一次、不同 soundId 对应不同资源，
 * MediaPlayer 每次新建并在完成/出错时立刻 release，不存在「播放器复用冲突」，也不会泄漏。
 * 音频属性用 USAGE_ALARM：番茄钟提示属于闹钟类提醒，静音媒体音量时也应该能听到。
 * 资源缺失（例如 R8 裁剪或资源未打包）或加载失败时退化为 ToneGenerator 系统提示音，
 * 任何情况下都不允许把异常抛到计时主流程。
 */
class SoundPlayer(context: Context) {

    private val appContext: Context = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var mediaPlayer: MediaPlayer? = null
    private var toneGenerator: ToneGenerator? = null

    private val stopToneRunnable = Runnable { releaseToneGenerator() }

    /** 播放指定 id 的提示音；失败时静默降级，不抛异常。 */
    fun play(soundId: String) {
        mainHandler.removeCallbacks(stopToneRunnable)
        releaseMediaPlayer()
        releaseToneGenerator()
        val resId = resolveRawResource(soundId)
        if (resId == 0) {
            playFallbackTone()
            return
        }
        try {
            val player = MediaPlayer()
            mediaPlayer = player
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            appContext.resources.openRawResourceFd(resId).use { descriptor ->
                player.setDataSource(descriptor.fileDescriptor, descriptor.startOffset, descriptor.length)
            }
            player.setOnPreparedListener { prepared -> prepared.start() }
            player.setOnCompletionListener { releaseMediaPlayer() }
            player.setOnErrorListener { _, _, _ ->
                releaseMediaPlayer()
                playFallbackTone()
                true
            }
            player.prepareAsync()
        } catch (t: Throwable) {
            Log.w(TAG, "提示音资源加载失败，改用系统提示音", t)
            releaseMediaPlayer()
            playFallbackTone()
        }
    }

    /**
     * 按阶段结束类型振动：专注结束用更明显的长节奏，休息结束用短节奏提醒回到工作。
     * 是否调用由调用方根据用户设置决定。
     */
    fun vibrate(phase: Phase) {
        try {
            val vibrator = vibratorOrNull() ?: return
            if (!vibrator.hasVibrator()) return
            val pattern = if (phase == Phase.FOCUS) {
                longArrayOf(0L, 420L, 160L, 420L)
            } else {
                longArrayOf(0L, 160L, 120L, 160L)
            }
            vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
        } catch (t: Throwable) {
            // 部分设备 / 权限受限时静默失败，不能影响计时。
            Log.w(TAG, "振动播放失败", t)
        }
    }

    /** 释放所有播放器资源（当前为 App 生命周期对象，保留给测试/异常清理使用）。 */
    fun release() {
        mainHandler.removeCallbacks(stopToneRunnable)
        releaseMediaPlayer()
        releaseToneGenerator()
    }

    private fun resolveRawResource(soundId: String): Int {
        val safeId = soundId.trim().lowercase()
        if (safeId.isEmpty() || !safeId.matches(SAFE_RESOURCE_NAME)) return 0
        return try {
            appContext.resources.getIdentifier(safeId, "raw", appContext.packageName)
        } catch (t: Throwable) {
            Log.w(TAG, "解析提示音资源失败: $safeId", t)
            0
        }
    }

    private fun playFallbackTone() {
        try {
            val generator = toneGenerator ?: ToneGenerator(AudioManager.STREAM_ALARM, TONE_VOLUME).also {
                toneGenerator = it
            }
            generator.startTone(ToneGenerator.TONE_PROP_BEEP2, TONE_DURATION_MS)
            mainHandler.postDelayed(stopToneRunnable, TONE_DURATION_MS + 200L)
        } catch (t: Throwable) {
            Log.w(TAG, "系统兜底提示音播放失败", t)
            releaseToneGenerator()
        }
    }

    private fun releaseMediaPlayer() {
        val player = mediaPlayer ?: return
        mediaPlayer = null
        try {
            player.reset()
        } catch (_: Throwable) {
            // 已 release / 状态机异常时忽略。
        }
        try {
            player.release()
        } catch (t: Throwable) {
            Log.w(TAG, "释放 MediaPlayer 失败", t)
        }
    }

    private fun releaseToneGenerator() {
        val generator = toneGenerator ?: return
        toneGenerator = null
        try {
            generator.stopTone()
        } catch (_: Throwable) {
            // 忽略：可能已经停止。
        }
        try {
            generator.release()
        } catch (t: Throwable) {
            Log.w(TAG, "释放 ToneGenerator 失败", t)
        }
    }

    private fun vibratorOrNull(): Vibrator? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = appContext.getSystemService(VibratorManager::class.java) ?: return null
            return manager.defaultVibrator
        }
        @Suppress("DEPRECATION")
        return appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private companion object {
        const val TAG = "SoundPlayer"
        const val TONE_VOLUME = 90
        const val TONE_DURATION_MS = 500
        val SAFE_RESOURCE_NAME = Regex("[a-z0-9_]+")
    }
}
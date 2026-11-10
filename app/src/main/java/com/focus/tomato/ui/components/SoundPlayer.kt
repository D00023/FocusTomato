package com.focus.tomato.ui.components

import android.content.Context
import android.media.MediaPlayer
import android.media.RingtoneManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * 提示音试听播放器。
 *
 * 优先播放 res/raw/<soundId>（由 assets owner 提供），资源缺失时回退系统通知铃声，
 * 保证「试听」永远不会静默失败或崩溃。
 */
class SoundPlayer(private val context: Context) {

    private var player: MediaPlayer? = null

    fun play(soundId: String) {
        stop()
        val resId = runCatching {
            context.resources.getIdentifier(soundId, "raw", context.packageName)
        }.getOrDefault(0)
        if (resId != 0) {
            val started = runCatching {
                val mediaPlayer = MediaPlayer.create(context, resId) ?: return@runCatching false
                player = mediaPlayer
                mediaPlayer.setOnCompletionListener { finished ->
                    runCatching { finished.release() }
                    if (player === finished) player = null
                }
                mediaPlayer.start()
                true
            }.getOrDefault(false)
            if (started) return
        }
        playSystemFallback()
    }

    fun playSystemFallback() {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) ?: return
            RingtoneManager.getRingtone(context.applicationContext, uri)?.play()
        }
    }

    fun stop() {
        runCatching { player?.release() }
        player = null
    }
}

/** 在 composable 中安全地获取并在离开时释放的 [SoundPlayer]。 */
@Composable
fun rememberSoundPlayer(): SoundPlayer {
    val context = LocalContext.current.applicationContext
    val player = remember(context) { SoundPlayer(context) }
    DisposableEffect(player) {
        onDispose { player.stop() }
    }
    return player
}

/** 提示音中文名（soundId → 文案资源）。 */
fun soundLabelRes(soundId: String): Int = when (soundId) {
    "bell" -> com.focus.tomato.R.string.ui_settings_sound_bell
    "chime" -> com.focus.tomato.R.string.ui_settings_sound_chime
    "wood" -> com.focus.tomato.R.string.ui_settings_sound_wood
    "digital" -> com.focus.tomato.R.string.ui_settings_sound_digital
    else -> com.focus.tomato.R.string.ui_settings_sound_bell
}
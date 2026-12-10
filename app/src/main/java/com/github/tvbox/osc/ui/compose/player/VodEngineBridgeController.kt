package com.github.tvbox.osc.ui.compose.player

import android.content.Context
import android.view.MotionEvent
import xyz.doikki.videoplayer.controller.GestureVideoController
import xyz.doikki.videoplayer.player.VideoView

internal fun VodEngineBridgeController.Callbacks.engineProgress(duration: Long, position: Long, buffered: Int) {
    onProgressChanged(duration.coerceAtLeast(0L), position.coerceAtLeast(0L), buffered)
}

/**
 * Headless dkplayer VideoController bridge for PlayActivity.
 * Inflates NO legacy XML control layout; forwards engine play-state, progress ticks, and tap gestures
 * directly to the pure-gradient Compose VodPlayerOverlay.
 */
class VodEngineBridgeController(context: Context) : GestureVideoController(context) {

    interface Callbacks {
        fun onPlayStateChanged(playState: Int)
        fun onProgressChanged(durationMs: Long, positionMs: Long, bufferedPercent: Int)
        fun onSingleTap()
    }

    var callbacks: Callbacks? = null

    private var lastPlayState: Int = VideoView.STATE_IDLE

    override fun getLayoutId(): Int = 0

    override fun onPlayStateChanged(playState: Int) {
        lastPlayState = playState
        super.onPlayStateChanged(playState)
        if (playState == VideoView.STATE_PLAYING) {
            startProgress()
        }
        callbacks?.onPlayStateChanged(playState)
    }

    override fun onProgress(duration: Long, position: Long) {
        val buffered = runCatching { mControlWrapper?.bufferedPercentage ?: 0 }.getOrDefault(0)
        callbacks?.engineProgress(duration, position, buffered)
    }

    override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
        callbacks?.onSingleTap()
        return true
    }

    fun isPlaybackActive(): Boolean =
        lastPlayState != VideoView.STATE_IDLE &&
            lastPlayState != VideoView.STATE_ERROR &&
            lastPlayState != VideoView.STATE_PREPARING &&
            lastPlayState != VideoView.STATE_PLAYBACK_COMPLETED
}

package com.github.tvbox.osc.ui.compose.player

import android.content.Context
import android.view.MotionEvent
import kotlin.math.abs
import xyz.doikki.videoplayer.controller.GestureVideoController

/**
 * Headless dkplayer VideoController bridge for LivePlayActivity.
 * Inflates NO legacy XML control layout; forwards playback state, taps, long-presses, and horizontal
 * line-switch flings to LivePlayActivity.
 */
class LiveEngineBridgeController(context: Context) : GestureVideoController(context) {

    interface Callbacks {
        fun onPlayStateChanged(playState: Int)
        fun onSingleTap()
        fun onLongPress()
        fun onSwitchSource(direction: Int)
    }

    var callbacks: Callbacks? = null

    override fun getLayoutId(): Int = 0

    override fun onPlayStateChanged(playState: Int) {
        super.onPlayStateChanged(playState)
        callbacks?.onPlayStateChanged(playState)
    }

    override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
        callbacks?.onSingleTap()
        return true
    }

    override fun onLongPress(e: MotionEvent) {
        callbacks?.onLongPress()
        super.onLongPress(e)
    }

    override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
        if (e1 != null && abs(velocityX) > 10f) {
            val dx = e2.x - e1.x
            if (dx < -100f) {
                callbacks?.onSwitchSource(-1)
                return true
            } else if (dx > 100f) {
                callbacks?.onSwitchSource(1)
                return true
            }
        }
        return false
    }
}

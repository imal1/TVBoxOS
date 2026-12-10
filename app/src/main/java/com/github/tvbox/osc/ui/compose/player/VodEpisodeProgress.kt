package com.github.tvbox.osc.ui.compose.player

import java.util.function.LongConsumer
import xyz.doikki.videoplayer.player.ProgressManager

/** Bound to one engine after the previous engine has released and saved its position. */
class VodEpisodeProgress(
    private var position: Long,
    private val skipStartMs: Long,
    private var replay: Boolean,
    private val write: LongConsumer,
) : ProgressManager() {
    override fun saveProgress(url: String?, progress: Long) {
        position = progress
        write.accept(progress)
    }

    override fun getSavedProgress(url: String?): Long {
        if (replay) {
            replay = false
            saveProgress(url, 0L)
            return 0L
        }
        return maxOf(skipStartMs, position)
    }
}

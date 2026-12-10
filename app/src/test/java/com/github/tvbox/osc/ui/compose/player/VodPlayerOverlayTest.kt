package com.github.tvbox.osc.ui.compose.player

import org.junit.Assert.assertEquals
import org.junit.Test

class VodPlayerOverlayTest {
    @Test
    fun hostAcceptsTheSelectedLineAndEpisodeAndBothSkipDecrements() {
        val actions = VodPlayerOverlayHost.Actions::class.java
        assertEquals(Void.TYPE, actions.getMethod("onSelectEpisode", String::class.java, Int::class.javaPrimitiveType).returnType)
        assertEquals(Void.TYPE, actions.getMethod("onDecreaseSkipStart").returnType)
        assertEquals(Void.TYPE, actions.getMethod("onDecreaseSkipEnd").returnType)
    }
}

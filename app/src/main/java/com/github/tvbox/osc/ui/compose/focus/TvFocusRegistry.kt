package com.github.tvbox.osc.ui.compose.focus

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged

/**
 * Composition-scoped holder for FocusRequesters.
 * Every requester is bound only while its target composable is mounted and unbound on dispose.
 * Propagates the real boolean result of FocusRequester.requestFocus() and tracks live focused key.
 */
class TvFocusRegistry {
    private val requesters = LinkedHashMap<String, FocusRequester>()
    var focusedKey: String? = null
        private set

    fun register(key: String, requester: FocusRequester) {
        requesters[key] = requester
    }

    fun unregister(key: String, requester: FocusRequester) {
        if (requesters[key] === requester) {
            requesters.remove(key)
        }
        if (focusedKey == key) {
            focusedKey = null
        }
    }

    fun onFocusStateChanged(key: String, isFocused: Boolean) {
        if (isFocused) {
            focusedKey = key
        } else if (focusedKey == key) {
            focusedKey = null
        }
    }

    fun isFocused(key: String): Boolean = focusedKey == key

    fun requestFocus(key: String): Boolean {
        val requester = requesters[key] ?: return false
        return runCatching {
            requester.requestFocus()
        }.getOrDefault(false)
    }

    fun hasTarget(key: String): Boolean = requesters.containsKey(key)
}

@Composable
fun rememberTvFocusRegistry(): TvFocusRegistry = remember { TvFocusRegistry() }

@Composable
fun Modifier.tvFocusTarget(
    key: String,
    registry: TvFocusRegistry,
    onFocused: (() -> Unit)? = null,
): Modifier {
    val requester = remember(key) { FocusRequester() }
    DisposableEffect(registry, key, requester) {
        registry.register(key, requester)
        onDispose {
            registry.unregister(key, requester)
        }
    }
    return this
        .focusRequester(requester)
        .onFocusChanged { state ->
            registry.onFocusStateChanged(key, state.isFocused)
            if (state.isFocused) {
                onFocused?.invoke()
            }
        }
}

internal fun Modifier.onDirectionKeyDown(onDirection: () -> Unit): Modifier = onPreviewKeyEvent { event ->
    if (event.type == KeyEventType.KeyDown) {
        when (event.nativeKeyEvent.keyCode) {
            AndroidKeyEvent.KEYCODE_DPAD_UP, AndroidKeyEvent.KEYCODE_DPAD_DOWN,
            AndroidKeyEvent.KEYCODE_DPAD_LEFT, AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> onDirection()
        }
    }
    false
}

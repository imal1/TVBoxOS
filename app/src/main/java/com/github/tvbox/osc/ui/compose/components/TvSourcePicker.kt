package com.github.tvbox.osc.ui.compose.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.github.tvbox.osc.data.RoomAccess
import com.github.tvbox.osc.ui.compose.data.TvWave2Repository
import com.github.tvbox.osc.ui.compose.focus.TvFocusRegistry
import com.github.tvbox.osc.ui.compose.focus.tvFocusTarget
import com.github.tvbox.osc.ui.compose.settings.SettingChoice
import com.github.tvbox.osc.ui.compose.theme.TvTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal const val TopBarSourceFocusKey = "topbar_source"

private object BelowSourceButton : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val left = (anchorBounds.right - popupContentSize.width).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        return IntOffset(left, anchorBounds.bottom)
    }
}

@Composable
internal fun TvSourcePicker(
    sourceKey: String,
    sourceName: String?,
    onSourceChanged: () -> Unit,
    focusRegistry: TvFocusRegistry,
    onFocused: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var choices by remember { mutableStateOf(emptyList<SettingChoice<String>>()) }
    var restoreTrigger by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    fun closeMenu() {
        choices = emptyList()
        restoreTrigger = true
    }
    LaunchedEffect(restoreTrigger) {
        if (restoreTrigger) {
            withFrameNanos { }
            focusRegistry.requestFocus(TopBarSourceFocusKey)
            restoreTrigger = false
        }
    }

    Box {
        TvFocusButton(
            text = sourceName ?: "数据源",
            trailingLabel = "▾",
            fontSize = TvTokens.Type.Source,
            enabled = sourceKey.isNotBlank(),
            onClick = { choices = TvWave2Repository.homeSourceChoices() },
            modifier = Modifier.widthIn(max = 144.dp).tvFocusTarget(TopBarSourceFocusKey, focusRegistry, onFocused),
        )
        if (choices.isNotEmpty()) {
            val initialKey = choices.firstOrNull { it.value == sourceKey }?.value ?: choices.first().value
            val initialFocus = remember { FocusRequester() }
            Popup(
                popupPositionProvider = BelowSourceButton,
                properties = PopupProperties(focusable = true),
                onDismissRequest = { if (!saving) closeMenu() },
            ) {
                Column(
                    modifier = Modifier.padding(top = 6.dp).width(228.dp).heightIn(max = 280.dp)
                        .background(TvTokens.Colors.Surface2, TvTokens.Radii.ModalShape)
                        .verticalScroll(rememberScrollState()).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    choices.forEach { site ->
                        TvFocusButton(
                            text = site.label,
                            selected = site.value == sourceKey,
                            fontSize = TvTokens.Type.Source,
                            modifier = Modifier.fillMaxWidth().then(
                                if (site.value == initialKey) Modifier.focusRequester(initialFocus) else Modifier,
                            ),
                            onClick = {
                                when {
                                    saving -> Unit
                                    site.value == sourceKey -> closeMenu()
                                    else -> {
                                        saving = true
                                        scope.launch {
                                            try {
                                                check(RoomAccess.withSettingsAccess { TvWave2Repository.selectHomeSource(site.value) }) { "站点已失效" }
                                                closeMenu()
                                                onSourceChanged()
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (failure: Exception) {
                                                Toast.makeText(context, failure.message ?: "保存站点失败", Toast.LENGTH_SHORT).show()
                                            } finally {
                                                saving = false
                                            }
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
                LaunchedEffect(Unit) {
                    withFrameNanos { }
                    initialFocus.requestFocus()
                }
            }
        }
    }
}

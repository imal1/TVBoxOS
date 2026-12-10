package com.github.tvbox.osc.ui.compose.focus

import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object FocusItemKey {
    fun forVod(sourceKey: String, vodId: String): String =
        "vod:${encode(sourceKey)}:${encode(vodId)}"

    fun forTab(tabId: String): String = "tab:${encode(tabId)}"

    fun forEntry(entryId: String): String = "entry:${encode(entryId)}"

    fun forAction(actionId: String): String = "action:${encode(actionId)}"

    fun forEpisode(flag: String, rawName: String, url: String): String =
        "ep:${encode(flag)}:${encode(rawName)}:${encode(url)}"

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())
}

data class FocusAnchor(
    val routeKey: String,
    val zone: String,
    val stableKey: String,
    val slotIndex: Int = -1,
    val scrollIndex: Int = 0,
    val scrollOffset: Int = 0,
)

sealed interface FocusRestoreResult {
    data object None : FocusRestoreResult
    data object WaitingForData : FocusRestoreResult
    data class Target(
        val zone: String,
        val stableKey: String,
        val resolvedIndex: Int,
        val scrollIndex: Int,
        val scrollOffset: Int,
    ) : FocusRestoreResult

    data class Fallback(val targetKey: String) : FocusRestoreResult
}

/**
 * Coordinates 10-Foot TV focus save/restore per navigation back-stack entry and modal stack.
 * Holds only lightweight business keys & scroll coordinates; FocusRequesters live in composition.
 */
class FocusAnchorCoordinator {
    private val pageAnchors = LinkedHashMap<String, FocusAnchor>()
    private val pendingRestores = LinkedHashMap<String, FocusAnchor>()
    private val modalStacks = LinkedHashMap<String, ArrayDeque<FocusAnchor>>()

    fun saveAnchor(anchor: FocusAnchor) {
        pageAnchors[anchor.routeKey] = anchor
    }

    fun peekAnchor(routeKey: String): FocusAnchor? = pageAnchors[routeKey]

    fun beginRestore(routeKey: String) {
        val anchor = pageAnchors[routeKey] ?: return
        pendingRestores[routeKey] = anchor
    }

    fun hasPendingRestore(routeKey: String): Boolean = pendingRestores.containsKey(routeKey)

    fun peekPendingRestore(routeKey: String): FocusAnchor? = pendingRestores[routeKey]

    fun confirmRestoreConsumed(routeKey: String) {
        pendingRestores.remove(routeKey)
    }

    fun onUserMovedFocus(routeKey: String) {
        pendingRestores.remove(routeKey)
    }

    fun pushModalTrigger(routeKey: String, trigger: FocusAnchor) {
        val stack = modalStacks.getOrPut(routeKey) { ArrayDeque() }
        stack.addLast(trigger)
    }

    fun popModalTrigger(routeKey: String): FocusAnchor? {
        val stack = modalStacks[routeKey] ?: return null
        val trigger = stack.removeLastOrNull() ?: return null
        if (stack.isEmpty()) {
            modalStacks.remove(routeKey)
        }
        pendingRestores[routeKey] = trigger
        return trigger
    }

    /**
     * Resolves focus restore target strictly within the saved anchor's own zone items
     * so missing cards fall back to same-zone neighbors (never mixed with top bar/action keys).
     * When [consumeImmediately] is false, the caller should invoke [confirmRestoreConsumed]
     * only after the resolved target is actually mounted and focused.
     */
    fun resolveRestoreTargetByZone(
        routeKey: String,
        zoneItems: Map<String, List<String>>,
        isLoading: Boolean,
        fallbackTargetKey: String,
        consumeImmediately: Boolean = false,
    ): FocusRestoreResult {
        val pending = pendingRestores[routeKey] ?: return FocusRestoreResult.None
        if (isLoading) {
            return FocusRestoreResult.WaitingForData
        }
        val itemsInZone = zoneItems[pending.zone].orEmpty()
        if (consumeImmediately) {
            pendingRestores.remove(routeKey)
        }

        val exactIndex = itemsInZone.indexOf(pending.stableKey)
        if (exactIndex >= 0) {
            return FocusRestoreResult.Target(
                zone = pending.zone,
                stableKey = pending.stableKey,
                resolvedIndex = exactIndex,
                scrollIndex = pending.scrollIndex,
                scrollOffset = pending.scrollOffset,
            )
        }

        if (itemsInZone.isNotEmpty() && pending.slotIndex >= 0) {
            val neighborIndex = pending.slotIndex.coerceIn(0, itemsInZone.lastIndex)
            return FocusRestoreResult.Target(
                zone = pending.zone,
                stableKey = itemsInZone[neighborIndex],
                resolvedIndex = neighborIndex,
                scrollIndex = neighborIndex,
                scrollOffset = 0,
            )
        }

        return FocusRestoreResult.Fallback(targetKey = fallbackTargetKey)
    }

    fun resolveRestoreTarget(
        routeKey: String,
        currentItems: List<String>,
        isLoading: Boolean,
        fallbackTargetKey: String,
    ): FocusRestoreResult {
        val pending = pendingRestores[routeKey] ?: return FocusRestoreResult.None
        return resolveRestoreTargetByZone(
            routeKey = routeKey,
            zoneItems = mapOf(pending.zone to currentItems),
            isLoading = isLoading,
            fallbackTargetKey = fallbackTargetKey,
            consumeImmediately = true,
        )
    }

    fun clearRoute(routeKey: String) {
        pageAnchors.remove(routeKey)
        pendingRestores.remove(routeKey)
        modalStacks.remove(routeKey)
    }

    fun exportSavedState(): List<String> {
        return pageAnchors.values.map { anchor ->
            listOf(
                enc(anchor.routeKey),
                enc(anchor.zone),
                enc(anchor.stableKey),
                anchor.slotIndex.toString(),
                anchor.scrollIndex.toString(),
                anchor.scrollOffset.toString(),
            ).joinToString("|")
        }
    }

    fun importSavedState(serialized: List<String>) {
        pageAnchors.clear()
        pendingRestores.clear()
        modalStacks.clear()
        for (line in serialized) {
            val parts = line.split("|")
            if (parts.size != 6) continue
            val slot = parts[3].toIntOrNull() ?: continue
            val scrollIdx = parts[4].toIntOrNull() ?: continue
            val scrollOff = parts[5].toIntOrNull() ?: continue
            val anchor = FocusAnchor(
                routeKey = dec(parts[0]),
                zone = dec(parts[1]),
                stableKey = dec(parts[2]),
                slotIndex = slot,
                scrollIndex = scrollIdx,
                scrollOffset = scrollOff,
            )
            pageAnchors[anchor.routeKey] = anchor
        }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())
    private fun dec(value: String): String = URLDecoder.decode(value, StandardCharsets.UTF_8.name())
}

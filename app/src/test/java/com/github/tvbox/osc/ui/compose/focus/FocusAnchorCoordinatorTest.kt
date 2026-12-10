package com.github.tvbox.osc.ui.compose.focus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusAnchorCoordinatorTest {

    @Test
    fun sameVodIdFromDifferentSourcesProducesDistinctFocusKeys() {
        val keyA = FocusItemKey.forVod("fixture_a", "vod-101")
        val keyB = FocusItemKey.forVod("fixture_b", "vod-101")
        assertNotEquals(keyA, keyB)

        val coordinator = FocusAnchorCoordinator()
        coordinator.saveAnchor(
            FocusAnchor(
                routeKey = "search#1",
                zone = "results",
                stableKey = keyB,
                slotIndex = 1,
                scrollIndex = 1,
            ),
        )
        coordinator.beginRestore("search#1")

        val result = coordinator.resolveRestoreTarget(
            routeKey = "search#1",
            currentItems = listOf(keyA, keyB),
            isLoading = false,
            fallbackTargetKey = "search:input",
        )
        assertEquals(
            FocusRestoreResult.Target(
                zone = "results",
                stableKey = keyB,
                resolvedIndex = 1,
                scrollIndex = 1,
                scrollOffset = 0,
            ),
            result,
        )
    }

    @Test
    fun waitsWhileLoadingThenRestoresMovedItemOnce() {
        val coordinator = FocusAnchorCoordinator()
        val targetKey = FocusItemKey.forVod("site_1", "movie-7")
        coordinator.saveAnchor(
            FocusAnchor(
                routeKey = "home#1",
                zone = "shelf",
                stableKey = targetKey,
                slotIndex = 2,
                scrollIndex = 0,
                scrollOffset = 120,
            ),
        )
        coordinator.beginRestore("home#1")

        assertEquals(
            FocusRestoreResult.WaitingForData,
            coordinator.resolveRestoreTarget(
                routeKey = "home#1",
                currentItems = emptyList(),
                isLoading = true,
                fallbackTargetKey = "topbar:home",
            ),
        )

        val restored = coordinator.resolveRestoreTarget(
            routeKey = "home#1",
            currentItems = listOf(
                FocusItemKey.forVod("site_1", "movie-1"),
                FocusItemKey.forVod("site_1", "movie-2"),
                FocusItemKey.forVod("site_1", "movie-3"),
                targetKey,
            ),
            isLoading = false,
            fallbackTargetKey = "topbar:home",
        )
        assertEquals(
            FocusRestoreResult.Target(
                zone = "shelf",
                stableKey = targetKey,
                resolvedIndex = 3,
                scrollIndex = 0,
                scrollOffset = 120,
            ),
            restored,
        )

        // Already consumed: subsequent callbacks must not re-steal focus
        assertEquals(
            FocusRestoreResult.None,
            coordinator.resolveRestoreTarget(
                routeKey = "home#1",
                currentItems = listOf(targetKey),
                isLoading = false,
                fallbackTargetKey = "topbar:home",
            ),
        )
    }

    @Test
    fun missingItemFallsBackToSameSlotNeighborPreviousWhenLastAndFallbackWhenEmpty() {
        val coordinator = FocusAnchorCoordinator()
        val k0 = FocusItemKey.forVod("s", "0")
        val k1 = FocusItemKey.forVod("s", "1")
        val k2 = FocusItemKey.forVod("s", "2")

        // Delete middle item (slot 1) -> lands on new item at slot 1 (k2)
        coordinator.saveAnchor(FocusAnchor("history#1", "grid", k1, slotIndex = 1, scrollIndex = 1))
        coordinator.beginRestore("history#1")
        assertEquals(
            FocusRestoreResult.Target("grid", k2, resolvedIndex = 1, scrollIndex = 1, scrollOffset = 0),
            coordinator.resolveRestoreTarget("history#1", listOf(k0, k2), isLoading = false, fallbackTargetKey = "tab:history"),
        )

        // Delete last item (slot 2) -> falls back to previous item (slot 1 -> k1)
        coordinator.saveAnchor(FocusAnchor("history#1", "grid", k2, slotIndex = 2, scrollIndex = 2))
        coordinator.beginRestore("history#1")
        assertEquals(
            FocusRestoreResult.Target("grid", k1, resolvedIndex = 1, scrollIndex = 1, scrollOffset = 0),
            coordinator.resolveRestoreTarget("history#1", listOf(k0, k1), isLoading = false, fallbackTargetKey = "tab:history"),
        )

        // Delete last remaining item -> empty list falls back to tab/entry/retry
        coordinator.saveAnchor(FocusAnchor("history#1", "grid", k0, slotIndex = 0, scrollIndex = 0))
        coordinator.beginRestore("history#1")
        assertEquals(
            FocusRestoreResult.Fallback("tab:history"),
            coordinator.resolveRestoreTarget("history#1", emptyList(), isLoading = false, fallbackTargetKey = "tab:history"),
        )
    }

    @Test
    fun userFocusMovementCancelsPendingRestoreSoLateCallbacksDoNotStealFocus() {
        val coordinator = FocusAnchorCoordinator()
        val target = FocusItemKey.forVod("s", "42")
        coordinator.saveAnchor(FocusAnchor("cat#1", "grid", target, slotIndex = 0))
        coordinator.beginRestore("cat#1")

        // User starts pressing D-Pad while data is loading
        coordinator.onUserMovedFocus("cat#1")

        val lateResult = coordinator.resolveRestoreTarget(
            routeKey = "cat#1",
            currentItems = listOf(target),
            isLoading = false,
            fallbackTargetKey = "tab:movie",
        )
        assertEquals(FocusRestoreResult.None, lateResult)
    }

    @Test
    fun modalTriggerStackRestoresTriggerAnchorWithoutClobberingPageAnchor() {
        val coordinator = FocusAnchorCoordinator()
        val pageCard = FocusAnchor("cat#1", "grid", FocusItemKey.forVod("s", "10"), slotIndex = 4)
        val filterTrigger = FocusAnchor("cat#1", "subbar", "btn:filter", slotIndex = -1)

        coordinator.saveAnchor(pageCard)
        coordinator.pushModalTrigger("cat#1", filterTrigger)

        val modalReturn = coordinator.popModalTrigger("cat#1")
        assertEquals(filterTrigger, modalReturn)
        // Resolving immediately after modal close targets the filter trigger
        val restoredTrigger = coordinator.resolveRestoreTarget(
            routeKey = "cat#1",
            currentItems = listOf("btn:filter"),
            isLoading = false,
            fallbackTargetKey = "tab:movie",
        )
        assertEquals(
            FocusRestoreResult.Target("subbar", "btn:filter", resolvedIndex = 0, scrollIndex = 0, scrollOffset = 0),
            restoredTrigger,
        )
        // Outer saved anchor for page return remains intact
        assertEquals(pageCard, coordinator.peekAnchor("cat#1"))
    }

    @Test
    fun lightweightSavedStateRoundTripsAnchorsAcrossRecreation() {
        val first = FocusAnchorCoordinator()
        val anchor = FocusAnchor("shell#1", "dock", "entry:settings", slotIndex = 6, scrollIndex = 0, scrollOffset = 0)
        first.saveAnchor(anchor)

        val serialized = first.exportSavedState()
        assertTrue(serialized.isNotEmpty())

        val recreated = FocusAnchorCoordinator()
        recreated.importSavedState(serialized)
        recreated.beginRestore("shell#1")

        val restored = recreated.resolveRestoreTarget(
            routeKey = "shell#1",
            currentItems = listOf("entry:home", "entry:settings"),
            isLoading = false,
            fallbackTargetKey = "topbar:search",
        )
        assertEquals(
            FocusRestoreResult.Target("dock", "entry:settings", resolvedIndex = 1, scrollIndex = 0, scrollOffset = 0),
            restored,
        )
    }
}

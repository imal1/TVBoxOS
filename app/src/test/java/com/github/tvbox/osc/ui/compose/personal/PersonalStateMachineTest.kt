package com.github.tvbox.osc.ui.compose.personal

import com.github.tvbox.osc.ui.compose.focus.FocusItemKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalStateMachineTest {

    @Test
    fun finishingDeleteAfterSwitchingTabsKeepsNewTabModeAndFocus() {
        for (original in listOf(PersonalTab.History, PersonalTab.Collect)) {
            val sm = PersonalStateMachine(original)
            val history = hist("src", "1", "历史")
            val collect = coll(1, "src", "1", "收藏", true)
            sm.onDataLoaded(listOf(history), listOf(collect), "", false)
            sm.toggleDeleteMode()
            sm.markDeleting(history.stableKey)
            sm.selectTab(if (original == PersonalTab.History) PersonalTab.Collect else PersonalTab.History)
            sm.toggleDeleteMode()
            val nextFocus = if (original == PersonalTab.History) {
                sm.commitHistoryDeleted(history.stableKey, "old tab")
            } else {
                sm.commitCollectDeleted(collect.stableKey, "old tab")
            }
            assertEquals(null, nextFocus)
            assertTrue(sm.state.deleteMode)
            assertTrue(if (original == PersonalTab.History) sm.state.historyItems.isEmpty() else sm.state.collectItems.isEmpty())
        }
    }

    private fun hist(sk: String, id: String, title: String) = HistoryRecordItem(
        sourceKey = sk,
        sourceName = "源-$sk",
        vodId = id,
        title = title,
        posterUrl = null,
        playNote = "第1集",
        year = "2026",
    )

    private fun coll(dbId: Int, sk: String, id: String, title: String, available: Boolean) = CollectRecordItem(
        collectDbId = dbId,
        sourceKey = sk,
        sourceName = if (available) "源-$sk" else null,
        vodId = id,
        title = title,
        posterUrl = null,
        sourceAvailable = available,
    )

    @Test
    fun historyDeleteMovesFocusToSameSlotThenPreviousThenFallbackOnEmpty() {
        val sm = PersonalStateMachine(PersonalTab.History)
        sm.onDataLoaded(
            history = listOf(hist("a", "1", "片1"), hist("a", "2", "片2"), hist("b", "1", "片3")),
            collect = emptyList(),
            serverAddress = "http://192.168.1.5:9978",
            serverAvailable = true,
        )
        // Normal click opens detail
        val open = sm.onHistoryItemClicked(1, "fallback")
        val card = (open as PersonalOpenEffect.OpenDetail).card
        assertEquals("a" to "2", card.sourceKey to card.vodId)

        // Enter delete mode: deleting index 1 moves focus to neighbor at slot 1 (b:1)
        sm.toggleDeleteMode()
        assertTrue(sm.state.deleteMode)
        val delMid = sm.onHistoryItemClicked(1, "fallback") as PersonalOpenEffect.DeleteHistory
        assertEquals("2", delMid.item.vodId)
        assertEquals(FocusItemKey.forVod("b", "1"), delMid.nextFocusKey)

        // Deleting last item (index 1 of 2) moves focus to previous item (a:1)
        val delLast = sm.onHistoryItemClicked(1, "fallback") as PersonalOpenEffect.DeleteHistory
        assertEquals("b", delLast.item.sourceKey)
        assertEquals(FocusItemKey.forVod("a", "1"), delLast.nextFocusKey)

        // Deleting final remaining item exits delete mode and falls back to control anchor
        val delFinal = sm.onHistoryItemClicked(0, "fallback") as PersonalOpenEffect.DeleteHistory
        assertEquals("fallback", delFinal.nextFocusKey)
        assertTrue(sm.state.historyItems.isEmpty())
        assertFalse(sm.state.deleteMode)
    }

    @Test
    fun collectKeepsOriginalSiteIdentityAndMetadataEvenAfterRemoval() {
        val sm = PersonalStateMachine(PersonalTab.Collect)
        sm.onDataLoaded(
            history = emptyList(),
            collect = listOf(
                coll(1, "src_ok", "10", "在架片", available = true),
                coll(2, "src_removed", "10", "已下线片", available = false),
            ),
            serverAddress = "",
            serverAvailable = false,
        )

        val available = (sm.onCollectItemClicked(0, "fallback") as PersonalOpenEffect.OpenDetail).card
        val removed = (sm.onCollectItemClicked(1, "fallback") as PersonalOpenEffect.OpenDetail).card
        assertEquals("src_ok" to "10", available.sourceKey to available.vodId)
        assertEquals("src_removed" to "10", removed.sourceKey to removed.vodId)
        assertEquals("已下线片", removed.title)
    }

    @Test
    fun switchingTabsExitsDeleteModeAndPreservesIdentityDistinctionAcrossSources() {
        val sm = PersonalStateMachine(PersonalTab.History)
        sm.onDataLoaded(
            history = listOf(hist("src_a", "1", "同号甲"), hist("src_b", "1", "同号乙")),
            collect = emptyList(),
            serverAddress = "http://192.168.1.9:9978",
            serverAvailable = true,
        )
        assertEquals(2, sm.state.historyItems.size)
        sm.toggleDeleteMode()
        assertTrue(sm.state.deleteMode)

        sm.selectTab(PersonalTab.Push)
        assertFalse(sm.state.deleteMode)
        assertEquals(PersonalTab.Push, sm.state.activeTab)
    }

    @Test
    fun clipboardClassifierDistinguishesBlankClanAndDirectPushPayload() {
        assertTrue(PersonalStateMachine.classifyClipboardPayload("   ") is PushClipboardAction.Invalid)
        assertEquals(
            PushClipboardAction.RouteConfigDraft("clan://localhost/tv.json"),
            PersonalStateMachine.classifyClipboardPayload("  clan://localhost/tv.json  "),
        )
        assertEquals(
            PushClipboardAction.OpenPushDetail("http://10.0.2.2:28765/fixture.mp4"),
            PersonalStateMachine.classifyClipboardPayload("http://10.0.2.2:28765/fixture.mp4"),
        )
    }

    @Test
    fun movingFocusWithinSameTabDuringPendingDeleteCancelsAutoFocusRestore() {
        val sm = PersonalStateMachine(PersonalTab.History)
        val h1 = hist("src", "1", "片1")
        val h2 = hist("src", "2", "片2")
        sm.onDataLoaded(listOf(h1, h2), emptyList(), "", false)
        sm.toggleDeleteMode()
        sm.markDeleting(h1.stableKey)

        // While deletion is in flight, user moves focus to Back button on the SAME tab
        sm.onDirectionKeyDown()
        val nextFocus = sm.commitHistoryDeleted(h1.stableKey, "action:tab_history")
        assertEquals(null, nextFocus)
        assertEquals(listOf(h2), sm.state.historyItems)

        // Without a new directional input the delete still owns the neighbor handoff.
        sm.markDeleting(h2.stableKey)
        val nextWhenUnmoved = sm.commitHistoryDeleted(h2.stableKey, "action:tab_history")
        assertEquals("action:tab_history", nextWhenUnmoved)
    }

    @Test
    fun silentRefreshWaitsForLatestCommitEvenWhenListSizeStaysTheSame() {
        val sm = PersonalStateMachine()
        val original = hist("src", "old", "旧")
        val replacement = hist("src", "new", "新")
        sm.onDataLoaded(listOf(original), emptyList(), "", false)
        val stale = sm.beginRefresh(false)
        val latest = sm.beginRefresh(false)
        assertFalse(sm.state.isLoading)
        assertFalse(sm.onDataLoaded(listOf(original), emptyList(), "", false, stale))
        assertEquals(null, sm.state.committedGeneration)
        assertTrue(sm.onDataLoaded(listOf(replacement), emptyList(), "", false, latest))
        assertEquals(latest, sm.state.committedGeneration)
        assertEquals(listOf(replacement), sm.state.historyItems)
    }
}

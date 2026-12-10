package com.github.tvbox.osc.ui.compose.settings

import com.github.tvbox.osc.ui.compose.home.HomeRecommendMode
import com.github.tvbox.osc.ui.compose.nav.TvInternalCommandBus
import com.github.tvbox.osc.ui.compose.search.SearchViewMode
import com.github.tvbox.osc.ui.compose.theme.TvMaterialMode
import com.github.tvbox.osc.util.PlayerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import com.github.tvbox.osc.data.RoomAccess
import com.github.tvbox.osc.ui.compose.theme.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SettingsStateMachineTest {
    @Test
    fun configHistoryFocusUsesCommittedSlotIncludingEmptyAndUnchangedLists() {
        assertEquals(1, historySlotAfterDelete(1, 3, 2))
        assertEquals(1, historySlotAfterDelete(2, 3, 2))
        assertEquals(0, historySlotAfterDelete(0, 1, 0))
        assertEquals(null, historySlotAfterDelete(1, 3, 3))
    }


    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun selectingScaleDuringRestoreReturnsImmediatelyAndReportsPendingRollback() {
        val context = org.mockito.Mockito.mock(android.content.Context::class.java)
        val material = TvMaterialState(TvMaterialMode.Auto, TvDeviceMaterialCapabilities(false, true), TvResolvedMaterial.SolidFallback)
        val marker = java.io.File.createTempFile("rollback", ".marker")
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val completed = CountDownLatch(1)
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            kotlinx.coroutines.runBlocking {
                val maintenance = launch(Dispatchers.IO) {
                    RoomAccess.withMaintenance {
                        RoomAccess.duringRestore(marker) {
                            entered.countDown()
                            check(release.await(5, TimeUnit.SECONDS))
                        }
                    }
                }
                try {
                    assertTrue(entered.await(2, TimeUnit.SECONDS))
                    val model = SettingsViewModel(baseSnapshot())
                    model.openModal(SettingEntryId.ScaleType)
                    model.selectScaleType(context, material, 2)
                    model.leave { completed.countDown() }
                    model.closeModal()
                    assertNull(model.uiState.activeModal)
                    assertEquals(1L, completed.count)
                    release.countDown()
                    assertTrue(completed.await(3, TimeUnit.SECONDS))
                    assertEquals(0, model.uiState.snapshot.scaleType)
                    assertEquals("数据库等待回滚恢复", model.uiState.feedbackMessage)
                } finally {
                    release.countDown()
                    maintenance.join()
                }
            }
        } finally {
            Dispatchers.resetMain()
            marker.delete()
            RoomAccess.duringRestore(marker) { }
        }
    }

    private fun baseSnapshot(
        playerType: Int = PlayerType.MEDIA3,
        mxInstalled: Boolean = false,
        reexInstalled: Boolean = false,
        debugOpen: Boolean = false,
    ) = SettingSnapshot(
        homeSourceKey = "fixture_a",
        homeSourceName = "本地测试源甲",
        availableSources = listOf(
            SettingChoice("fixture_a", "本地测试源甲"),
            SettingChoice("fixture_b", "本地测试源乙"),
        ),
        apiUrl = "http://10.0.2.2:28765/config.json",
        apiHistory = listOf("http://10.0.2.2:28765/config.json"),
        materialMode = TvMaterialMode.Auto,
        materialEffectiveLabel = "液态玻璃",
        homeRecMode = HomeRecommendMode.SiteRecommend,
        searchViewMode = SearchViewMode.List,
        playerType = playerType,
        mxInstalled = mxInstalled,
        reexInstalled = reexInstalled,
        renderType = 0,
        scaleType = 0,
        dohIndex = 0,
        debugOpen = debugOpen,
        backupFolders = emptyList(),
        appVersionName = "2.0.0",
        appVersionCode = 20,
        serverAddress = "http://192.168.1.5:9978",
    )

    @Test
    fun restoreCompletionBelongsToTheOriginalBackupDialog() {
        val sm = SettingsStateMachine(baseSnapshot())
        sm.openModal(SettingEntryId.BackupRestore)
        val old = sm.modalGeneration
        sm.closeModal()
        sm.openModal(SettingEntryId.BackupRestore)
        sm.finishRestore(old, "旧备份", Result.success(Unit))
        assertEquals(SettingEntryId.BackupRestore, sm.state.activeModal)
        assertNull(sm.state.feedbackMessage)
        sm.finishRestore(sm.modalGeneration, "新备份", Result.success(Unit))
        assertNull(sm.state.activeModal)
        assertTrue(sm.state.feedbackMessage!!.contains("新备份"))
    }

    @Test
    fun leavingSettingsDuringRestoreStillPublishesOneGlobalReloadOnCommit() = kotlinx.coroutines.runBlocking {
        val commit = kotlinx.coroutines.CompletableDeferred<Result<Unit>>()
        val restores = SettingsRestores(this)
        val restore = restores.start { commit.await() }!!
        val screen = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { restore.await() }
        screen.cancel()
        assertNull(restores.start { Result.success(Unit) })
        commit.complete(Result.success(Unit))
        restore.await().getOrThrow()
        assertEquals(1, restores.generation.value)
        assertTrue(restores.start { throw java.io.IOException("read failed") }!!.await().isFailure)
        assertEquals(1, restores.generation.value)
    }

    private val malformedConfigUrls = listOf(
        "http://", "https:///config.json", "https://?token=1", "https://host:bad/path",
        "clan:///file.json", "clan://localhost", "clan://localhost/?file=config.json",
        "clan://192.168.1.3:9978//", "clan://host#fragment/path", "clan://host:65536/file",
        "https://example.com/a\nb", "https://example.com/" + "a".repeat(2048),
    )

    @Test
    fun settingsRejectsMalformedConfigWithoutSavingIt() {
        malformedConfigUrls.forEach { assertNull(it, SettingsStateMachine.validateConfigUrl(it)) }
    }

    @Test
    fun invalidInboundConfigLeavesAnExistingDraftForUserConfirmation() {
        TvInternalCommandBus.resetForTest()
        try {
            for (valid in listOf("http://box", "https://[::1]:8443?token=1", "clan://localhost/目录/源.json", "clan://192.168.1.3:9978/sub/config.json")) {
                assertEquals(valid, SettingsStateMachine.validateConfigUrl(" $valid "))
                assertTrue(TvInternalCommandBus.enqueueConfigDraft(" $valid "))
                val event = TvInternalCommandBus.configDraft.value!!
                malformedConfigUrls.forEach { assertFalse(it, TvInternalCommandBus.enqueueConfigDraft(it)) }
                assertEquals(valid, TvInternalCommandBus.consumeConfigDraftEvent(event.seq))
                assertEquals(valid, TvInternalCommandBus.consumePendingSettingsConfigDraft())
            }
        } finally {
            TvInternalCommandBus.resetForTest()
        }
    }

    @Test
    fun aTransportPushNeedsAHostForEverySupportedScheme() {
        for (scheme in listOf("rtmp", "rtsp", "mms")) {
            assertNull(TvInternalCommandBus.validatePushUrl("$scheme:///stream"))
            assertEquals("$scheme://box/stream", TvInternalCommandBus.validatePushUrl("$scheme://box/stream"))
        }
    }

    @Test
    fun httpPlaybackPushRequiresAHost() {
        assertNull(TvInternalCommandBus.validatePushUrl("https:///media.mp4"))
        assertEquals("http://box", TvInternalCommandBus.validatePushUrl("http://box"))
    }

    @Test
    fun normalizesLegacyOrInvalidSettingsValuesPerAdr0001() {
        // Legacy IJK (1) or uninstalled MX (10) normalizes back to Media3 (2)
        val sm = SettingsStateMachine(
            baseSnapshot(playerType = 1, mxInstalled = false, reexInstalled = false).copy(
                renderType = 99,
                scaleType = -3,
                dohIndex = 42,
            ),
        )
        assertEquals(PlayerType.MEDIA3, sm.state.snapshot.playerType)
        assertEquals(0, sm.state.snapshot.renderType)
        assertEquals(0, sm.state.snapshot.scaleType)
        assertEquals(0, sm.state.snapshot.dohIndex)
        assertEquals("Media3", sm.currentValueLabel(SettingEntryId.PlayerEngine))
        assertEquals("TextureView", sm.currentValueLabel(SettingEntryId.RenderType))
        assertEquals("默认", sm.currentValueLabel(SettingEntryId.ScaleType))
        assertEquals("关闭", sm.currentValueLabel(SettingEntryId.DnsOverHttps))

        // Only installed external players appear in choices
        assertEquals(listOf(PlayerType.MEDIA3, PlayerType.SYSTEM), sm.availablePlayerChoices().map { it.value })

        sm.updateSnapshot(baseSnapshot(playerType = PlayerType.MX, mxInstalled = true, reexInstalled = false))
        assertEquals(PlayerType.MX, sm.state.snapshot.playerType)
        assertEquals(
            listOf(PlayerType.MEDIA3, PlayerType.SYSTEM, PlayerType.MX),
            sm.availablePlayerChoices().map { it.value },
        )
    }

    @Test
    fun debugModeHiddenByDefaultAndUnlockedAfterThreeTapsOnAboutVersion() {
        val sm = SettingsStateMachine(baseSnapshot(debugOpen = false))
        assertFalse(sm.state.visibleEntries.contains(SettingEntryId.DebugMode))
        assertEquals(11, sm.state.visibleEntries.size)

        sm.openModal(SettingEntryId.About)
        assertFalse(sm.onAboutVersionConfirmed())
        assertFalse(sm.onAboutVersionConfirmed())
        assertFalse(sm.state.visibleEntries.contains(SettingEntryId.DebugMode))

        assertTrue(sm.onAboutVersionConfirmed())
        assertTrue(sm.state.debugUnlocked)
        assertTrue(sm.state.visibleEntries.contains(SettingEntryId.DebugMode))
        assertEquals(12, sm.state.visibleEntries.size)
    }

    @Test
    fun configModalSwitchesHistoryInSingleLayerAndValidatesHttpAndClanUrls() {
        val sm = SettingsStateMachine(baseSnapshot())
        sm.openModal(SettingEntryId.ConfigUrl)
        assertEquals(ConfigModalSubView.Input, sm.state.configModalSubView)

        sm.switchConfigModalSubView(ConfigModalSubView.History)
        assertEquals(ConfigModalSubView.History, sm.state.configModalSubView)

        sm.closeModal()
        assertNull(sm.state.activeModal)
        assertEquals(ConfigModalSubView.Input, sm.state.configModalSubView)

        assertNotNull(SettingsStateMachine.validateConfigUrl("http://10.0.2.2:28765/config.json"))
        assertNotNull(SettingsStateMachine.validateConfigUrl("https://example.com/tv.json"))
        assertNotNull(SettingsStateMachine.validateConfigUrl("clan://localhost/tv.json"))
        assertNull(SettingsStateMachine.validateConfigUrl("ftp://invalid.com/a"))
        assertNull(SettingsStateMachine.validateConfigUrl("   "))

        val merged = SettingsStateMachine.mergeApiHistory(
            current = listOf("http://a", "http://b"),
            newUrl = "http://b",
        )
        assertEquals(listOf("http://b", "http://a"), merged)
    }
}

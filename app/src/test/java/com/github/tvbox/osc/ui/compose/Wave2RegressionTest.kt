package com.github.tvbox.osc.ui.compose

import com.github.tvbox.osc.data.AppDataManager
import com.github.tvbox.osc.data.RoomAccess
import com.github.tvbox.osc.ui.compose.data.BackupStorageGateway
import com.github.tvbox.osc.ui.compose.data.TvBackupRestoreTransaction
import com.github.tvbox.osc.ui.compose.nav.TvInternalCommandBus
import com.github.tvbox.osc.ui.compose.nav.TvRoutes
import com.github.tvbox.osc.ui.compose.personal.HistoryRecordItem
import com.github.tvbox.osc.ui.compose.personal.PersonalStateMachine
import com.github.tvbox.osc.ui.compose.personal.PersonalTab
import com.github.tvbox.osc.ui.compose.personal.PushClipboardAction
import com.github.tvbox.osc.ui.compose.search.SearchHitItem
import com.github.tvbox.osc.ui.compose.search.SearchResultState
import com.github.tvbox.osc.ui.compose.search.SearchStateMachine
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * JVM regression suite covering Wave 2 P0/P1 fixes (#71-#99):
 * 1. Transactional backup/restore validation, rollback on commit failure, and immediate post-restore R/W.
 * 2. In-process TvInternalCommandBus validation (scheme & length checks) and single-pass route decoding.
 * 3. Search clear cancellation (completed & late callbacks) and keyword-bound suggestions without hot-word bleed.
 * 4. Personal refresh generation isolation, error vs empty distinction, and commit-after-DB-success delete.
 */
class Wave2RegressionTest {

    private fun fakeSqliteBytes(tag: String): ByteArray {
        val header = "SQLite format 3\u0000".toByteArray(StandardCharsets.US_ASCII)
        val payload = ByteArray(256)
        System.arraycopy(header, 0, payload, 0, header.size)
        val tagBytes = tag.toByteArray(StandardCharsets.UTF_8)
        System.arraycopy(tagBytes, 0, payload, 32, tagBytes.size.coerceAtMost(200))
        return payload
    }

    private class FakeBackupGateway(
        private val dbFile: File,
        var hawkPrefs: MutableMap<String, String> = LinkedHashMap(),
        var cryptoPrefs: MutableMap<String, String> = LinkedHashMap(),
        var failHawkCommit: Boolean = false,
        var failNextHawkCommit: Boolean = false,
        var failCryptoCommit: Boolean = false,
        var failReopenOnNext: Boolean = false,
    ) : BackupStorageGateway {
        val hawkDiskPrefs: MutableMap<String, String> = LinkedHashMap(hawkPrefs)
        val cryptoDiskPrefs: MutableMap<String, String> = LinkedHashMap(cryptoPrefs)
        var isDbOpen: Boolean = true
        var reopenCount: Int = 0
        var reinitHawkCount: Int = 0

        override fun getLiveDatabaseFile(): File = dbFile

        override fun closeDatabaseForMaintenance() {
            isDbOpen = false
        }

        override fun reopenAndVerifyDatabase() {
            if (failReopenOnNext) {
                failReopenOnNext = false
                throw IllegalStateException("Simulated Room reopen failure")
            }
            if (!TvBackupRestoreTransaction.isValidSqliteFile(dbFile)) {
                throw IllegalStateException("Corrupt DB on reopen")
            }
            isDbOpen = true
            reopenCount++
        }

        override fun readHawkPrefs(): Map<String, String> = LinkedHashMap(hawkPrefs)

        override fun readCryptoPrefs(): Map<String, String> = LinkedHashMap(cryptoPrefs)

        override fun replaceHawkPrefs(entries: Map<String, String>): Boolean {
            hawkPrefs.clear()
            hawkPrefs.putAll(entries)
            if (failNextHawkCommit) {
                failNextHawkCommit = false
                return false
            }
            if (failHawkCommit) return false
            hawkDiskPrefs.clear()
            hawkDiskPrefs.putAll(entries)
            return true
        }

        override fun replaceCryptoPrefs(entries: Map<String, String>): Boolean {
            cryptoPrefs.clear()
            cryptoPrefs.putAll(entries)
            if (failCryptoCommit) return false
            cryptoDiskPrefs.clear()
            cryptoDiskPrefs.putAll(entries)
            return true
        }

        override fun reinitHawkAfterRestore() {
            reinitHawkCount++
        }
    }

    @Test
    fun rollbackMustForceDiskCommitEvenWhenInMemoryPrefsAlreadyMatch() {
        val root = Files.createTempDirectory("restore-disk-memory-split").toFile()
        try {
            val db = File(root, "live.db").apply { writeBytes(fakeSqliteBytes("old")) }
            val diskHawk = linkedMapOf("setting" to "backup")
            val diskCrypto = linkedMapOf("cipher_key" to "backup")
            val memHawk = LinkedHashMap(diskHawk)
            val memCrypto = LinkedHashMap(diskCrypto)
            var failHawkDisk = false
            var failCryptoDisk = false

            val gateway = object : BackupStorageGateway {
                var isDbOpen = true
                override fun getLiveDatabaseFile(): File = db
                override fun closeDatabaseForMaintenance() { isDbOpen = false }
                override fun reopenAndVerifyDatabase() {
                    check(TvBackupRestoreTransaction.isValidSqliteFile(db))
                    isDbOpen = true
                }
                override fun readHawkPrefs(): Map<String, String> = LinkedHashMap(memHawk)
                override fun readCryptoPrefs(): Map<String, String> = LinkedHashMap(memCrypto)
                override fun replaceHawkPrefs(entries: Map<String, String>): Boolean {
                    // Android SharedPreferences updates in-memory map before disk commit()
                    memHawk.clear()
                    memHawk.putAll(entries)
                    if (failHawkDisk) return false
                    diskHawk.clear()
                    diskHawk.putAll(entries)
                    return true
                }
                override fun replaceCryptoPrefs(entries: Map<String, String>): Boolean {
                    memCrypto.clear()
                    memCrypto.putAll(entries)
                    if (failCryptoDisk) return false
                    diskCrypto.clear()
                    diskCrypto.putAll(entries)
                    return true
                }
                override fun reinitHawkAfterRestore() = Unit
            }

            val backup = TvBackupRestoreTransaction.createBackup(root, "backup", gateway)
            // Mutate live state to "current" on both memory & disk
            db.writeBytes(fakeSqliteBytes("current"))
            gateway.replaceHawkPrefs(linkedMapOf("setting" to "current"))
            gateway.replaceCryptoPrefs(linkedMapOf("cipher_key" to "current"))

            // During restore: crypto writes "backup" to disk, then hawk fails commit,
            // AND during rollback crypto updates memory to "current" but fails disk commit!
            failHawkDisk = true
            val rollbackFailingGateway = object : BackupStorageGateway by gateway {
                override fun replaceCryptoPrefs(entries: Map<String, String>): Boolean {
                    val isRollbackToCurrent = entries["cipher_key"] == "current"
                    failCryptoDisk = isRollbackToCurrent
                    return gateway.replaceCryptoPrefs(entries)
                }
            }
            val failure = runCatching {
                TvBackupRestoreTransaction.restoreBackup(backup, rollbackFailingGateway)
            }.exceptionOrNull()
            assertNotNull(failure)
            // Memory already looks like "current", while disk still holds "backup"!
            assertEquals("current", memCrypto["cipher_key"])
            assertEquals("backup", diskCrypto["cipher_key"])
            val pending = File(root, ".live.db.restore-pending")
            assertTrue("Pending rollback marker must be retained after failed disk commit", pending.exists())

            fun assertWritesBlocked() {
                assertEquals("数据库等待回滚恢复", runCatching { AppDataManager.get() }.exceptionOrNull()?.message)
                assertFalse(RoomAccess.putPreference("setting", "unexpected"))
                assertFalse(RoomAccess.deletePreference("setting"))
                var ran = false
                RoomAccess.writeProgress { ran = true }
                RoomAccess.readProgress { Unit } // Drain preceding progress writes.
                assertFalse(ran)
                assertTrue(runCatching { TvBackupRestoreTransaction.createBackup(root, "blocked", gateway) }.isFailure)
            }
            assertWritesBlocked()
            assertTrue(runCatching { TvBackupRestoreTransaction.recoverInterruptedRestore(rollbackFailingGateway) }.isFailure)
            assertWritesBlocked()

            // Recovery retry: disk now succeeds, recovery MUST force commit even though memory matches
            failHawkDisk = false
            failCryptoDisk = false
            TvBackupRestoreTransaction.recoverInterruptedRestore(gateway)
            RoomAccess.requireDatabaseAvailable()
            assertEquals("current", diskCrypto["cipher_key"])
            assertEquals("current", diskHawk["setting"])
            assertArrayEquals(fakeSqliteBytes("current"), db.readBytes())
            assertFalse("Pending marker should be removed only after verified disk commit", pending.exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun failedBackupVerificationPreservesEarlierBackup() {
        val root = Files.createTempDirectory("backup-reopen-failure").toFile()
        try {
            val db = File(root, "live.db").apply { writeBytes(fakeSqliteBytes("original")) }
            val gateway = FakeBackupGateway(db)
            val saved = TvBackupRestoreTransaction.createBackup(root, "backup", gateway)
            db.writeBytes(fakeSqliteBytes("new"))
            gateway.failReopenOnNext = true
            val failure = runCatching { TvBackupRestoreTransaction.createBackup(root, "backup", gateway) }
            assertTrue(failure.isFailure)
            assertArrayEquals(fakeSqliteBytes("original"), File(saved, "sqlite").readBytes())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun restoreFailureBeforeSnapshotPreservesOriginalBytes() {
        val root = Files.createTempDirectory("restore-before-snapshot").toFile()
        try {
            val db = File(root, "live.db").apply { writeBytes(fakeSqliteBytes("original")) }
            val gateway = FakeBackupGateway(db)
            val backup = TvBackupRestoreTransaction.createBackup(root, "backup", gateway)
            db.writeBytes(fakeSqliteBytes("updated"))
            val failing = object : BackupStorageGateway by gateway {
                override fun closeDatabaseForMaintenance() = error("close failed")
            }
            assertTrue(runCatching { TvBackupRestoreTransaction.restoreBackup(backup, failing) }.isFailure)
            assertArrayEquals(fakeSqliteBytes("updated"), db.readBytes())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun backupRestore_corruptHawkJson_preservesLiveDbAndPrefs() {
        val tempRoot = Files.createTempDirectory("tvbox_br_bad_hawk").toFile()
        try {
            val liveDb = File(tempRoot, "live/tvbox.v3.db").apply {
                parentFile.mkdirs()
                writeBytes(fakeSqliteBytes("ORIGINAL_LIVE_DB"))
            }
            val gateway = FakeBackupGateway(
                dbFile = liveDb,
                hawkPrefs = linkedMapOf("api_url" to "http://original.example/cfg.json"),
                cryptoPrefs = linkedMapOf("cipher_key" to "ORIG_KEY"),
            )
            val badBackup = File(tempRoot, "backups/bad_hawk").apply {
                mkdirs()
                File(this, "sqlite").writeBytes(fakeSqliteBytes("BACKUP_DB"))
                File(this, "hawk").writeText("{corrupt json", StandardCharsets.UTF_8)
            }

            try {
                TvBackupRestoreTransaction.restoreBackup(badBackup, gateway)
                fail("Expected restore to fail on corrupt hawk JSON")
            } catch (_: Exception) {
                // Expected
            }

            assertArrayEquals(fakeSqliteBytes("ORIGINAL_LIVE_DB"), liveDb.readBytes())
            assertEquals("http://original.example/cfg.json", gateway.hawkPrefs["api_url"])
            assertEquals("ORIG_KEY", gateway.cryptoPrefs["cipher_key"])
            assertTrue("Live DB must remain open untouched when pre-validation fails", gateway.isDbOpen)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun snapshotFailureAfterCopyingMainFileLeavesLiveFilesUntouched() {
        val root = Files.createTempDirectory("invalid-snapshot-sidecar").toFile()
        try {
            val db = File(root, "live.db").apply { writeBytes(fakeSqliteBytes("old")) }
            val gateway = FakeBackupGateway(db)
            val backup = TvBackupRestoreTransaction.createBackup(root, "backup", gateway)
            db.writeBytes(fakeSqliteBytes("current"))
            val sidecar = File(db.path + "-journal").apply { mkdir() }
            val failure = runCatching { TvBackupRestoreTransaction.restoreBackup(backup, gateway) }.exceptionOrNull()
            assertNotNull(failure)
            assertArrayEquals(fakeSqliteBytes("current"), db.readBytes())
            assertTrue(sidecar.isDirectory)
            assertTrue(gateway.isDbOpen)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun backupRestore_commitFailure_rollsBackDbAndPrefsAndReopens() {
        val tempRoot = Files.createTempDirectory("tvbox_br_rollback").toFile()
        try {
            val liveDb = File(tempRoot, "live/tvbox.v3.db").apply {
                parentFile.mkdirs()
                writeBytes(fakeSqliteBytes("LIVE_BEFORE"))
            }
            val gateway = FakeBackupGateway(
                dbFile = liveDb,
                hawkPrefs = linkedMapOf("api_url" to "http://before.example/cfg.json"),
                cryptoPrefs = linkedMapOf("cipher_key" to "KEY_BEFORE"),
            )
            val backupRoot = File(tempRoot, "backups")
            val validBackup = TvBackupRestoreTransaction.createBackup(backupRoot, "2026-12-09-010000", gateway)

            // Mutate live state to simulate newer state, then force commit failure during restore
            liveDb.writeBytes(fakeSqliteBytes("LIVE_CURRENT"))
            gateway.replaceHawkPrefs(linkedMapOf("api_url" to "http://current.example/cfg.json"))
            gateway.replaceCryptoPrefs(linkedMapOf("cipher_key" to "KEY_CURRENT"))
            gateway.failNextHawkCommit = true

            try {
                TvBackupRestoreTransaction.restoreBackup(validBackup, gateway)
                fail("Expected restore failure when Hawk commit returns false")
            } catch (_: Exception) {
                // Expected
            }

            // Live DB & prefs (both memory and disk) must be rolled back to LIVE_CURRENT and DB reopened
            assertArrayEquals(fakeSqliteBytes("LIVE_CURRENT"), liveDb.readBytes())
            assertEquals("KEY_CURRENT", gateway.cryptoPrefs["cipher_key"])
            assertEquals("KEY_CURRENT", gateway.cryptoDiskPrefs["cipher_key"])
            assertEquals("http://current.example/cfg.json", gateway.hawkDiskPrefs["api_url"])
            assertTrue("DB must be reopened after rollback", gateway.isDbOpen)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun interruptedRollbackRecoversOriginalDatabaseAndBothPreferenceFilesOnRestart() {
        val root = Files.createTempDirectory("restore-interrupted").toFile()
        try {
            val db = File(root, "live.db").apply { writeBytes(fakeSqliteBytes("old")) }
            val gateway = FakeBackupGateway(db, linkedMapOf("setting" to "backup"), linkedMapOf("cipher_key" to "backup"))
            val backup = TvBackupRestoreTransaction.createBackup(root, "backup", gateway)
            db.writeBytes(fakeSqliteBytes("current"))
            gateway.hawkPrefs["setting"] = "current"
            gateway.cryptoPrefs["cipher_key"] = "current"
            val failing = object : BackupStorageGateway by gateway {
                override fun replaceHawkPrefs(entries: Map<String, String>) = false
                override fun replaceCryptoPrefs(entries: Map<String, String>) =
                    entries["cipher_key"] == "backup" && gateway.replaceCryptoPrefs(entries)
            }
            val failure = runCatching { TvBackupRestoreTransaction.restoreBackup(backup, failing) }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue(failure!!.message.orEmpty().contains("回滚材料"))
            TvBackupRestoreTransaction.recoverInterruptedRestore(gateway)
            assertArrayEquals(fakeSqliteBytes("current"), db.readBytes())
            assertEquals("current", gateway.cryptoPrefs["cipher_key"])
            assertEquals("current", gateway.hawkPrefs["setting"])
            assertTrue(gateway.isDbOpen)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun backupRestore_success_replacesDataAndSupportsImmediateReadWrite() {
        val tempRoot = Files.createTempDirectory("tvbox_br_ok").toFile()
        try {
            val liveDb = File(tempRoot, "live/tvbox.v3.db").apply {
                parentFile.mkdirs()
                writeBytes(fakeSqliteBytes("SNAPSHOT_V1"))
            }
            val gateway = FakeBackupGateway(
                dbFile = liveDb,
                hawkPrefs = linkedMapOf("api_url" to "http://v1.example/cfg.json", "material_mode" to "fallback"),
                cryptoPrefs = linkedMapOf("cipher_key" to "KEY_V1"),
            )
            val backupRoot = File(tempRoot, "backups")
            val backupDir = TvBackupRestoreTransaction.createBackup(backupRoot, "2026-12-09-020000", gateway)
            assertTrue("DB must be reopened right after backup", gateway.isDbOpen)

            // Overwrite live DB with V2
            liveDb.writeBytes(fakeSqliteBytes("SNAPSHOT_V2"))
            gateway.hawkPrefs["api_url"] = "http://v2.example/cfg.json"
            gateway.hawkPrefs["extra"] = "should_be_cleared"

            // Restore V1
            TvBackupRestoreTransaction.restoreBackup(backupDir, gateway)

            assertArrayEquals(fakeSqliteBytes("SNAPSHOT_V1"), liveDb.readBytes())
            assertEquals("http://v1.example/cfg.json", gateway.hawkPrefs["api_url"])
            assertEquals("fallback", gateway.hawkPrefs["material_mode"])
            assertNull(gateway.hawkPrefs["extra"])
            assertEquals("KEY_V1", gateway.cryptoPrefs["cipher_key"])
            assertTrue("DB must be open immediately after restore", gateway.isDbOpen)
            assertTrue("Hawk must be re-initialized after restore", gateway.reinitHawkCount >= 1)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun internalCommandBus_enforcesSchemeAndLengthValidation() {
        TvInternalCommandBus.resetForTest()
        assertNotNull(TvInternalCommandBus.validatePushUrl("https://example.com/live.m3u8"))
        assertNotNull(TvInternalCommandBus.validatePushUrl("rtmp://10.0.0.1/live/1"))
        assertNull(TvInternalCommandBus.validatePushUrl("file:///etc/passwd"))
        assertNull(TvInternalCommandBus.validatePushUrl("content://com.example/secret"))
        assertNull(TvInternalCommandBus.validatePushUrl("javascript:alert(1)"))
        assertNull(TvInternalCommandBus.validatePushUrl("https://example.com/" + "a".repeat(2100)))
        assertNull(TvInternalCommandBus.validatePushUrl("https://example.com/a\nb"))

        assertNotNull(TvInternalCommandBus.validateConfigDraftUrl("clan://localhost/config.json"))
        assertNull(TvInternalCommandBus.validateConfigDraftUrl("file:///sdcard/config.json"))

        assertTrue(TvInternalCommandBus.enqueueRemoteSearch("C++ 教程"))
        val cmd = TvInternalCommandBus.remoteSearch.value
        assertNotNull(cmd)
        assertEquals("C++ 教程", TvInternalCommandBus.consumeRemoteSearch(cmd!!.seq))
        assertNull(TvInternalCommandBus.remoteSearch.value)
    }

    @Test
    fun searchRoute_singlePassBase64PreservesPlusPercentAndChinese() {
        val samples = listOf("C++", "测试影片", "50% off", "a&b=c/d?e")
        for (sample in samples) {
            val route = TvRoutes.search(sample)
            val encodedParam = route.substringAfter("query=")
            assertEquals(sample, TvRoutes.decodeSearchQuery(encodedParam))
        }
        assertEquals("", TvRoutes.decodeSearchQuery(""))
    }

    @Test
    fun searchClear_clearsCompletedResultsAndDropsLateInFlightResponses() {
        val sm = SearchStateMachine()
        val gen = sm.startSearch("A", listOf("src_a", "src_b"))!!
        sm.onSourceResult(
            gen,
            "src_a",
            listOf(SearchHitItem("src_a", "甲源", "1", "测试影片甲01", null, null, null, null)),
        )
        assertEquals(1, sm.state.results.size)
        assertEquals("A", sm.state.activeQuery)

        // One-step clear while src_b is still pending
        sm.clearInput()
        assertEquals("", sm.state.inputText)
        assertEquals("", sm.state.activeQuery)
        assertTrue(sm.state.results.isEmpty())
        assertEquals(SearchResultState.Idle, sm.state.resultState)
        assertEquals(0, sm.state.pendingSourceCount)

        // Late callback from src_b must be rejected
        val accepted = sm.onSourceResult(
            gen,
            "src_b",
            listOf(SearchHitItem("src_b", "乙源", "1", "迟到影片", null, null, null, null)),
        )
        assertFalse(accepted)
        assertTrue(sm.state.results.isEmpty())
        assertEquals(SearchResultState.Idle, sm.state.resultState)
    }

    @Test
    fun searchSuggestions_boundToCurrentQueryAndNeverFallBackToHotWords() {
        val sm = SearchStateMachine()
        sm.onHotWordsLoaded(listOf("热门片1", "热门片2"))
        assertFalse(sm.state.isShowingSuggestions)
        assertEquals(listOf("热门片1", "热门片2"), sm.state.displayedWords)

        val gen1 = sm.appendChar("A")
        assertTrue(sm.state.isShowingSuggestions)
        assertTrue(sm.state.suggestionsLoading)
        assertTrue("While typing with no match yet, must not bleed hot words", sm.state.displayedWords.isEmpty())

        assertTrue(sm.onSuggestionsLoaded(gen1, "A", listOf("阿凡达")))
        assertEquals(listOf("阿凡达"), sm.state.displayedWords)
        assertFalse(sm.state.suggestionsLoading)

        // Next keystroke immediately clears previous suggestions
        val gen2 = sm.appendChar("Z")
        assertTrue(sm.state.displayedWords.isEmpty())
        // Stale suggestion for "A" is rejected
        assertFalse(sm.onSuggestionsLoaded(gen1, "A", listOf("旧联想")))
        // Empty suggestion for "AZ" stays empty without falling back to hot words
        assertTrue(sm.onSuggestionsLoaded(gen2, "AZ", emptyList()))
        assertTrue(sm.state.displayedWords.isEmpty())
        assertTrue(sm.state.isShowingSuggestions)
    }

    @Test
    fun personalStateMachine_isolatesRefreshGenerationsAndDistinguishesErrorFromEmpty() {
        val sm = PersonalStateMachine(PersonalTab.History)
        val gen1 = sm.beginRefresh(showLoading = true)
        val item1 = HistoryRecordItem("src_a", "甲源", "1", "影片1", null, null, null)
        val item2 = HistoryRecordItem("src_a", "甲源", "2", "影片2", null, null, null)
        assertTrue(sm.onDataLoaded(listOf(item1, item2), emptyList(), "http://10.0.2.15:9978/", true, gen1))

        // Start a refresh, then delete item1 before refresh returns
        val staleGen = sm.beginRefresh(showLoading = false)
        sm.toggleDeleteMode()
        val nextKey = sm.commitHistoryDeleted(item1.stableKey, "tab:history")
        assertEquals(item2.stableKey, nextKey)
        assertEquals(1, sm.state.historyItems.size)

        // Stale refresh snapshot containing item1 must NOT resurrect deleted item1
        assertFalse(sm.onDataLoaded(listOf(item1, item2), emptyList(), "http://10.0.2.15:9978/", true, staleGen))
        assertEquals(1, sm.state.historyItems.size)

        // Query failure is kept as explicit error instead of empty list
        val errGen = sm.beginRefresh(showLoading = true)
        assertTrue(sm.onDataLoaded(emptyList(), emptyList(), "", false, errGen, historyError = "SQLite I/O Error"))
        assertEquals("SQLite I/O Error", sm.state.historyError)

        // Clipboard classification rejects unsafe schemes and routes clan:// to draft
        assertTrue(PersonalStateMachine.classifyClipboardPayload("file:///etc/hosts") is PushClipboardAction.Invalid)
        assertTrue(PersonalStateMachine.classifyClipboardPayload("clan://localhost/c.json") is PushClipboardAction.RouteConfigDraft)
        assertTrue(PersonalStateMachine.classifyClipboardPayload("https://example.com/v.mp4") is PushClipboardAction.OpenPushDetail)
    }
}

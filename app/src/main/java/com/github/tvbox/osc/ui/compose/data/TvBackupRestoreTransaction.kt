package com.github.tvbox.osc.ui.compose.data

import com.github.tvbox.osc.data.RoomAccess
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/**
 * Abstract gateway allowing transactional SQLite + Hawk backup/restore to be exercised
 * identically in JVM unit tests and on Android devices.
 */
interface BackupStorageGateway {
    fun getLiveDatabaseFile(): File
    fun closeDatabaseForMaintenance()
    fun reopenAndVerifyDatabase()
    fun readHawkPrefs(): Map<String, String>
    fun readCryptoPrefs(): Map<String, String>
    fun replaceHawkPrefs(entries: Map<String, String>): Boolean
    fun replaceCryptoPrefs(entries: Map<String, String>): Boolean
    fun reinitHawkAfterRestore()
}

data class ValidatedBackupPayload(
    val sqliteFile: File,
    val hawkEntries: Map<String, String>,
    val cryptoEntries: Map<String, String>,
)

/**
 * Transactional SQLite + Hawk backup & restore engine.
 * Guarantees:
 * 1. Strict pre-validation of BOTH sqlite header and hawk JSON BEFORE touching live DB or prefs.
 * 2. Snapshot current live DB + prefs into rollback staging before replacement.
 * 3. Checks commit() return values for both Hawk2 and crypto.KEY_256 preferences.
 * 4. Rolls back live DB + prefs and reopens Room/Hawk on any failure.
 * 5. Reopens & verifies Room + Hawk immediately after success so subsequent reads/writes work.
 */
object TvBackupRestoreTransaction {

    private val SQLITE_MAGIC = "SQLite format 3\u0000".toByteArray(StandardCharsets.US_ASCII)
    private const val MIN_SQLITE_BYTES = 100
    private val gson = Gson()

    fun isValidSqliteFile(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() < MIN_SQLITE_BYTES) return false
        val header = ByteArray(SQLITE_MAGIC.size)
        return runCatching {
            file.inputStream().use { input ->
                var read = 0
                while (read < header.size) {
                    val n = input.read(header, read, header.size - read)
                    if (n <= 0) break
                    read += n
                }
                read == header.size && header.contentEquals(SQLITE_MAGIC)
            }
        }.getOrDefault(false)
    }

    fun validateBackupDirectory(backupDir: File): ValidatedBackupPayload {
        if (!backupDir.exists() || !backupDir.isDirectory) {
            throw IOException("备份目录不存在：${backupDir.name}")
        }
        val dbFile = File(backupDir, "sqlite")
        if (!isValidSqliteFile(dbFile)) {
            throw IOException("备份数据库文件缺失或已损坏")
        }
        val hawkFile = File(backupDir, "hawk")
        if (!hawkFile.exists() || !hawkFile.isFile || hawkFile.length() == 0L) {
            throw IOException("备份偏好文件缺失或为空")
        }
        val rawJson = hawkFile.readText(StandardCharsets.UTF_8)
        val parsed = runCatching { JsonParser.parseString(rawJson) }
            .getOrElse { throw IOException("备份偏好 JSON 已损坏", it) }
        if (!parsed.isJsonObject) {
            throw IOException("备份偏好格式无效")
        }
        val obj: JsonObject = parsed.asJsonObject
        val hawkMap = LinkedHashMap<String, String>()
        val cryptoMap = LinkedHashMap<String, String>()
        for ((key, value) in obj.entrySet()) {
            if (!value.isJsonPrimitive || !value.asJsonPrimitive.isString) {
                throw IOException("备份偏好项「$key」类型无效")
            }
            val strVal = value.asString
            if (key == "cipher_key") {
                cryptoMap[key] = strVal
            } else {
                hawkMap[key] = strVal
            }
        }
        return ValidatedBackupPayload(
            sqliteFile = dbFile,
            hawkEntries = hawkMap,
            cryptoEntries = cryptoMap,
        )
    }

    fun createBackup(
        backupRoot: File,
        folderName: String,
        gateway: BackupStorageGateway,
    ): File {
        check(!pendingDirectory(gateway.getLiveDatabaseFile()).exists()) { "数据库等待回滚恢复" }
        if (!backupRoot.exists() && !backupRoot.mkdirs()) {
            throw IOException("无法创建备份根目录")
        }
        val stagingDir = File(backupRoot, ".tmp_$folderName")
        val finalDir = File(backupRoot, folderName)
        stagingDir.deleteRecursively()
        if (!stagingDir.mkdirs()) {
            throw IOException("无法创建临时备份目录")
        }

        try {
            // Ensure database exists and flush before closing
            gateway.closeDatabaseForMaintenance()
            try {
                val liveDb = gateway.getLiveDatabaseFile()
                if (!isValidSqliteFile(liveDb)) {
                    throw IOException("当前数据库不存在或无效，无法备份")
                }
                val stagedDb = File(stagingDir, "sqlite")
                liveDb.copyTo(stagedDb, overwrite = true)

                val mergedPrefs = LinkedHashMap<String, String>()
                mergedPrefs.putAll(gateway.readHawkPrefs())
                mergedPrefs.putAll(gateway.readCryptoPrefs())
                val stagedHawk = File(stagingDir, "hawk")
                stagedHawk.writeText(gson.toJson(mergedPrefs), StandardCharsets.UTF_8)

                // Verify staged backup before committing folder rename
                validateBackupDirectory(stagingDir)
            } finally {
                gateway.reopenAndVerifyDatabase()
            }

            if (finalDir.exists()) throw IOException("该时刻的备份已存在")
            atomicMove(stagingDir, finalDir)
            return finalDir
        } catch (t: Throwable) {
            stagingDir.deleteRecursively()
            throw t
        }
    }

    fun restoreBackup(
        backupDir: File,
        gateway: BackupStorageGateway,
    ) = RoomAccess.duringRestore(pendingDirectory(gateway.getLiveDatabaseFile())) {
        val payload = validateBackupDirectory(backupDir)
        val db = gateway.getLiveDatabaseFile()
        val parent = requireNotNull(db.parentFile)
        Files.createDirectories(parent.toPath())
        recoverSnapshot(gateway)
        val snapshot = stagingDirectory(db)
        Files.createDirectory(snapshot.toPath())
        val pending = pendingDirectory(db)
        var closed = false
        try {
            gateway.closeDatabaseForMaintenance()
            closed = true
            for (suffix in sqliteSuffixes) {
                val file = File(db.path + suffix)
                if (file.exists()) {
                    if (!file.isFile) throw IOException("无法快照数据库文件：${file.name}")
                    file.copyTo(File(snapshot, "original" + suffix))
                }
            }
            File(snapshot, "hawk").writeText(gson.toJson(gateway.readHawkPrefs()))
            File(snapshot, "crypto").writeText(gson.toJson(gateway.readCryptoPrefs()))
            payload.sqliteFile.copyTo(File(snapshot, "incoming"))
            atomicMove(snapshot, pending)
            clearSqliteSidecars(db)
            atomicMove(File(pending, "incoming"), db)
            check(gateway.replaceCryptoPrefs(payload.cryptoEntries)) { "密钥偏好写入失败" }
            check(gateway.replaceHawkPrefs(payload.hawkEntries)) { "配置偏好写入失败" }
            gateway.reopenAndVerifyDatabase()
            gateway.reinitHawkAfterRestore()
            // Removing the recovery marker commits the transaction before snapshot cleanup.
            atomicMove(pending, snapshot)
        } catch (failure: Throwable) {
            try {
                if (pending.exists()) {
                    recoverSnapshot(gateway)
                } else if (closed) {
                    gateway.reopenAndVerifyDatabase()
                }
            } catch (rollback: Throwable) {
                val message = if (pending.exists()) {
                    "还原失败，回滚材料保留于 ${pending.absolutePath}"
                } else {
                    "还原中止，无法重新打开原数据库"
                }
                val error = IOException(message, failure)
                error.addSuppressed(rollback)
                throw error
            }
            throw failure
        } finally {
            snapshot.deleteRecursively()
        }
    }

    private val sqliteSuffixes = listOf("", "-journal", "-wal", "-shm")

    private fun pendingDirectory(db: File) = File(db.parentFile, ".${db.name}.restore-pending")
    private fun stagingDirectory(db: File) = File(db.parentFile, ".${db.name}.restore-staging")

    private fun atomicMove(from: File, to: File) {
        Files.move(from.toPath(), to.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }

    fun recoverInterruptedRestore(gateway: BackupStorageGateway) =
        RoomAccess.duringRestore(pendingDirectory(gateway.getLiveDatabaseFile())) { recoverSnapshot(gateway) }

    private fun recoverSnapshot(gateway: BackupStorageGateway) {
        val db = gateway.getLiveDatabaseFile()
        val pending = pendingDirectory(db)
        val staging = stagingDirectory(db)
        if (staging.exists() && !staging.deleteRecursively()) throw IOException("清理还原临时目录失败")
        if (!pending.exists()) return
        gateway.closeDatabaseForMaintenance()
        for (suffix in sqliteSuffixes) {
            val previous = File(pending, "original" + suffix)
            val target = File(db.path + suffix)
            if (previous.exists()) {
                val staged = previous.copyTo(File(pending, "reinstall"), overwrite = true)
                atomicMove(staged, target)
            } else {
                Files.deleteIfExists(target.toPath())
            }
        }
        fun prefs(name: String) = JsonParser.parseString(File(pending, name).readText()).asJsonObject
            .entrySet().associate { it.key to it.value.asString }
        val crypto = prefs("crypto")
        val hawk = prefs("hawk")
        check(gateway.replaceCryptoPrefs(crypto)) { "回滚密钥失败" }
        check(gateway.replaceHawkPrefs(hawk)) { "回滚配置失败" }
        gateway.reopenAndVerifyDatabase()
        gateway.reinitHawkAfterRestore()
        atomicMove(pending, staging)
        staging.deleteRecursively()
    }

    private fun clearSqliteSidecars(db: File) {
        for (suffix in sqliteSuffixes.drop(1)) Files.deleteIfExists(File(db.path + suffix).toPath())
    }
}

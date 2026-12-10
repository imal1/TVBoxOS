package com.github.tvbox.osc.ui.compose.nav

import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * In-process command channel between non-exported receivers / ControlManager (9978) and TvMainActivity.
 * Prevents untrusted external apps from spoofing search/push/config commands via the exported LAUNCHER Intent.
 */
object TvInternalCommandBus {

    const val MAX_URL_LENGTH = 2048
    const val MAX_SEARCH_KEYWORD_LENGTH = 128

    private val ALLOWED_PUSH_SCHEMES = setOf("http", "https", "rtmp", "rtsp", "mms")
    private val ALLOWED_CONFIG_SCHEMES = setOf("http", "https", "clan")

    data class PendingCommand<T>(val seq: Long, val value: T)

    private var seqCounter = 0L
    private val _remoteSearch = MutableStateFlow<PendingCommand<String>?>(null)
    val remoteSearch: StateFlow<PendingCommand<String>?> = _remoteSearch.asStateFlow()

    private val _pushUrl = MutableStateFlow<PendingCommand<String>?>(null)
    val pushUrl: StateFlow<PendingCommand<String>?> = _pushUrl.asStateFlow()

    private val _configDraft = MutableStateFlow<PendingCommand<String>?>(null)
    val configDraft: StateFlow<PendingCommand<String>?> = _configDraft.asStateFlow()

    private val pendingSettingsConfigDraft = AtomicReference<String?>(null)

    @JvmStatic
    fun validateSearchKeyword(raw: String?): String? {
        val cleaned = raw
            ?.replace('\r', ' ')
            ?.replace('\n', ' ')
            ?.trim()
            .orEmpty()
        if (cleaned.isEmpty() || cleaned.length > MAX_SEARCH_KEYWORD_LENGTH) return null
        return cleaned
    }

    @JvmStatic
    fun validatePushUrl(raw: String?): String? = validateUrl(raw, ALLOWED_PUSH_SCHEMES)

    @JvmStatic
    fun validateConfigDraftUrl(raw: String?): String? = validateUrl(raw, ALLOWED_CONFIG_SCHEMES)

    private fun validateUrl(raw: String?, schemes: Set<String>): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.length !in 1..MAX_URL_LENGTH || trimmed.any(Char::isISOControl)) return null
        val scheme = trimmed.substringBefore("://").lowercase()
        if (scheme !in schemes) return null
        val address = trimmed.substringAfter("://", "")
        // OkHttp also accepts omitted hosts/slashes by interpreting the path as a host.
        if (address.isEmpty() || address.first() in "/?#" || '\\' in address) return null
        val isClan = scheme == "clan"
        val parsed = "http://$address".toHttpUrlOrNull() ?: return null
        if (isClan && parsed.pathSegments.last().isBlank()) return null
        // ApiConfig recognizes the literal lowercase clan:// prefix before mapping to /file/.
        return if (isClan) "clan://$address" else trimmed
    }

    @JvmStatic
    @Synchronized
    fun enqueueRemoteSearch(rawKeyword: String?): Boolean {
        val valid = validateSearchKeyword(rawKeyword) ?: return false
        _remoteSearch.value = PendingCommand(++seqCounter, valid)
        return true
    }

    @Synchronized
    fun consumeRemoteSearch(seq: Long): String? {
        val current = _remoteSearch.value ?: return null
        if (current.seq != seq) return null
        _remoteSearch.value = null
        return current.value
    }

    @JvmStatic
    @Synchronized
    fun enqueuePushUrl(rawUrl: String?): Boolean {
        val valid = validatePushUrl(rawUrl) ?: return false
        _pushUrl.value = PendingCommand(++seqCounter, valid)
        return true
    }

    @Synchronized
    fun consumePushUrl(seq: Long): String? {
        val current = _pushUrl.value ?: return null
        if (current.seq != seq) return null
        _pushUrl.value = null
        return current.value
    }

    @JvmStatic
    @Synchronized
    fun enqueueConfigDraft(rawUrl: String?): Boolean {
        val valid = validateConfigDraftUrl(rawUrl) ?: return false
        pendingSettingsConfigDraft.set(valid)
        _configDraft.value = PendingCommand(++seqCounter, valid)
        return true
    }

    @Synchronized
    fun consumeConfigDraftEvent(seq: Long): String? {
        val current = _configDraft.value ?: return null
        if (current.seq != seq) return null
        _configDraft.value = null
        return current.value
    }

    fun consumePendingSettingsConfigDraft(): String? = pendingSettingsConfigDraft.getAndSet(null)

    fun resetForTest() {
        synchronized(this) {
            seqCounter = 0L
            _remoteSearch.value = null
            _pushUrl.value = null
            _configDraft.value = null
            pendingSettingsConfigDraft.set(null)
        }
    }
}

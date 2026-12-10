package com.github.tvbox.osc.ui.compose.nav

import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Base64

enum class TvPersonalTab(val routeValue: String, val label: String) {
    History("history", "观看历史"),
    Collect("collect", "我的收藏"),
    Push("push", "局域网推送");

    companion object {
        fun fromRoute(value: String?): TvPersonalTab {
            return entries.firstOrNull { it.routeValue.equals(value, ignoreCase = true) } ?: History
        }
    }
}

data class TvDetailRouteArgs(
    val sourceKey: String,
    val vodId: String,
)

data class TvCategoryRouteArgs(
    val typeId: String,
    val typeName: String,
)

/**
 * Lightweight Navigation Compose route contracts carrying only stable business IDs.
 * Path segments use URL-safe Base64 so arbitrary IDs (including push URLs with '/') never break route matching.
 */
object TvRoutes {
    const val HOME = "home"
    const val CATEGORY_PATTERN = "category/{typeId}/{typeName}"
    const val DETAIL_PATTERN = "detail/{sourceKey}/{vodId}"
    const val SEARCH_PATTERN = "search?query={query}"
    const val PERSONAL_PATTERN = "personal/{tab}"
    const val SETTINGS = "settings"

    const val ARG_TYPE_ID = "typeId"
    const val ARG_TYPE_NAME = "typeName"
    const val ARG_SOURCE_KEY = "sourceKey"
    const val ARG_VOD_ID = "vodId"
    const val CARD_METADATA = "cardMetadata"
    private const val NO_SITE = "~" // Outside the URL-safe Base64 alphabet.
    const val ARG_QUERY = "query"
    const val ARG_TAB = "tab"

    fun category(typeId: String, typeName: String): String =
        "category/${encodePathSegment(typeId)}/${encodePathSegment(typeName)}"

    fun detail(sourceKey: String, vodId: String): String =
        "detail/${if (sourceKey.isEmpty()) NO_SITE else encodePathSegment(sourceKey)}/${encodePathSegment(vodId)}"

    fun decodeDetailSource(encoded: String?): String? =
        if (encoded == NO_SITE) "" else decodePathSegment(encoded)

    fun search(query: String = ""): String =
        if (query.isEmpty()) "search?query=" else "search?query=${encodePathSegment(query)}"

    fun decodeSearchQuery(encoded: String?): String {
        if (encoded.isNullOrEmpty()) return ""
        return decodePathSegment(encoded) ?: encoded
    }

    fun personal(tab: TvPersonalTab): String = "personal/${tab.routeValue}"

    fun parseDetailArgs(route: String): TvDetailRouteArgs? {
        if (!route.startsWith("detail/")) return null
        val parts = route.removePrefix("detail/").split("/")
        if (parts.size != 2) return null
        val sourceKey = decodeDetailSource(parts[0]) ?: return null
        val vodId = decodePathSegment(parts[1]) ?: return null
        return TvDetailRouteArgs(sourceKey = sourceKey, vodId = vodId)
    }

    fun parseCategoryArgs(route: String): TvCategoryRouteArgs? {
        if (!route.startsWith("category/")) return null
        val parts = route.removePrefix("category/").split("/")
        if (parts.size != 2) return null
        val typeId = decodePathSegment(parts[0]) ?: return null
        val typeName = decodePathSegment(parts[1]) ?: return null
        return TvCategoryRouteArgs(typeId = typeId, typeName = typeName)
    }

    fun encodePathSegment(raw: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(raw.toByteArray(StandardCharsets.UTF_8))

    fun decodePathSegment(encoded: String?): String? {
        if (encoded == null) return null
        return runCatching {
            String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    fun encodeArg(raw: String): String =
        URLEncoder.encode(raw, StandardCharsets.UTF_8.name()).replace("+", "%20")

    fun decodeArg(encoded: String?): String {
        if (encoded.isNullOrEmpty()) return ""
        return runCatching {
            URLDecoder.decode(encoded, StandardCharsets.UTF_8.name())
        }.getOrDefault(encoded)
    }
}

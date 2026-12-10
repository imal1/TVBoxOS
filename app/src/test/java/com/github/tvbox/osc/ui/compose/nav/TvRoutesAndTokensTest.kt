package com.github.tvbox.osc.ui.compose.nav

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.ui.compose.theme.TvTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TvRoutesAndTokensTest {

    @Test
    fun detailRouteRoundTripsSourceKeyAndVodIdWithReservedCharacters() {
        val sourceKey = "site/a?v=1&x=#2"
        val vodId = "ep/100 200+300"
        val route = TvRoutes.detail(sourceKey, vodId)

        val parsed = TvRoutes.parseDetailArgs(route)
        assertEquals(sourceKey, parsed?.sourceKey)
        assertEquals(vodId, parsed?.vodId)

        val douban = TvRoutes.parseDetailArgs(TvRoutes.detail("", "douban:123"))
        assertEquals("", douban?.sourceKey)
        assertEquals("douban:123", douban?.vodId)

        val pushRoute = TvRoutes.detail("push_agent", "http://192.168.1.5:8080/vod/play?id=1&t=2")
        val pushParsed = TvRoutes.parseDetailArgs(pushRoute)
        assertEquals("push_agent", pushParsed?.sourceKey)
        assertEquals("http://192.168.1.5:8080/vod/play?id=1&t=2", pushParsed?.vodId)
    }

    @Test
    fun categoryAndSearchRoutesEncodeAndDecodeUnicodeQueries() {
        val catRoute = TvRoutes.category("type/1", "电影 & 4K")
        val catParsed = TvRoutes.parseCategoryArgs(catRoute)
        assertEquals("type/1", catParsed?.typeId)
        assertEquals("电影 & 4K", catParsed?.typeName)

        val searchRoute = TvRoutes.search("星际 回响/第一季")
        assertEquals("星际 回响/第一季", TvRoutes.decodeSearchQuery(searchRoute.substringAfter("query=")))

        assertEquals("search?query=", TvRoutes.search(""))
    }

    @Test
    fun personalRouteCoversHistoryCollectAndPushTabs() {
        assertEquals("personal/history", TvRoutes.personal(TvPersonalTab.History))
        assertEquals("personal/collect", TvRoutes.personal(TvPersonalTab.Collect))
        assertEquals("personal/push", TvRoutes.personal(TvPersonalTab.Push))
        assertEquals(TvPersonalTab.History, TvPersonalTab.fromRoute("history"))
        assertEquals(TvPersonalTab.Collect, TvPersonalTab.fromRoute("collect"))
        assertEquals(TvPersonalTab.Push, TvPersonalTab.fromRoute("push"))
        assertEquals(TvPersonalTab.History, TvPersonalTab.fromRoute("unknown"))
    }

    @Test
    fun designTokensMatchTvSpecSafeAreaColumnsScalesAndColors() {
        assertTrue(TvTokens.SafeInset.Horizontal >= 48.dp)
        assertTrue(TvTokens.SafeInset.Vertical >= 27.dp)
        assertEquals(5, TvTokens.Layout.HomeShelfColumns)
        assertEquals(5, TvTokens.Layout.CategoryGridColumns)
        assertEquals(2f / 3f, TvTokens.Layout.PosterAspectRatio, 0.0001f)

        assertEquals(1.075f, TvTokens.Focus.CardScale, 0.0001f)
        assertEquals(1.05f, TvTokens.Focus.ButtonScale, 0.0001f)
        assertEquals(190, TvTokens.Motion.FocusDurationMs)
        assertEquals(300, TvTokens.Motion.BackdropDurationMs)

        assertEquals(Color(0xFF07090D), TvTokens.Colors.Background)
        assertEquals(Color(0xFFF5F7FA), TvTokens.Colors.TextPrimary)
        assertEquals(Color(0xFF5EA6FF), TvTokens.Colors.AccentBlue)
        assertEquals(Color(0xFF4DD4D0), TvTokens.Colors.AccentCyan)
        assertEquals(Color(0xFFFF5D6C), TvTokens.Colors.Danger)
        assertEquals(Color(0xFF45D483), TvTokens.Colors.Success)
        assertEquals(Color(0xFFF5B841), TvTokens.Colors.Warning)
        assertEquals(Color(0xFFF5F7FA), TvTokens.Colors.FocusFill)
        assertEquals(Color(0xFF0B0E14), TvTokens.Colors.FocusInk)
    }
}

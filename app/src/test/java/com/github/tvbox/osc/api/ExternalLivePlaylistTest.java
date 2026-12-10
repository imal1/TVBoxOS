package com.github.tvbox.osc.api;

import com.github.tvbox.osc.bean.LiveChannelGroup;
import com.github.tvbox.osc.bean.LiveChannelItem;

import org.junit.Test;

import java.io.IOException;
import java.io.StringReader;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import okhttp3.HttpUrl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ExternalLivePlaylistTest {
    private static List<LiveChannelGroup> parse(String text) throws IOException {
        return ExternalLivePlaylist.parse(HttpUrl.get("https://example.org/playlists/tv/list.m3u"),
                new StringReader(text));
    }

    @Test
    public void readsQuotedMetadataAndResolvesLinksAgainstFinalPlaylist() throws IOException {
        List<LiveChannelGroup> groups = parse("\uFEFF#EXTM3U\r\n"
                + "#EXTINF:-1 tvg-name=\"别名\" group-title=\"新闻_HD, 国际\", 频道_1, HD\r\n"
                + "#EXTVLCOPT:http-referrer=https://example.org/\r\n\r\n"
                + "../live/a$b.m3u8?token=c$d\r\n"
                + "#EXTINF:-1 tvg-name=\"地方, 台\" group-title=\"  \", \r\n"
                + "//cdn.example.net/live\r\n");

        assertEquals(2, groups.size());
        LiveChannelGroup news = groups.get(0);
        assertEquals("新闻_HD, 国际", news.getGroupName());
        assertEquals("", news.getGroupPassword());
        LiveChannelItem channel = news.getLiveChannels().get(0);
        assertEquals("频道_1, HD", channel.getChannelName());
        assertEquals("https://example.org/playlists/live/a$b.m3u8?token=c$d", channel.getUrl());
        assertEquals("默认分组", groups.get(1).getGroupName());
        LiveChannelItem local = groups.get(1).getLiveChannels().get(0);
        assertEquals("地方, 台", local.getChannelName());
        assertEquals("https://cdn.example.net/live", local.getUrl());
    }

    @Test
    public void mergesSourcesWithinAGroupAndNumbersChannelsInDisplayOrder() throws IOException {
        List<LiveChannelGroup> groups = parse("#EXTM3U\n"
                + "#EXTINF:-1 group-title=\"A\",News\n/live\n"
                + "#EXTINF:-1 group-title=\"B\",News\nhttp://cdn.example.net/live\n"
                + "#EXTINF:-1 group-title=\"A\",Sports\nudp://@239.1.2.3:1234\n"
                + "#EXTINF:-1 group-title=\"A\",News\nrtsp://camera.example.net:554/main\n"
                + "#EXTINF:-1 group-title=\"A\",News\nhttps://example.org/live\n");

        assertEquals(2, groups.size());
        LiveChannelGroup a = groups.get(0);
        LiveChannelGroup b = groups.get(1);
        assertEquals("A", a.getGroupName());
        assertEquals(0, a.getGroupIndex());
        assertEquals("B", b.getGroupName());
        assertEquals(1, b.getGroupIndex());
        assertEquals(2, a.getLiveChannels().size());
        assertEquals(1, b.getLiveChannels().size());

        LiveChannelItem news = a.getLiveChannels().get(0);
        assertEquals(0, news.getChannelIndex());
        assertEquals(1, news.getChannelNum());
        assertEquals(Arrays.asList("https://example.org/live", "rtsp://camera.example.net:554/main"),
                news.getChannelUrls());
        assertEquals(Arrays.asList("源1", "源2"), news.getChannelSourceNames());
        assertEquals(2, news.getSourceNum());
        assertEquals("源1", news.getSourceName());
        news.nextSource();
        assertEquals("源2", news.getSourceName());
        assertEquals("rtsp://camera.example.net:554/main", news.getUrl());

        LiveChannelItem sports = a.getLiveChannels().get(1);
        assertEquals("Sports", sports.getChannelName());
        assertEquals(1, sports.getChannelIndex());
        assertEquals(2, sports.getChannelNum());
        assertEquals("udp://@239.1.2.3:1234", sports.getUrl());
        LiveChannelItem otherNews = b.getLiveChannels().get(0);
        assertEquals("News", otherNews.getChannelName());
        assertEquals(0, otherNews.getChannelIndex());
        assertEquals(3, otherNews.getChannelNum());
        assertEquals(Collections.singletonList("http://cdn.example.net/live"), otherNews.getChannelUrls());
    }

    @Test
    public void skipsMalformedOrIncompletePairsAndRecoversAtTheNextEntry() throws IOException {
        List<LiveChannelGroup> groups = parse("#EXTM3U\n/orphan\n"
                + "#EXTINF:-1 group-title=\"unused\",Missing URL\n"
                + "#EXTINF:-1 group-title=\"unclosed,Name\n/ignored\n"
                + "#EXTINF:-1,  \n/unnamed\n"
                + "#EXTINF:-1,Bad\nhttp://[bad\n/another-orphan\n"
                + "#EXTINF:-1,Missing host\nhttps:///stream\n"
                + "#EXTINF:-1,Good\ngood.m3u8\n"
                + "#EXTINF:-1 group-title=\"unused\",Trailing\n");

        assertEquals(1, groups.size());
        assertEquals("默认分组", groups.get(0).getGroupName());
        assertEquals(1, groups.get(0).getLiveChannels().size());
        LiveChannelItem good = groups.get(0).getLiveChannels().get(0);
        assertEquals("Good", good.getChannelName());
        assertEquals("https://example.org/playlists/tv/good.m3u8", good.getUrl());
    }

    @Test
    public void rejectsHlsEvenWhenSegmentsHaveTitles() throws IOException {
        assertTrue(parse("#EXTM3U\n#EXTINF:10,Segment one\n1.ts\n#EXT-X-ENDLIST\n").isEmpty());
    }

    @Test
    public void rejectsHtmlContainingPlaylistText() throws IOException {
        assertTrue(parse("\uFEFF\r\n<!doctype html>\n<html><pre>\n#EXTM3U\n"
                + "#EXTINF:-1,Example\n/example\n</pre></html>\n").isEmpty());
    }
}

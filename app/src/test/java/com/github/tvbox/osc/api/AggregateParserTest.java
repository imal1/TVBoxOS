package com.github.tvbox.osc.api;

import com.github.tvbox.osc.bean.ParseBean;
import com.github.tvbox.osc.bean.SourceBean;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class AggregateParserTest {
    private static ParseBean parser(int type, String name, String url, String ext) {
        ParseBean parser = new ParseBean();
        parser.setType(type);
        parser.setName(name);
        parser.setUrl(url);
        parser.setExt(ext);
        return parser;
    }

    @Test public void sampleMixReceivesOrderedCatalogAndCanRequestWebSniffing() throws Exception {
        SourceBean source = new SourceBean();
        ParseBean mix = parser(3, "Json聚合", "Demo", "");
        ParseBean web = parser(0, "00", "https://parser.example/?url=", "{}");
        String input = "https://video.example/episode/2";
        try (MockedStatic<JarSiteRuntime> jar = mockStatic(JarSiteRuntime.class)) {
            jar.when(() -> JarSiteRuntime.jsonExtMix(eq(source), eq("Demo"), any(), eq("Json聚合"), eq("线路111"), eq(input)))
                    .thenAnswer(call -> {
                        LinkedHashMap<String, HashMap<String, String>> catalog = call.getArgument(2);
                        assertEquals(List.of("Json聚合", "00"), new ArrayList<>(catalog.keySet()));
                        assertEquals(Map.of("url", "Demo", "type", "3", "ext", ""), catalog.get("Json聚合"));
                        assertEquals(Map.of("url", web.getUrl(), "type", "0", "ext", "{}"), catalog.get("00"));
                        return new JSONObject().put("url", web.getUrl() + input).put("parse", 1).put("ua", "custom-agent");
                    });
            JSONObject result = AggregateParser.parse(source, mix, List.of(mix, web), "线路", input);
            assertEquals(1, result.getInt("parse"));
            assertEquals(web.getUrl() + input, result.getString("url"));
            assertEquals("custom-agent", AggregateParser.headers(result).get("User-Agent"));
        }
    }

    @Test public void jsonExtensionReceivesOnlyJsonParsersAndCanReturnDirectMedia() throws Exception {
        SourceBean source = new SourceBean();
        ParseBean ext = parser(2, "扩展", "Test", "");
        ParseBean json = parser(1, "JSON", "https://json.example/?url=", "");
        LinkedHashMap<String, String> expected = new LinkedHashMap<>();
        expected.put("JSON", json.getUrl());
        try (MockedStatic<JarSiteRuntime> jar = mockStatic(JarSiteRuntime.class)) {
            jar.when(() -> JarSiteRuntime.jsonExt(source, "Test", expected, "opaque-id"))
                    .thenReturn(new JSONObject().put("url", "//media.example/1.m3u8")
                            .put("headers", "{\"Referer\":\"https://video.example\"}"));
            JSONObject result = AggregateParser.parse(source, ext, List.of(ext, json), "线路", "opaque-id");
            assertEquals(0, result.optInt("parse", 0));
            assertEquals("https://media.example/1.m3u8", result.getString("url"));
            assertEquals("https://video.example", AggregateParser.headers(result).get("Referer"));
        }
    }

    @Test public void sitePlayerKeepsExplicitParserInstructionsAndRequestHeaders() throws Exception {
        JSONObject player = new JSONObject().put("url", "opaque-id").put("parse", 1).put("jx", "1")
                .put("playUrl", "parse:Json聚合").put("header", new JSONObject().put("Cookie", "id=sample"));
        JSONObject result = AggregateParser.normalize(player);
        assertEquals("opaque-id", result.getString("url"));
        assertEquals(1, result.getInt("parse"));
        assertEquals("1", result.getString("jx"));
        assertEquals("parse:Json聚合", result.getString("playUrl"));
        assertEquals("id=sample", AggregateParser.headers(result).get("Cookie"));
    }

    @Test public void qualityListUsesFirstAddressAndVideoPrefixRequestsSniffing() throws Exception {
        JSONArray choices = new JSONArray().put("高清").put("https://media.example/first.m3u8")
                .put("标清").put("https://media.example/second.m3u8");
        for (Object raw : List.of(choices, choices.toString())) {
            JSONObject direct = AggregateParser.normalize(new JSONObject().put("url", raw));
            assertEquals("https://media.example/first.m3u8", direct.getString("url"));
            assertEquals(0, direct.getInt("parse"));
        }
        JSONObject video = AggregateParser.normalize(new JSONObject().put("url", "video://https://video.example/page"));
        assertEquals("https://video.example/page", video.getString("url"));
        assertEquals(1, video.getInt("parse"));
    }

    @Test public void missingAddressOrBadResultProducesAnErrorMessage() throws Exception {
        for (JSONObject invalid : new JSONObject[]{null, new JSONObject().put("url", JSONObject.NULL),
                new JSONObject().put("url", "  "), new JSONObject().put("url", new JSONArray().put("高清"))}) {
            assertEquals("未返回播放地址", assertThrows(JSONException.class, () -> AggregateParser.normalize(invalid)).getMessage());
        }
        JSONObject error = new JSONObject().put("msg", "资源已下架");
        assertEquals("资源已下架", assertThrows(JSONException.class, () -> AggregateParser.normalize(error)).getMessage());
    }
}

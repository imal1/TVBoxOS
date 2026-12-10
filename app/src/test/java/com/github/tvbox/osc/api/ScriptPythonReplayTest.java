package com.github.tvbox.osc.api;

import com.github.tvbox.osc.bean.SourceBean;
import com.google.gson.JsonObject;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static com.github.tvbox.osc.api.ScriptPythonSite.json;
import static com.github.tvbox.osc.api.ScriptPythonSite.str;
import static com.github.tvbox.osc.api.ScriptPythonTest.first;
import static org.junit.Assert.*;

/** Offline replay of the original xgg scripts (as bytes) and HTTP captures supplied by the operator. */
public class ScriptPythonReplayTest {
    private Path samples;
    private String script;
    private final SourceBean source = new SourceBean();

    @Before public void locateCaptures() {
        String dir = System.getenv("XGG_PYTHON_SAMPLES");
        samples = Paths.get(dir == null ? "/tmp/tvb-python-samples" : dir);
        Assume.assumeTrue("Set XGG_PYTHON_SAMPLES to the capture directory", Files.isDirectory(samples));
    }

    private void use(String filename) throws Exception {
        script = filename;
        source.setApi(new URI("https", "example.org", "/lib/" + filename, "v=1", null).toASCIIString());
    }

    private byte[] capture(String filename) throws IOException { return Files.readAllBytes(samples.resolve(filename)); }

    private JsonObject call(String op, String id, String page, ScriptPython.Http site) throws Exception {
        return json(ScriptPython.call(source, op, id, page, true, "", null, (url, headers, body) ->
                url.equals(source.getApi()) ? capture(script) : site.request(url, headers, body)));
    }

    @Test public void hemaReplaysBrowseSearchAndSelectedChapter() throws Exception {
        use("河马短剧.py");
        ScriptPython.Http site = (url, headers, body) -> {
            switch (URI.create(url).getPath()) {
                case "/": return capture("hema-home.data");
                case "/browse/462":
                    assertTrue(headers.get("Accept").startsWith("text/html"));
                    assertEquals("https://www.kuaikaw.cn", headers.get("Referer"));
                    return capture("hema-category.data");
                case "/drama/41000576758": return capture("hema-detail.data");
                case "/episode/41000576758/620385022": return capture("hema-episode.data");
                case "/seo/video/6007":
                    assertEquals("application/json", headers.get("Content-Type"));
                    assertEquals("www.kuaikaw.cn", headers.get("pname"));
                    JsonObject query = json(new String(body, StandardCharsets.UTF_8));
                    assertEquals("昭昭", str(query, "keyword"));
                    assertEquals("1", str(query, "sourceType"));
                    assertEquals("2", str(query, "index"));
                    return capture("hema-search-api.data");
                default: throw new AssertionError(url);
            }
        };
        assertEquals(10, call("home", "", "1", site).getAsJsonArray("class").size());
        assertEquals("金马玉堂", str(first(call("recommend", "", "1", site)), "vod_name"));
        String id = str(first(call("category", "462", "1", site)), "vod_id");
        assertEquals("/drama/41000576758", id);
        assertEquals("89", str(call("search", "昭昭", "2", site), "total"));
        JsonObject detail = first(call("detail", id, "1", site));
        assertEquals("昭昭踏雪归", str(detail, "vod_name"));
        String[] episodes = str(detail, "vod_play_url").split("#");
        assertEquals(70, episodes.length);
        String firstId = episodes[0].split("\\$", 2)[1];
        assertTrue(str(call("play", firstId, "1", site), "url").contains("620385022.720p"));
    }

    @Test public void jieReplaysNextFramesAndSignedDetailAndPlayback() throws Exception {
        use("py_jieyingshi.py");
        ScriptPython.Http site = (url, headers, body) -> {
            URI uri = URI.create(url);
            assertNull(body);
            if (uri.getPath().startsWith("/api/")) {
                String input = uri.getQuery() + "&key=cb808529bae6b6be45ecfab29a4889bc&t=" + headers.get("t");
                try {
                    String md5 = ScriptPythonSite.digest("MD5", ScriptPythonSite.utf8(input));
                    assertEquals(ScriptPythonSite.digest("SHA-1", ScriptPythonSite.utf8(md5)), headers.get("sign"));
                } catch (java.security.NoSuchAlgorithmException e) { throw new AssertionError(e); }
            }
            switch (uri.getPath()) {
                case "/": return capture("jie-full-home.data");
                case "/vod/show/id/1/page/1": return capture("jie-cat.data");
                case "/vod/search/电影": return capture("jie-search.data");
                case "/api/mw-movie/anonymous/video/detail":
                    assertEquals("id=148703", uri.getQuery()); return capture("jie-api-detail.data");
                case "/api/mw-movie/anonymous/v2/video/episode/url":
                    assertEquals("id=148703&nid=1337260", uri.getQuery()); return capture("jie-api-play.data");
                default: throw new AssertionError(url);
            }
        };
        assertEquals(4, call("home", "", "1", site).getAsJsonArray("class").size());
        assertEquals(115, call("recommend", "", "1", site).getAsJsonArray("list").size());
        JsonObject category = call("category", "1", "1", site);
        assertEquals(48, category.getAsJsonArray("list").size());
        assertEquals(48, call("search", "电影", "1", site).getAsJsonArray("list").size());
        assertEquals(0, call("search", "电影", "2", site).getAsJsonArray("list").size());
        JsonObject detail = first(call("detail", str(first(category), "vod_id"), "1", site));
        assertEquals("冻土追击", str(detail, "vod_name"));
        String episode = str(detail, "vod_play_url").split("\\$", 2)[1];
        assertTrue(str(call("play", episode, "1", site), "url").contains("/1448757/"));
    }

    @Test public void pinsRedSweetAndCubeAndReportsUnavailableUpstreams() throws Exception {
        use("红果短剧.py");
        assertTrue(assertThrows(IOException.class, () -> call("home", "", "1", (u,h,b) -> capture("red-home.data")))
                .getMessage().contains("502"));
        use("甜圈短剧.py");
        assertEquals(62, call("home", "", "1", (u,h,b) -> { throw new AssertionError(u); }).getAsJsonArray("class").size());
        assertTrue(assertThrows(IOException.class, () -> call("category", "新剧", "1", (u,h,b) -> capture("sweet-cat.data")))
                .getMessage().contains("JSON"));
        use("魔方影视.py");
        IOException error = assertThrows(IOException.class, () -> call("home", "", "1", (url, headers, body) -> {
            if (url.equals("https://snysw.xyz/mfys.txt")) return capture("cube-host.data");
            assertEquals("https://www.ky4k14t.top/api.php/getappapi.index/initV119", url);
            throw new IOException("TLS");
        }));
        assertTrue(error.getMessage().contains("TLS"));
    }
}

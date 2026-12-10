package com.github.tvbox.osc.api;

import com.github.tvbox.osc.bean.SourceBean;
import com.google.gson.JsonObject;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import static com.github.tvbox.osc.api.ScriptPythonSite.str;
import static com.github.tvbox.osc.api.ScriptPythonSite.utf8;
import static org.junit.Assert.*;

public class ScriptPythonTest {
    static JsonObject first(JsonObject result) { return result.getAsJsonArray("list").get(0).getAsJsonObject(); }

    @Test public void unknownNameAndChangedBytesStopBeforeSiteTraffic() {
        SourceBean source = new SourceBean();
        source.setApi("https://example.org/unknown.py");
        assertTrue(assertThrows(IOException.class, () -> ScriptPython.call(source, "home", "", "1", false, "", null,
                (url, headers, body) -> { throw new AssertionError(url); })).getMessage().contains("未知 Python 脚本版本"));
        source.setApi("https://example.org/%E7%BA%A2%E6%9E%9C%E7%9F%AD%E5%89%A7.py?v=2");
        for (String op : new String[]{"home", "recommend", "category", "search", "detail", "play"}) {
            IOException error = assertThrows(IOException.class, () -> ScriptPython.call(source, op, "", "1", false, "", null,
                    (url, headers, body) -> { assertEquals(source.getApi(), url); return utf8("changed"); }));
            assertTrue(error.getMessage(), error.getMessage().contains("红果短剧.py，SHA-256"));
        }
    }

    @Test public void redMapsNavigationListsEpisodesAndBothPlayerModes() throws Exception {
        String base = "https://www.hongguodj.cc";
        String row = "<li><a href='/detail/12.html'><img alt='剧名' data-src='/p.jpg'></a><span class=bg>2026</span><p>完结</p></li>";
        ScriptPythonRed site = new ScriptPythonRed((url, headers, body) -> {
            assertNull(body);
            assertEquals(base, headers.get("Origin"));
            switch (url.substring(base.length())) {
                case "/": return utf8("<ul class=slip><li>首页</li><li><a href='/type/3.html'>短剧</a></li></ul><div class=wrap><ul class=rows>" + row + "</ul></div>");
                case "/type/3-2.html": return utf8("<div class=list><ul>" + row + "</ul></div>");
                case "/search/a%2Fb----------2---.html": return utf8("<ul class='show rows'>" + row + "</ul>");
                case "/detail/12.html": return utf8("<div class=info><h1>剧名</h1></div><div class='title slip'><a>线路</a></div><div class=play-list><ul><li><a href='/p/1'>上</a></li><li><a href='/p/2'>下</a></li></ul></div>");
                case "/p/1": return utf8("<div class='video ratio' data-play='https://cdn.example/a.m3u8'></div>");
                case "/p/2": return utf8("<div class='video ratio' data-play=''></div>");
                default: throw new AssertionError(url);
            }
        });
        assertEquals("3", str(site.home(true).getAsJsonArray("class").get(0).getAsJsonObject(), "type_id"));
        assertEquals(base + "/p.jpg", str(first(site.recommend()), "vod_pic"));
        assertEquals("2", str(site.category("3", "2", Map.of()), "page"));
        String id = str(first(site.search("a/b", "2")), "vod_id");
        assertEquals("上$/p/1#下$/p/2", str(first(site.detail(id)), "vod_play_url"));
        assertEquals("https://cdn.example/a.m3u8", str(site.play("/p/1"), "url"));
        assertEquals("1", str(site.play("/p/2"), "parse"));
        assertEquals(base + "/p/2", str(site.play("/p/2"), "url"));
    }

    @Test public void sweetSendsZeroBasedOffsetAndCarriesBookAndVideoIds() throws Exception {
        ScriptPythonSweet site = new ScriptPythonSweet((url, headers, body) -> {
            assertNull(body);
            assertEquals("video", headers.get("Sec-Fetch-Dest"));
            String query = url.substring(url.indexOf('?') + 1);
            switch (query) {
                case "classname=%E6%8E%A8%E8%8D%90%E6%A6%9C&offset=0":
                case "classname=a%26b&offset=1": return utf8("{\"data\":[{\"book_id\":123,\"title\":\"剧名\",\"sub_title\":\"全\",\"episode_cnt\":2}]}");
                case "book_id=123": return utf8("{\"category\":\"短剧\",\"data\":[{\"title\":\"第一集\",\"video_id\":456}]}");
                case "video_id=456": return utf8("{\"data\":{\"url\":\"https://cdn.example/play.mp4\"}}");
                default: throw new AssertionError(url);
            }
        });
        assertEquals(62, site.home(false).getAsJsonArray("class").size());
        assertEquals("全|2", str(first(site.recommend()), "vod_remarks"));
        assertEquals(site.category("a&b", "2", Map.of()), site.search("a&b", "2"));
        assertEquals("第一集$456", str(first(site.detail("123")), "vod_play_url"));
        assertEquals("https://cdn.example/play.mp4", str(site.play("456"), "url"));
    }

    @Test public void hemaRetriesAnEmptyFirstPageAtTheExplicitPageUrl() throws Exception {
        String browse = "https://www.kuaikaw.cn/browse/462";
        ScriptPythonHema site = new ScriptPythonHema((url, headers, body) -> {
            String data;
            if (url.equals(browse)) data = "{\"page\":1,\"pages\":0,\"bookList\":[]}";
            else if (url.equals(browse + "?page=1")) data = "{\"page\":1,\"pages\":2,\"bookList\":[{\"bookId\":1,\"bookName\":\"短剧\"}]}";
            else if (url.equals(browse + "/2")) data = "{\"page\":2,\"pages\":2,\"bookList\":[]}";
            else throw new AssertionError(url);
            return utf8("<script id='__NEXT_DATA__' type='application/json'>{\"props\":{\"pageProps\":" + data + "}}</script>");
        });
        assertEquals("/drama/1", str(first(site.category("462", "1", Map.of())), "vod_id"));
        assertEquals("2", str(site.category("462", "2", Map.of()), "page"));
    }

    private static String encrypted(String value) {
        try {
            byte[] key = utf8("1234567887654321");
            Cipher aes = Cipher.getInstance("AES/CBC/PKCS5Padding");
            aes.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(key));
            return Base64.getEncoder().encodeToString(aes.doFinal(utf8(value)));
        } catch (Exception e) { throw new AssertionError(e); }
    }

    @Test public void cubeOpensEnvelopeBuildsFiltersAndResolvesBothPlayerProtocols() throws Exception {
        ScriptPythonCube site = new ScriptPythonCube((url, headers, bytes) -> {
            if (url.equals("https://snysw.xyz/mfys.txt")) return utf8("https://cube.example/\n");
            if (url.equals("https://parser.example/?url=1")) return utf8("{\"data\":{\"url\":\"https://cdn.example/playlist.jpg?sig=ok\"}}");
            assertEquals("https://cube.example", headers.get("Referer"));
            assertEquals(encrypted(headers.get("app-api-verify-time")), headers.get("app-api-verify-sign"));
            assertTrue(headers.get("Content-Type").startsWith("application/x-www-form-urlencoded"));
            String body = new String(bytes, StandardCharsets.UTF_8), data;
            switch (url.substring(url.lastIndexOf('/') + 1)) {
                case "initV119":
                    assertEquals("", body);
                    data = "{\"banner_list\":[],\"type_list\":[{\"type_id\":1,\"type_name\":\"电影\",\"type_extend\":\"{\\\"area\\\":\\\"北京, 上海\\\"}\",\"recommend_list\":[{}, {\"vod_id\":123}]}]}";
                    break;
                case "typeFilterVodList":
                    assertTrue(body.contains("type_id=1&page=2"));
                    assertTrue(body.contains("area=a%26b"));
                    data = "{\"recommend_list\":[{\"vod_id\":123}]}"; break;
                case "searchList":
                    assertEquals("keywords=a%26b&type_id=0&page=2", body);
                    data = "{\"search_list\":[{\"vod_id\":123}]}"; break;
                case "vodDetail":
                    assertEquals("vod_id=123", body);
                    data = "{\"vod\":{\"vod_id\":123},\"vod_play_list\":[{\"player_info\":{\"show\":\"线路\",\"user_agent\":\"CubeTest\"},\"urls\":[{\"name\":\"上\",\"url\":\"one\",\"parse_api_url\":\"https://parser.example/?url=1\"},{\"name\":\"下\",\"url\":\"two\",\"parse_api_url\":\"parsertwo\",\"token\":\"k&v\"}]}]}"; break;
                case "vodParse":
                    assertEquals("parse_api=parser&url=" + ScriptPythonSite.segment(encrypted("two")) + "&token=k%26v", body);
                    data = "{\"json\":\"{\\\"url\\\":\\\"https://cdn.example/two.mp4\\\"}\"}"; break;
                default: throw new AssertionError(url);
            }
            return utf8("{\"data\":\"" + encrypted(data) + "\"}");
        });
        assertEquals(2, site.home(true).getAsJsonObject("filters").getAsJsonArray("1").size());
        assertEquals("123", str(first(site.recommend()), "vod_id"));
        assertEquals(first(site.search("a&b", "2")), first(site.category("1", "2", Map.of("area", "a&b"))));
        String[] episodes = str(first(site.detail("123")), "vod_play_url").split("#");
        JsonObject firstPlay = site.play(episodes[0].substring(2));
        assertEquals("https://cdn.example/playlist.jpg?sig=ok#.m3u8", str(firstPlay, "url"));
        assertEquals("CubeTest", str(firstPlay.getAsJsonObject("header"), "User-Agent"));
        assertEquals("https://cdn.example/two.mp4", str(site.play(episodes[1].substring(2)), "url"));
    }
}

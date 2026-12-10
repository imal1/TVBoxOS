package com.github.tvbox.osc.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class ScriptPythonJie extends ScriptPythonSite {
    private static final String HOST = "https://www.hkybqufgh.com";
    private static final String PUSH = "self.__next_f.push(";
    private final Map<String, String> headers = Map.of("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36");

    ScriptPythonJie(ScriptPython.Http http) { super(http); }

    @Override JsonObject home(boolean filter) {
        JsonObject result = new JsonObject();
        result.add("class", types("1", "电影", "2", "电视剧", "4", "动漫", "3", "综艺"));
        return result;
    }

    private JsonObject card(JsonObject row) {
        return vod(str(row, "vodId"), str(row, "vodName"), str(row, "vodPic"), str(row, "vodRemarks"));
    }

    private void collect(JsonElement node, JsonArray cards, Set<String> seen) {
        if (node.isJsonObject()) {
            JsonObject row = node.getAsJsonObject();
            if (row.has("vodId") && row.has("vodName")) {
                if (seen.add(str(row, "vodId"))) cards.add(card(row));
            } else {
                for (Map.Entry<String, JsonElement> field : row.entrySet()) collect(field.getValue(), cards, seen);
            }
        } else if (node.isJsonArray()) {
            for (JsonElement child : node.getAsJsonArray()) collect(child, cards, seen);
        }
    }

    private JsonObject listing(String path) throws Exception {
        String html = get(HOST + path, headers);
        StringBuilder frames = new StringBuilder();
        for (Element script : Jsoup.parse(html).select("script")) {
            String data = script.data().trim();
            if (!data.startsWith(PUSH)) continue;
            int end = data.lastIndexOf(')');
            if (end <= PUSH.length()) continue;
            JsonArray chunk = JsonParser.parseString(data.substring(PUSH.length(), end)).getAsJsonArray();
            if (chunk.size() > 1 && chunk.get(0).getAsInt() == 1) frames.append(chunk.get(1).getAsString());
        }
        if (frames.length() == 0) throw new IOException("界影视页面缺少列表数据");
        JsonArray cards = new JsonArray();
        Set<String> seen = new HashSet<>();
        for (String line : frames.toString().split("\n")) {
            int colon = line.indexOf(':');
            if (colon >= 0 && line.contains("\"vodId\"")) collect(JsonParser.parseString(line.substring(colon + 1)), cards, seen);
        }
        return list(cards);
    }

    @Override JsonObject recommend() throws Exception { return listing("/"); }

    @Override JsonObject category(String id, String page, Map<String, String> extend) throws Exception {
        return listing("/vod/show/id/" + segment(id) + "/page/" + page);
    }

    @Override JsonObject search(String key, String page) throws Exception {
        return "1".equals(page) ? listing("/vod/search/" + segment(key)) : list(new JsonArray());
    }

    private JsonObject api(String route, String query) throws Exception {
        String time = Long.toString(System.currentTimeMillis());
        String md5 = digest("MD5", utf8(query + "&key=cb808529bae6b6be45ecfab29a4889bc&t=" + time));
        Map<String, String> signed = new HashMap<>(headers);
        signed.put("sign", digest("SHA-1", utf8(md5)));
        signed.put("t", time);
        signed.put("Referer", HOST + "/");
        signed.put("Accept", "application/json, text/plain, */*");
        signed.put("sec-ch-ua", "\"Google Chrome\";v=\"131\", \"Chromium\";v=\"131\", \"Not_A Brand\";v=\"24\"");
        JsonObject response = json(get(HOST + "/api/mw-movie/anonymous/" + route + "?" + query, signed));
        if (!response.has("data") || !response.get("data").isJsonObject()) throw new IOException("界影视接口返回异常 " + str(response, "msg"));
        return response.getAsJsonObject("data");
    }

    @Override JsonObject detail(String id) throws Exception {
        JsonObject data = api("video/detail", "id=" + segment(id));
        JsonObject item = card(data);
        item.addProperty("type_name", str(data, "vodClass"));
        item.addProperty("vod_year", str(data, "vodYear"));
        item.addProperty("vod_area", str(data, "vodArea"));
        item.addProperty("vod_actor", str(data, "vodActor"));
        item.addProperty("vod_director", str(data, "vodDirector"));
        item.addProperty("vod_content", str(data, "vodContent"));
        List<String> episodes = new ArrayList<>();
        for (JsonElement row : array(data, "episodeList")) {
            JsonObject ep = row.getAsJsonObject();
            episodes.add(str(ep, "name") + "$" + id + "-" + str(ep, "nid"));
        }
        item.addProperty("vod_play_from", "默认");
        item.addProperty("vod_play_url", String.join("#", episodes));
        return single(item);
    }

    @Override JsonObject play(String id) throws Exception {
        String[] ids = id.split("-", 2);
        if (ids.length != 2) throw new IOException("界影视分集编号无效");
        JsonObject data = api("v2/video/episode/url", "id=" + segment(ids[0]) + "&nid=" + segment(ids[1]));
        for (JsonElement row : array(data, "list")) {
            JsonObject stream = row.getAsJsonObject();
            if (Boolean.parseBoolean(str(stream, "needLogin")) || str(stream, "url").isEmpty()) continue;
            JsonObject result = player(str(stream, "url"), 1, headers);
            result.addProperty("jx", 0);
            return result;
        }
        throw new IOException("界影视未返回可匿名播放的地址");
    }
}

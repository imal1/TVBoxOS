package com.github.tvbox.osc.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

final class ScriptPythonCube extends ScriptPythonSite {
    private static final Map<String, String> HEADERS = Map.of("User-Agent", "okhttp/3.14.9");
    private static final Map<String, String> FILTER_NAMES = Map.of("class", "类型", "area", "地区", "lang", "语言",
            "year", "年份", "letter", "字母", "by", "排序", "sort", "排序");
    private static final byte[] KEY = utf8("1234567887654321");

    ScriptPythonCube(ScriptPython.Http http) { super(http); }

    private static String encrypt(String text) throws Exception {
        return Base64.getEncoder().encodeToString(cipher(Cipher.ENCRYPT_MODE).doFinal(utf8(text)));
    }

    private static Cipher cipher(int mode) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(mode, new SecretKeySpec(KEY, "AES"), new IvParameterSpec(KEY));
        return cipher;
    }

    private JsonObject request(String action, String form) throws Exception {
        String host = get("https://snysw.xyz/mfys.txt", HEADERS).trim().replaceAll("/+$", "");
        String endpoint = siteUrl(host, "/api.php/getappapi.index/" + action);
        String time = Long.toString(System.currentTimeMillis() / 1000);
        Map<String, String> headers = new HashMap<>(HEADERS);
        headers.put("Referer", host);
        headers.put("app-version-code", "140");
        headers.put("app-ui-mode", "light");
        headers.put("app-api-verify-time", time);
        headers.put("app-user-device-id", digest("MD5", utf8(time)));
        headers.put("app-api-verify-sign", encrypt(time));
        headers.put("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
        JsonObject response = json(post(endpoint, headers, form));
        String data = str(response, "data");
        if (data.isEmpty()) throw new IOException("魔方接口返回空数据 " + str(response, "msg"));
        byte[] plaintext = cipher(Cipher.DECRYPT_MODE).doFinal(Base64.getMimeDecoder().decode(data));
        return json(new String(plaintext, StandardCharsets.UTF_8));
    }

    @Override JsonObject home(boolean filter) throws Exception {
        JsonObject data = request("initV119", "");
        JsonArray classes = new JsonArray(), cards = new JsonArray();
        JsonObject filters = new JsonObject();
        JsonArray banners = array(data, "banner_list");
        for (int i = 8; i < banners.size(); i++) cards.add(banners.get(i));
        for (JsonElement row : array(data, "type_list")) {
            JsonObject group = row.getAsJsonObject();
            String name = str(group, "type_name"), id = str(group, "type_id");
            if ("全部".equals(name)) continue;
            classes.add(type(id, name));
            cards.addAll(array(group, "recommend_list"));
            JsonObject fields = json(str(group, "type_extend"));
            fields.addProperty("sort", "最新,最热,最赞");
            JsonArray items = new JsonArray();
            for (Map.Entry<String, JsonElement> field : fields.entrySet()) {
                String label = FILTER_NAMES.get(field.getKey());
                if (label == null) continue;
                JsonArray values = new JsonArray();
                for (String value : str(fields, field.getKey()).split(",")) {
                    if (value.trim().isEmpty()) continue;
                    JsonObject option = new JsonObject();
                    option.addProperty("n", value.trim());
                    option.addProperty("v", value.trim());
                    values.add(option);
                }
                if (values.size() == 0) continue;
                JsonObject item = new JsonObject();
                item.addProperty("key", field.getKey());
                item.addProperty("name", label);
                item.add("value", values);
                items.add(item);
            }
            filters.add(id, items);
        }
        // The verified script drops the first entry after merging banners and recommendations.
        if (cards.size() > 0) cards.remove(0);
        JsonObject result = list(cards);
        result.add("class", classes);
        result.add("filters", filters);
        return result;
    }

    @Override JsonObject category(String id, String page, Map<String, String> extend) throws Exception {
        StringBuilder form = new StringBuilder("type_id=").append(segment(id)).append("&page=").append(page);
        for (String key : new String[]{"area", "year", "sort", "lang", "class"}) {
            String value = extend.getOrDefault(key, key.equals("sort") ? "最新" : "全部");
            form.append('&').append(key).append('=').append(segment(value));
        }
        return paged(array(request("typeFilterVodList", form.toString()), "recommend_list"), page);
    }

    @Override JsonObject search(String key, String page) throws Exception {
        JsonObject data = request("searchList", "keywords=" + segment(key) + "&type_id=0&page=" + page);
        JsonObject result = list(array(data, "search_list"));
        result.addProperty("page", page);
        return result;
    }

    @Override JsonObject detail(String id) throws Exception {
        JsonObject data = request("vodDetail", "vod_id=" + segment(id));
        JsonObject item = data.getAsJsonObject("vod");
        List<String> names = new ArrayList<>(), playlists = new ArrayList<>();
        for (JsonElement row : array(data, "vod_play_list")) {
            JsonObject group = row.getAsJsonObject(), info = group.getAsJsonObject("player_info");
            names.add(str(info, "show"));
            List<String> episodes = new ArrayList<>();
            for (JsonElement entry : array(group, "urls")) {
                JsonObject ep = entry.getAsJsonObject();
                ep.add("user_agent", info.get("user_agent"));
                ep.add("parse", info.get("parse"));
                episodes.add(str(ep, "name") + "$" + Base64.getEncoder().encodeToString(utf8(ep.toString())));
            }
            playlists.add(String.join("#", episodes));
        }
        item.addProperty("vod_play_from", String.join("$$$", names));
        item.addProperty("vod_play_url", String.join("$$$", playlists));
        return single(item);
    }

    @Override JsonObject play(String id) throws Exception {
        JsonObject ep = json(new String(Base64.getDecoder().decode(id), StandardCharsets.UTF_8));
        String original = str(ep, "url"), parser = str(ep, "parse_api_url"), ua = str(ep, "user_agent");
        Map<String, String> headers = ua.isEmpty() ? HEADERS : Map.of("User-Agent", ua);
        String url;
        try {
            if (parser.contains("url=")) {
                JsonObject data = json(get(parser, headers));
                url = str(data, "url");
                if (url.isEmpty()) url = str(data.getAsJsonObject("data"), "url");
            } else {
                String prefix = str(ep, "parse");
                if (prefix.isEmpty()) prefix = parser.replace(original, "");
                String form = "parse_api=" + segment(prefix) + "&url=" + segment(encrypt(original)) + "&token=" + segment(str(ep, "token"));
                JsonObject data = request("vodParse", form);
                url = str(json(str(data, "json")), "url");
                if (url.contains("error")) throw new IOException("魔方解析失败");
            }
            if (url.isEmpty()) throw new IOException("魔方解析地址为空");
        } catch (Exception parseFailure) {
            return player(original, 1, headers);
        }
        // ExoMediaSourceHelper selects HLS by extension. A fragment leaves the signed HTTP URL intact.
        String path = URI.create(url).getPath();
        if (path != null && path.matches("(?i).*\\.(jpg|jpeg|png)$")) url = url.split("#", 2)[0] + "#.m3u8";
        return player(url, 0, headers);
    }
}

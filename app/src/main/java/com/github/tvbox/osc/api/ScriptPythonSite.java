package com.github.tvbox.osc.api;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import okhttp3.HttpUrl;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Map;

abstract class ScriptPythonSite {
    private final ScriptPython.Http http;
    private static final Gson GSON = new Gson();

    ScriptPythonSite(ScriptPython.Http http) { this.http = http; }

    abstract JsonObject home(boolean filter) throws Exception;
    abstract JsonObject category(String id, String page, Map<String, String> extend) throws Exception;
    abstract JsonObject search(String key, String page) throws Exception;
    abstract JsonObject detail(String id) throws Exception;
    abstract JsonObject play(String id) throws Exception;

    JsonObject recommend() throws Exception { return list(array(home(false), "list")); }

    String get(String url, Map<String, String> headers) throws IOException {
        return new String(http.request(url, headers, null), StandardCharsets.UTF_8);
    }

    String post(String url, Map<String, String> headers, String body) throws IOException {
        return new String(http.request(url, headers, utf8(body)), StandardCharsets.UTF_8);
    }

    static byte[] utf8(String text) { return text.getBytes(StandardCharsets.UTF_8); }

    static String digest(String algorithm, byte[] data) throws NoSuchAlgorithmException {
        byte[] bytes = MessageDigest.getInstance(algorithm).digest(data);
        StringBuilder hex = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) hex.append(Character.forDigit((b & 255) >> 4, 16)).append(Character.forDigit(b & 15, 16));
        return hex.toString();
    }

    static String segment(String value) throws IOException {
        return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
    }

    static String siteUrl(String host, String path) throws IOException {
        HttpUrl base = HttpUrl.parse(host);
        HttpUrl url = base == null ? null : base.resolve(path);
        if (url == null || !url.scheme().equals(base.scheme()) || !url.host().equals(base.host()) || url.port() != base.port()) {
            throw new IOException("无效的站内地址");
        }
        return url.toString();
    }

    static JsonObject json(String text) throws IOException {
        try {
            JsonElement value = JsonParser.parseString(text);
            if (value.isJsonObject()) return value.getAsJsonObject();
        } catch (JsonParseException ignored) {
            // Both an upstream HTML error page and a malformed JSON envelope reach the same caller.
        }
        throw new IOException("站点未返回有效 JSON 对象");
    }

    static JsonArray array(JsonObject obj, String key) throws IOException {
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonArray()) throw new IOException("站点响应缺少列表 " + key);
        return obj.getAsJsonArray(key);
    }

    static String str(JsonObject obj, String... keys) {
        if (obj != null) for (String key : keys) {
            JsonElement value = obj.get(key);
            if (value != null && value.isJsonPrimitive() && !value.getAsString().isEmpty()) return value.getAsString();
        }
        return "";
    }

    static JsonObject type(String id, String name) {
        JsonObject result = new JsonObject();
        result.addProperty("type_id", id);
        result.addProperty("type_name", name);
        return result;
    }

    static JsonArray types(String... idsAndNames) {
        JsonArray types = new JsonArray();
        for (int i = 0; i < idsAndNames.length; i += 2) types.add(type(idsAndNames[i], idsAndNames[i + 1]));
        return types;
    }

    static JsonObject vod(String id, String name, String pic, String remarks) {
        JsonObject result = new JsonObject();
        result.addProperty("vod_id", id);
        result.addProperty("vod_name", name);
        result.addProperty("vod_pic", pic);
        result.addProperty("vod_remarks", remarks);
        return result;
    }

    static JsonObject list(JsonArray entries) {
        JsonObject result = new JsonObject();
        result.add("list", entries);
        return result;
    }

    static JsonObject single(JsonObject entry) {
        JsonArray entries = new JsonArray();
        entries.add(entry);
        return list(entries);
    }

    static JsonObject paged(JsonArray entries, String page) {
        JsonObject result = list(entries);
        result.addProperty("page", page);
        result.addProperty("pagecount", 9999);
        result.addProperty("limit", 90);
        result.addProperty("total", 999999);
        return result;
    }

    static JsonObject player(String url, int parse, Map<String, String> headers) throws IOException {
        if (url == null || url.isEmpty()) throw new IOException("站点未返回播放地址");
        JsonObject result = new JsonObject();
        result.addProperty("parse", parse);
        result.addProperty("url", url);
        result.add("header", GSON.toJsonTree(headers));
        return result;
    }

    static Map<String, String> chromeHeaders() {
        Map<String, String> headers = new HashMap<>();
        headers.put("User-Agent", "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36");
        headers.put("DNT", "1");
        headers.put("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8");
        headers.put("sec-ch-ua", "\"Not/A)Brand\";v=\"8\", \"Chromium\";v=\"134\", \"Google Chrome\";v=\"134\"");
        headers.put("sec-ch-ua-mobile", "?0");
        headers.put("sec-ch-ua-platform", "\"macOS\"");
        headers.put("Sec-Fetch-Site", "cross-site");
        return headers;
    }
}

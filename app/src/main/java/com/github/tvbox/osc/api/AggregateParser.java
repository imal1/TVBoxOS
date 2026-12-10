package com.github.tvbox.osc.api;

import com.github.tvbox.osc.bean.ParseBean;
import com.github.tvbox.osc.bean.SourceBean;
import com.github.tvbox.osc.util.DefaultConfig;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.TreeMap;

public final class AggregateParser {
    private AggregateParser() {}

    public static JSONObject parse(SourceBean source, ParseBean selected, List<ParseBean> parsers,
                                   String flag, String input) throws Exception {
        String key = selected.getUrl();
        if (selected.getType() == 2) {
            LinkedHashMap<String, String> jsonParsers = new LinkedHashMap<>();
            for (ParseBean parser : parsers) {
                if (parser.getType() == 1) jsonParsers.put(parser.getName(), parser.mixUrl());
            }
            return normalize(JarSiteRuntime.jsonExt(source, key, jsonParsers, input));
        }
        if (selected.getType() != 3) throw new IllegalArgumentException("不支持的聚合解析类型");
        LinkedHashMap<String, HashMap<String, String>> all = new LinkedHashMap<>();
        for (ParseBean parser : parsers) {
            HashMap<String, String> entry = new HashMap<>();
            entry.put("url", parser.getUrl());
            entry.put("type", String.valueOf(parser.getType()));
            entry.put("ext", parser.getExt());
            all.put(parser.getName(), entry);
        }
        return normalize(JarSiteRuntime.jsonExtMix(source, key, all, selected.getName(), flag + "111", input));
    }

    /** Site players and JAR parsers both return TVBox player JSON. */
    public static JSONObject normalize(JSONObject info) throws JSONException {
        if (info == null) throw new JSONException("未返回播放地址");
        Object raw = info.opt("url");
        String url = raw instanceof String ? ((String) raw).trim() : "";
        if (raw instanceof JSONArray || url.startsWith("[")) {
            JSONArray choices = raw instanceof JSONArray ? (JSONArray) raw : new JSONArray(url);
            url = "";
            for (int i = 0; i < choices.length(); i++) {
                String choice = choices.optString(i).trim();
                if (choice.startsWith("http://") || choice.startsWith("https://") || choice.startsWith("//")
                        || choice.startsWith("proxy://") || choice.startsWith("video://")) {
                    url = choice;
                    break;
                }
            }
            if (!info.has("parse")) info.put("parse", 0);
        }
        if (url.startsWith("video://")) {
            url = url.substring(8);
            info.put("parse", 1);
        } else if (url.startsWith("proxy://")) {
            url = DefaultConfig.checkReplaceProxy(url);
            info.put("parse", 0);
        } else if (url.startsWith("//")) {
            url = "https:" + url;
        }
        if (url.isEmpty() || "null".equals(url)) {
            String message = info.optString("msg").trim();
            throw new JSONException(message.isEmpty() ? "未返回播放地址" : message);
        }
        info.put("url", url);
        return info;
    }

    public static HashMap<String, String> headers(JSONObject result) {
        TreeMap<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (String field : new String[]{"headers", "header"}) {
            Object raw = result.opt(field);
            if (!(raw instanceof JSONObject) && !(raw instanceof String)) continue;
            try {
                JSONObject values = raw instanceof JSONObject ? (JSONObject) raw : new JSONObject((String) raw);
                Iterator<String> keys = values.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    if (!values.isNull(key)) headers.put(key, values.getString(key));
                }
            } catch (JSONException ignored) {
                // Some players omit optional headers or return an empty string.
            }
        }
        String ua = result.optString("ua", result.optString("user-agent", "")).trim();
        if (!ua.isEmpty()) headers.put("User-Agent", ua);
        String referer = result.optString("referer").trim();
        if (!referer.isEmpty()) headers.put("Referer", referer);
        return new HashMap<>(headers);
    }
}

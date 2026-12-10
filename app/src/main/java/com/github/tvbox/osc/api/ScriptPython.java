package com.github.tvbox.osc.api;

import com.github.tvbox.osc.bean.SourceBean;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.net.URI;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** Dispatches the five reviewed xgg script versions to their embedded Java implementations. */
public final class ScriptPython {
    private static final Map<String, String> VERSIONS = Map.of(
            "红果短剧.py", "f883f8abcc464d6662cb8bcf55c2eed109c07145bd5b2446c358e344c0c560ae",
            "甜圈短剧.py", "0edb900f9d3f1c423a892309dafb6f79898ded9277a78746dd1e78a799944650",
            "河马短剧.py", "b80ac59f3e886315e25a104bb4693ae6af45ba8c272c1d8035be96df42dfca76",
            "py_jieyingshi.py", "9aaa754489e6ae810c482d8ae998f55811a3693ba81ab1d9a6181365a282ea0b",
            "魔方影视.py", "90529af46c5ed9a8e9db90dd1cb475e55ba8f6339de8f6b2d85fc81c8de3736b");

    interface Http {
        byte[] request(String url, Map<String, String> headers, byte[] body) throws IOException;
    }

    private ScriptPython() {}

    public static String call(SourceBean source, String op, String id, String page, boolean filter,
                              String flag, HashMap<String, String> extend) throws Exception {
        return call(source, op, id, page, filter, flag, extend, (url, headers, body) ->
                body == null ? ScriptHttp.get(url, headers) : ScriptHttp.post(url, headers, body));
    }

    static String call(SourceBean source, String op, String id, String page, boolean filter, String flag,
                       HashMap<String, String> extend, Http http) throws Exception {
        String url = source == null ? null : source.getApi();
        if (url == null) throw new IOException("Python 站点缺少脚本地址");
        URI uri = URI.create(url);
        String path = uri.getPath();
        String name = path == null ? "" : path.substring(path.lastIndexOf('/') + 1);
        String expected = VERSIONS.get(name);
        if (expected == null) throw new IOException("未知 Python 脚本版本：" + name);
        String digest;
        try {
            digest = ScriptPythonSite.digest("SHA-256", http.request(url, Collections.emptyMap(), null));
        } catch (Exception e) {
            throw new IOException("无法核验 Python 脚本 " + name + "：" + e.getMessage(), e);
        }
        if (!expected.equals(digest)) throw new IOException("未知 Python 脚本版本：" + name + "，SHA-256 " + digest);
        ScriptPythonSite site;
        switch (name) {
            case "红果短剧.py": site = new ScriptPythonRed(http); break;
            case "甜圈短剧.py": site = new ScriptPythonSweet(http); break;
            case "河马短剧.py": site = new ScriptPythonHema(http); break;
            case "py_jieyingshi.py": site = new ScriptPythonJie(http); break;
            case "魔方影视.py": site = new ScriptPythonCube(http); break;
            default: throw new AssertionError(name);
        }
        try {
            String pg = page == null || page.isEmpty() ? "1" : page;
            JsonObject result;
            switch (op) {
                case "home": result = site.home(filter); break;
                case "recommend": result = site.recommend(); break;
                case "category": result = site.category(id, positivePage(pg), extend == null ? Collections.emptyMap() : extend); break;
                case "search": result = site.search(id, positivePage(pg)); break;
                case "detail": result = site.detail(id); break;
                case "play": result = site.play(id); break;
                default: throw new IOException("不支持的 Python 站点操作");
            }
            return result.toString();
        } catch (Exception e) {
            throw new IOException(name + " " + op + " 失败：" + e.getMessage(), e);
        }
    }

    private static String positivePage(String page) throws IOException {
        int number = Integer.parseInt(page);
        if (number < 1) throw new IOException("页码必须为正整数");
        return Integer.toString(number);
    }
}

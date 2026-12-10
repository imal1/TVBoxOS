package com.github.tvbox.osc.api;

import com.github.catvod.crawler.js.JsSite;
import com.github.tvbox.osc.bean.SourceBean;

import java.io.IOException;
import java.net.URI;
import java.util.HashMap;
import java.util.Locale;

public final class ScriptSiteRuntime {
    private ScriptSiteRuntime() {}

    public static String call(SourceBean source, String op, String id, String page, boolean filter,
                              String flag, HashMap<String, String> extend) throws Exception {
        String path = URI.create(source.getApi()).getPath();
        if (path != null) {
            path = path.toLowerCase(Locale.ROOT);
            if (path.endsWith(".js")) return JsSite.call(source, op, id, page, filter, flag, extend);
            if (path.endsWith(".py")) return ScriptPython.call(source, op, id, page, filter, flag, extend);
        }
        throw new IOException("无法识别站点脚本类型");
    }
}

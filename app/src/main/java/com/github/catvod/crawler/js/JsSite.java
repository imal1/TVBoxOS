package com.github.catvod.crawler.js;

import com.github.tvbox.osc.api.ScriptHttp;
import com.github.tvbox.osc.api.ScriptIsolatedJs;
import com.github.tvbox.osc.base.App;
import com.github.tvbox.osc.bean.SourceBean;

import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;

/** TVBox drpy2 entry point. Only ScriptIsolatedJs interprets the rule. */
public final class JsSite {
    private static final String FIXTURE = "js/fixtures/offline.js";
    private static final int MAX_RULE_BYTES = 256 * 1024;

    private JsSite() {}

    public static String call(SourceBean source, String op, String id, String page, boolean filter,
                              String flag, HashMap<String, String> extend) throws Exception {
        String apiPath = new URI(source.getApi()).getPath();
        if (apiPath == null || !apiPath.matches("(?i)(.*/)?drpy2(?:\\.min)?\\.js")) {
            throw new IOException("仅支持 drpy2 规则引擎");
        }
        JSONObject args = new JSONObject();
        args.put("op", op);
        args.put("id", id == null ? "" : id);
        args.put("page", page == null ? "1" : page);
        args.put("filter", filter);
        args.put("flag", flag == null ? "" : flag);
        args.put("extend", extend == null ? new JSONObject() : new JSONObject(extend));
        return ScriptIsolatedJs.run(loadRule(source.getExt()), args.toString());
    }

    private static String loadRule(String ext) throws Exception {
        byte[] bytes;
        if (("assets://" + FIXTURE).equals(ext)) {
            try (InputStream in = App.getInstance().getAssets().open(FIXTURE)) {
                bytes = in.readAllBytes();
            }
        } else {
            if (ext == null || !(ext.startsWith("https://") || ext.startsWith("http://"))) {
                throw new IOException("drpy2 缺少 HTTP(S) 规则地址");
            }
            bytes = ScriptHttp.get(ext);
        }
        if (bytes.length == 0 || bytes.length > MAX_RULE_BYTES) {
            throw new IOException("drpy2 规则为空或超过 256 KiB");
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }
}

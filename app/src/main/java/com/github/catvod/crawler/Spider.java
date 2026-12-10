package com.github.catvod.crawler;

import android.content.Context;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import okhttp3.Dns;
import okhttp3.OkHttpClient;

/** Binary interface shared with CatVod DEX plugins. */
public class Spider {
    public static JSONObject empty = new JSONObject();
    protected static Context mContext;
    public String siteKey;

    public void init(Context context) { mContext = context; }
    public void init(Context context, String extend) { init(context); }
    public void initApi(SpiderApi api) {}
    public String homeContent(boolean filter) { return ""; }
    public String homeVideoContent() { return ""; }
    public String categoryContent(String tid, String pg, boolean filter, HashMap<String, String> extend) { return ""; }
    public String searchContent(String key, boolean quick) { return ""; }
    public String searchContent(String key, boolean quick, String pg) { return searchContent(key, quick); }
    public String detailContent(List<String> ids) { return ""; }
    public String playerContent(String flag, String id, List<String> vipFlags) { return ""; }
    public boolean manualVideoCheck() { return false; }
    public boolean isVideoFormat(String url) { return false; }
    public String liveContent(String url) { return ""; }
    public static Dns safeDns() { return client().dns(); }
    public static OkHttpClient client() { return SpiderApi.HTTP; }
    public void cancelByTag() {}
    public void destroy() {}
    public Object[] proxyLocal(Map<String, String> params) { return null; }
    public Object[] proxy(Map<String, String> params) { return proxyLocal(params); }
    public String action(String action) { return null; }
}

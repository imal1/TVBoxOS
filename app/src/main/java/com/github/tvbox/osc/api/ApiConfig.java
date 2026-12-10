package com.github.tvbox.osc.api;

import android.app.Activity;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Base64;

import com.github.tvbox.osc.base.App;
import com.github.tvbox.osc.bean.LiveChannelGroup;
import com.github.tvbox.osc.bean.LiveChannelItem;
import com.github.tvbox.osc.bean.ParseBean;
import com.github.tvbox.osc.bean.SourceBean;
import com.github.tvbox.osc.server.ControlManager;
import com.github.tvbox.osc.util.AdBlocker;
import com.github.tvbox.osc.util.DefaultConfig;
import com.github.tvbox.osc.util.HawkConfig;
import com.github.tvbox.osc.util.MD5;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lzy.okgo.OkGo;
import com.lzy.okgo.callback.AbsCallback;
import com.lzy.okgo.model.Response;
import com.github.tvbox.osc.data.RoomAccess;
import com.orhanobut.hawk.Hawk;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * @author pj567
 * @date :2020/12/18
 * @description:
 */
public class ApiConfig {
    public static final String DEFAULT_API_URL = "http://47.96.82.41:6137/xgg.json";
    private static volatile ApiConfig instance;
    private String spider = "";
    private final List<String> externalLiveUrls = new ArrayList<>();
    private LinkedHashMap<String, SourceBean> sourceBeanList;
    private SourceBean mHomeSource;
    private ParseBean mDefaultParse;
    private List<LiveChannelGroup> liveChannelGroupList;
    private List<ParseBean> parseBeanList;
    private List<String> vipParseFlags;
    private final AtomicLong configLoadSeq = new AtomicLong(0L);
    private volatile long activeConfigVersion = 0L;

    private SourceBean emptyHome = new SourceBean();


    private ApiConfig() {
        sourceBeanList = new LinkedHashMap<>();
        liveChannelGroupList = new ArrayList<>();
        parseBeanList = new ArrayList<>();
        vipParseFlags = new ArrayList<>();
    }

    public long getActiveConfigVersion() {
        return activeConfigVersion;
    }

    public static ApiConfig get() {
        if (instance == null) {
            synchronized (ApiConfig.class) {
                if (instance == null) {
                    instance = new ApiConfig();
                }
            }
        }
        return instance;
    }

    public void loadConfig(boolean useCache, LoadConfigCallback callback, Activity activity) {
        final long reqSeq = configLoadSeq.incrementAndGet();
        OkGo.getInstance().cancelTag("api_config_load");
        String apiUrl = getEffectiveApiUrl();
        File cache = new File(App.getInstance().getFilesDir().getAbsolutePath() + "/" + MD5.encode(apiUrl));
        if (useCache && cache.exists()) {
            try {
                if (reqSeq != configLoadSeq.get()) {
                    return;
                }
                parseJson(apiUrl, cache);
                activeConfigVersion = reqSeq;
                callback.success();
                return;
            } catch (Throwable th) {
                th.printStackTrace();
            }
        }
        String apiFix = apiUrl;
        if (apiUrl.startsWith("clan://")) {
            apiFix = clanToAddress(apiUrl);
        }
        OkGo.<String>get(apiFix)
                .tag("api_config_load")
                .execute(new AbsCallback<String>() {
                    @Override
                    public void onSuccess(Response<String> response) {
                        if (reqSeq != configLoadSeq.get()) {
                            return;
                        }
                        try {
                            String json = response.body();
                            parseJson(apiUrl, json);
                            activeConfigVersion = reqSeq;
                            try {
                                File cacheDir = cache.getParentFile();
                                if (!cacheDir.exists())
                                    cacheDir.mkdirs();
                                if (cache.exists())
                                    cache.delete();
                                FileOutputStream fos = new FileOutputStream(cache);
                                fos.write(json.getBytes("UTF-8"));
                                fos.flush();
                                fos.close();
                            } catch (Throwable th) {
                                th.printStackTrace();
                            }
                            callback.success();
                        } catch (Throwable th) {
                            th.printStackTrace();
                            callback.error("解析配置失败");
                        }
                    }

                    @Override
                    public void onError(Response<String> response) {
                        super.onError(response);
                        if (reqSeq != configLoadSeq.get()) {
                            return;
                        }
                        if (cache.exists()) {
                            try {
                                parseJson(apiUrl, cache);
                                activeConfigVersion = reqSeq;
                                callback.success();
                                return;
                            } catch (Throwable th) {
                                th.printStackTrace();
                            }
                        }
                        callback.error("拉取配置失败\n" + (response.getException() != null ? response.getException().getMessage() : ""));
                    }

                    public String convertResponse(okhttp3.Response response) throws Throwable {
                        String result = "";
                        if (response.body() == null) {
                            result = "";
                        } else {
                            result = response.body().string();
                        }
                        if (apiUrl.startsWith("clan")) {
                            result = clanContentFix(clanToAddress(apiUrl), result);
                        }
                        return result;
                    }
                });
    }


    private void parseJson(String apiUrl, File f) throws Throwable {
        System.out.println("从本地缓存加载" + f.getAbsolutePath());
        BufferedReader bReader = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String s = "";
        while ((s = bReader.readLine()) != null) {
            sb.append(s + "\n");
        }
        bReader.close();
        parseJson(apiUrl, sb.toString());
    }

    private static String safeHawkGetString(String key, String defaultValue) {
        try {
            return Hawk.isBuilt() ? Hawk.get(key, defaultValue) : defaultValue;
        } catch (Throwable ignored) {
            return defaultValue;
        }
    }

    public static String getEffectiveApiUrl() {
        String stored = safeHawkGetString(HawkConfig.API_URL, "");
        return stored == null || stored.trim().isEmpty() ? DEFAULT_API_URL : stored.trim();
    }

    public String getSpider() {
        return spider;
    }

    public List<String> getExternalLiveUrls() {
        return new ArrayList<>(externalLiveUrls);
    }

    public void parseJson(String apiUrl, String jsonStr) {
        JsonObject infoJson = new Gson().fromJson(jsonStr, JsonObject.class);
        if (infoJson == null) {
            throw new IllegalArgumentException("Empty config json");
        }
        String baseUrl = apiUrl.startsWith("clan://") ? clanToAddress(apiUrl) : apiUrl;
        spider = ConfigReference.url(baseUrl, DefaultConfig.safeJsonString(infoJson, "spider", ""));
        sourceBeanList.clear();
        mHomeSource = null;
        // 远端站点源
        SourceBean firstSite = null;
        JsonElement sitesEl = infoJson.get("sites");
        if (sitesEl != null && sitesEl.isJsonArray()) {
            for (JsonElement opt : sitesEl.getAsJsonArray()) {
                if (opt == null || !opt.isJsonObject()) {
                    continue;
                }
                JsonObject obj = opt.getAsJsonObject();
                SourceBean sb = new SourceBean();
                String siteKey = DefaultConfig.safeJsonString(obj, "key", "");
                if (siteKey.isEmpty()) {
                    continue;
                }
                sb.setKey(siteKey);
                sb.setName(DefaultConfig.safeJsonString(obj, "name", siteKey));
                sb.setType(DefaultConfig.safeJsonInt(obj, "type", 0));
                String api = DefaultConfig.safeJsonString(obj, "api", "");
                sb.setApi(api.startsWith("csp_") ? api : ConfigReference.url(baseUrl, api));
                String jar = DefaultConfig.safeJsonString(obj, "jar", "");
                sb.setJar(jar.isEmpty() ? spider : ConfigReference.url(baseUrl, jar));
                sb.setSearchable(DefaultConfig.safeJsonInt(obj, "searchable", 1));
                sb.setQuickSearch(DefaultConfig.safeJsonInt(obj, "quickSearch", 1));
                sb.setFilterable(DefaultConfig.safeJsonInt(obj, "filterable", 1));
                String playerUrl = DefaultConfig.safeJsonString(obj, "playUrl", "");
                sb.setPlayerUrl(playerUrl.startsWith("parse:") ? playerUrl : ConfigReference.url(baseUrl, playerUrl));
                sb.setExt(ConfigReference.ext(baseUrl, obj.get("ext")));
                sb.setCategories(DefaultConfig.safeJsonStringList(obj, "categories"));
                if (firstSite == null)
                    firstSite = sb;
                sourceBeanList.put(siteKey, sb);
            }
        }
        if (sourceBeanList != null && sourceBeanList.size() > 0) {
            String home = safeHawkGetString(HawkConfig.HOME_API, "");
            SourceBean sh = getSource(home);
            if (sh == null)
                setSourceBean(firstSite);
            else
                setSourceBean(sh);
        }
        // 需要使用vip解析的flag
        vipParseFlags = DefaultConfig.safeJsonStringList(infoJson, "flags");
        if (vipParseFlags == null) {
            vipParseFlags = new ArrayList<>();
        }
        // 解析地址
        parseBeanList.clear();
        mDefaultParse = null;
        JsonElement parsesEl = infoJson.get("parses");
        if (parsesEl != null && parsesEl.isJsonArray()) {
            for (JsonElement opt : parsesEl.getAsJsonArray()) {
                if (opt == null || !opt.isJsonObject()) {
                    continue;
                }
                JsonObject obj = opt.getAsJsonObject();
                String name = DefaultConfig.safeJsonString(obj, "name", "");
                String url = DefaultConfig.safeJsonString(obj, "url", "");
                if (name.isEmpty()) {
                    continue;
                }
                ParseBean pb = new ParseBean();
                pb.setName(name);
                pb.setType(DefaultConfig.safeJsonInt(obj, "type", 0));
                pb.setUrl(pb.getType() < 2 ? ConfigReference.url(baseUrl, url) : url);
                pb.setExt(ConfigReference.ext(baseUrl, obj.get("ext")));
                parseBeanList.add(pb);
            }
        }
        // 获取默认解析
        if (parseBeanList != null && parseBeanList.size() > 0) {
            String defaultParse = safeHawkGetString(HawkConfig.DEFAULT_PARSE, "");
            if (defaultParse != null && !defaultParse.isEmpty())
                for (ParseBean pb : parseBeanList) {
                    if (pb.getName().equals(defaultParse))
                        setDefaultParse(pb);
                }
            if (mDefaultParse == null)
                setDefaultParse(parseBeanList.get(0));
        }
        // 直播源
        liveChannelGroupList.clear();
        externalLiveUrls.clear();
        JsonElement livesEl = infoJson.get("lives");
        if (livesEl != null && livesEl.isJsonArray()) {
            try {
                JsonArray inlineLives = new JsonArray();
                for (JsonElement entry : livesEl.getAsJsonArray()) {
                    if (!entry.isJsonObject()) continue;
                    JsonObject live = entry.getAsJsonObject();
                    String url = DefaultConfig.safeJsonString(live, "url", "");
                    if (!url.isEmpty()) externalLiveUrls.add(ConfigReference.url(baseUrl, url));
                    else if (live.has("group") && live.has("channels")) inlineLives.add(entry);
                }
                String lives = inlineLives.toString();
                int index = lives.indexOf("proxy://");
                if (index != -1) {
                    int endIndex = lives.lastIndexOf("\"");
                    String url = lives.substring(index, endIndex);
                    url = DefaultConfig.checkReplaceProxy(url);

                    //clan
                    String extUrl = Uri.parse(url).getQueryParameter("ext");
                    if (extUrl != null && !extUrl.isEmpty()) {
                        String extUrlFix = new String(Base64.decode(extUrl, Base64.DEFAULT | Base64.URL_SAFE | Base64.NO_WRAP), "UTF-8");
                        if (extUrlFix.startsWith("clan://")) {
                            extUrlFix = clanContentFix(clanToAddress(apiUrl), extUrlFix);
                            extUrlFix = Base64.encodeToString(extUrlFix.getBytes("UTF-8"), Base64.DEFAULT | Base64.URL_SAFE | Base64.NO_WRAP);
                            url = url.replace(extUrl, extUrlFix);
                        }
                    }
                    LiveChannelGroup liveChannelGroup = new LiveChannelGroup();
                    liveChannelGroup.setGroupName(url);
                    liveChannelGroupList.add(liveChannelGroup);
                } else {
                    loadLives(inlineLives);
                }
            } catch (Throwable th) {
                th.printStackTrace();
            }
        }
        // 广告地址
        JsonElement adsEl = infoJson.get("ads");
        if (adsEl != null && adsEl.isJsonArray()) {
            for (JsonElement host : adsEl.getAsJsonArray()) {
                if (host != null && host.isJsonPrimitive()) {
                    AdBlocker.addAdHost(host.getAsString());
                }
            }
        }

    }

    public void loadLives(JsonArray livesArray) {
        liveChannelGroupList.clear();
        int groupIndex = 0;
        int channelIndex = 0;
        int channelNum = 0;
        for (JsonElement groupElement : livesArray) {
            LiveChannelGroup liveChannelGroup = new LiveChannelGroup();
            liveChannelGroup.setLiveChannels(new ArrayList<LiveChannelItem>());
            liveChannelGroup.setGroupIndex(groupIndex++);
            String groupName = ((JsonObject) groupElement).get("group").getAsString().trim();
            String[] splitGroupName = groupName.split("_", 2);
            liveChannelGroup.setGroupName(splitGroupName[0]);
            if (splitGroupName.length > 1)
                liveChannelGroup.setGroupPassword(splitGroupName[1]);
            else
                liveChannelGroup.setGroupPassword("");
            channelIndex = 0;
            for (JsonElement channelElement : ((JsonObject) groupElement).get("channels").getAsJsonArray()) {
                JsonObject obj = (JsonObject) channelElement;
                LiveChannelItem liveChannelItem = new LiveChannelItem();
                liveChannelItem.setChannelName(obj.get("name").getAsString().trim());
                liveChannelItem.setChannelIndex(channelIndex++);
                liveChannelItem.setChannelNum(++channelNum);
                ArrayList<String> urls = DefaultConfig.safeJsonStringList(obj, "urls");
                ArrayList<String> sourceNames = new ArrayList<>();
                ArrayList<String> sourceUrls = new ArrayList<>();
                int sourceIndex = 1;
                for (String url : urls) {
                    String[] splitText = url.split("\\$", 2);
                    sourceUrls.add(splitText[0]);
                    if (splitText.length > 1)
                        sourceNames.add(splitText[1]);
                    else
                        sourceNames.add("源" + Integer.toString(sourceIndex));
                    sourceIndex++;
                }
                liveChannelItem.setChannelSourceNames(sourceNames);
                liveChannelItem.setChannelUrls(sourceUrls);
                liveChannelGroup.getLiveChannels().add(liveChannelItem);
            }
            liveChannelGroupList.add(liveChannelGroup);
        }
    }

    public interface LoadConfigCallback {
        void success();

        void retry();

        void error(String msg);
    }

    public interface FastParseCallback {
        void success(boolean parse, String url, Map<String, String> header);

        void fail(int code, String msg);
    }

    public SourceBean getSource(String key) {
        if (!sourceBeanList.containsKey(key))
            return null;
        return sourceBeanList.get(key);
    }

    private static void safeHawkPutString(String key, String value) {
        try {
            if (Hawk.isBuilt()) {
                RoomAccess.savePreference(key, value);
            }
        } catch (Throwable ignored) {
        }
    }

    public void setSourceBean(SourceBean sourceBean) {
        this.mHomeSource = sourceBean;
        safeHawkPutString(HawkConfig.HOME_API, sourceBean.getKey());
    }

    public void setDefaultParse(ParseBean parseBean) {
        if (this.mDefaultParse != null)
            this.mDefaultParse.setDefault(false);
        this.mDefaultParse = parseBean;
        safeHawkPutString(HawkConfig.DEFAULT_PARSE, parseBean.getName());
        parseBean.setDefault(true);
    }

    public ParseBean getDefaultParse() {
        return mDefaultParse;
    }

    public List<SourceBean> getSourceBeanList() {
        return new ArrayList<>(sourceBeanList.values());
    }

    public List<ParseBean> getParseBeanList() {
        return parseBeanList;
    }

    public List<String> getVipParseFlags() {
        return vipParseFlags;
    }

    public SourceBean getHomeSourceBean() {
        return mHomeSource == null ? emptyHome : mHomeSource;
    }

    public List<LiveChannelGroup> getChannelGroupList() {
        return liveChannelGroupList;
    }

    String clanToAddress(String lanLink) {
        if (lanLink.startsWith("clan://localhost/")) {
            return lanLink.replace("clan://localhost/", ControlManager.get().getAddress(true) + "file/");
        } else {
            String link = lanLink.substring(7);
            int end = link.indexOf('/');
            return "http://" + link.substring(0, end) + "/file/" + link.substring(end + 1);
        }
    }

    String clanContentFix(String lanLink, String content) {
        String fix = lanLink.substring(0, lanLink.indexOf("/file/") + 6);
        return content.replace("clan://", fix);
    }
}
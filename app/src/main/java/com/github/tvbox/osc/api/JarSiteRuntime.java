package com.github.tvbox.osc.api;

import android.content.Context;

import com.github.catvod.crawler.Spider;
import com.github.catvod.crawler.SpiderApi;
import com.github.tvbox.osc.base.App;
import com.github.tvbox.osc.bean.SourceBean;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import dalvik.system.InMemoryDexClassLoader;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public final class JarSiteRuntime {
    // Both the release URL and SHA-256 must match. The executable download uses Android's default trust store.
    private static final Map<String, String> PINS = Map.of(
            "https://gitee.com/starlinkapi/jar/raw/master/jar/starlink.jar", "03818aa4b38ae4e88104f7415bb21943d61492c737195c3771979d5d7562c6a1",
            "https://gitee.com/starlinkapi/pan/raw/master/jar/popup.jar?v=25", "273d858e9037654e4a6c994fcf0c556cbd24a5e9de171ad0aee338a9df6afb46");
    private static final OkHttpClient DOWNLOAD = new OkHttpClient.Builder().followSslRedirects(false)
            .callTimeout(20, TimeUnit.SECONDS).build();
    private static final int MAX_JAR = 16 * 1024 * 1024;
    private static final Map<String, FutureTask<ClassLoader>> loaders = new ConcurrentHashMap<>();
    private static final Map<SourceBean, Spider> spiders = Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile ClassLoader playingLoader;

    private JarSiteRuntime() {}

    public static String call(SourceBean source, String op, String id, String page, boolean filter, String flag,
                              HashMap<String, String> extend) throws Exception {
        ClassLoader loader = loader(source.getJar());
        Spider spider;
        synchronized (source) {
            spider = spiders.get(source);
            if (spider == null) {
                String api = source.getApi();
                if (!api.startsWith("csp_") || !api.substring(4).matches("[A-Za-z0-9_$]+")) throw new IOException("无效的 CSP 类名");
                spider = loader.loadClass("com.github.catvod.spider." + api.substring(4)).asSubclass(Spider.class).getDeclaredConstructor().newInstance();
                spider.siteKey = source.getKey();
                spider.initApi(new SpiderApi());
                spider.init(App.getInstance(), source.getExt());
                spiders.put(source, spider);
            }
        }
        switch (op) {
            case "home": return spider.homeContent(filter);
            case "recommend": return spider.homeVideoContent();
            case "category": return spider.categoryContent(id, page, filter, extend);
            case "search": return spider.searchContent(id, filter);
            case "detail": return spider.detailContent(Collections.singletonList(id));
            case "play":
                playingLoader = loader;
                return spider.playerContent(flag, id, new ArrayList<>(ApiConfig.get().getVipParseFlags()));
            default: throw new IOException("不支持的 CSP 方法：" + op);
        }
    }

    public static JSONObject jsonExt(SourceBean source, String key, LinkedHashMap<String, String> parsers, String url) throws Exception {
        return parse(source, "Json", key, new Class<?>[]{LinkedHashMap.class, String.class}, parsers, url);
    }

    public static JSONObject jsonExtMix(SourceBean source, String key, LinkedHashMap<String, HashMap<String, String>> parsers,
                                        String name, String flag, String url) throws Exception {
        return parse(source, "Mix", key, new Class<?>[]{LinkedHashMap.class, String.class, String.class, String.class}, parsers, name, flag, url);
    }

    private static JSONObject parse(SourceBean source, String prefix, String key, Class<?>[] types, Object... args) throws Exception {
        if (key == null || !key.matches("[A-Za-z0-9_$]+")) throw new IOException("无效的 JAR 解析器名称");
        String name = "com.github.catvod.parser." + prefix + key;
        String global = ApiConfig.get().getSpider();
        String preferred = source != null && source.getJar() != null && !source.getJar().isEmpty() ? source.getJar() : global;
        ClassLoader loader = loader(preferred);
        Class<?> parser;
        try {
            parser = loader.loadClass(name);
        } catch (ClassNotFoundException e) {
            if (preferred.equals(global)) throw e;
            loader = loader(global);
            parser = loader.loadClass(name);
        }
        playingLoader = loader;
        return (JSONObject) invoke(parser.getMethod("parse", types), args);
    }

    public static Object[] proxy(Map<String, String> params) throws Exception {
        ClassLoader loader = playingLoader;
        if (loader == null) throw new IOException("当前没有使用 JAR 的播放请求");
        return (Object[]) invoke(loader.loadClass("com.github.catvod.spider.Proxy").getMethod("proxy", Map.class), params);
    }

    private static Object invoke(Method method, Object... args) throws Exception {
        try {
            return method.invoke(null, args);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception) throw (Exception) cause;
            throw new IOException("JAR 调用失败", cause);
        }
    }

    private static ClassLoader loader(String url) throws Exception {
        if (url == null || url.isEmpty()) throw new IOException("站点未配置 JAR");
        if (!PINS.containsKey(url) && !url.startsWith("file:")) throw new IOException("此 JAR 未经应用验证");
        FutureTask<ClassLoader> next = new FutureTask<>(() -> load(url));
        FutureTask<ClassLoader> task = loaders.putIfAbsent(url, next);
        if (task == null) { task = next; task.run(); }
        try {
            return task.get();
        } catch (ExecutionException e) {
            loaders.remove(url, task);
            Throwable cause = e.getCause();
            if (cause instanceof Exception) throw (Exception) cause;
            throw new IOException("无法初始化 JAR", cause);
        }
    }

    private static ClassLoader load(String url) throws Exception {
        Context app = App.getInstance();
        byte[] jar;
        if (url.startsWith("file:")) {
            // Private, provisioned artifacts only. The HTTP upload/share root is a separate directory.
            File approved = new File(app.getNoBackupFilesDir(), "approved-spiders").getCanonicalFile();
            File file = new File(new URI(url)).getCanonicalFile();
            if (!approved.equals(file.getParentFile()) || !file.isFile()) throw new IOException("JAR 不在应用私有的已批准目录中");
            try (InputStream input = Files.newInputStream(file.toPath())) { jar = read(input, MAX_JAR); }
        } else {
            try (Response response = DOWNLOAD.newCall(new Request.Builder().url(url).build()).execute()) {
                if (!response.isSuccessful() || response.body() == null) throw new IOException("JAR 下载失败：HTTP " + response.code());
                jar = read(response.body().byteStream(), MAX_JAR);
            } catch (javax.net.ssl.SSLPeerUnverifiedException | javax.net.ssl.SSLHandshakeException e) {
                android.util.Log.w("JarSiteRuntime", "站点插件 TLS 校验失败：" + url, e);
                throw new IOException("站点插件下载失败：证书校验未通过", e);
            }
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(jar);
            StringBuilder hex = new StringBuilder(64);
            for (byte b : hash) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
            if (!PINS.get(url).contentEquals(hex)) throw new IOException("JAR 版本的 SHA-256 与已批准版本不匹配");
        }
        List<ByteBuffer> dex = new ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(jar))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.getName().matches("classes(?:[2-9][0-9]*)?\\.dex")) dex.add(ByteBuffer.wrap(read(zip, 32 * 1024 * 1024)));
            }
        }
        if (dex.isEmpty()) throw new IOException("JAR 中没有 Android DEX");
        ClassLoader loader = new InMemoryDexClassLoader(dex.toArray(new ByteBuffer[0]), Spider.class.getClassLoader());
        try {
            invoke(loader.loadClass("com.github.catvod.spider.Init").getMethod("init", Context.class), app);
        } catch (ClassNotFoundException | NoSuchMethodException ignored) {
            // Simple spiders do not declare a shared initializer.
        }
        return loader;
    }

    private static byte[] read(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (count > limit - output.size()) throw new IOException("JAR 文件超出大小限制");
            output.write(buffer, 0, count);
        }
        return output.toByteArray();
    }
}

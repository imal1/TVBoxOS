package com.github.tvbox.osc.api;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.UnknownHostException;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import okhttp3.Dns;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okhttp3.dnsoverhttps.DnsOverHttps;

/** Dedicated transport. No app cookies, credentials, proxies or interceptors. */
public final class ScriptHttp {
    private static final int LIMIT = 2 * 1024 * 1024;
    private static final Set<String> FORBIDDEN = Set.of("authorization", "proxy-authorization", "cookie", "cookie2",
            "host", "connection", "content-length", "transfer-encoding", "upgrade", "trailer", "te", "expect",
            "accept-encoding", "forwarded", "via");
    private static final OkHttpClient TRANSPORT = new OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .callTimeout(10, TimeUnit.SECONDS).build();
    private static final Dns PUBLIC_DNS = new DnsOverHttps.Builder().client(TRANSPORT)
            .url(HttpUrl.get("https://dns.alidns.com/dns-query"))
            .systemDns(host -> List.of(InetAddress.getByName("223.5.5.5"))).includeIPv6(false).build();
    private static final OkHttpClient CLIENT = TRANSPORT.newBuilder().dns(host -> {
                List<InetAddress> addresses = Dns.SYSTEM.lookup(host);
                // VPN fake-IP mode synthesizes 198.18/15. Never connect to that range.
                if (addresses.stream().anyMatch(ScriptHttp::isBenchmarkAddress)) {
                    addresses = PUBLIC_DNS.lookup(host);
                }
                for (InetAddress address : addresses) requirePublic(address);
                return addresses;
            }).build();

    private ScriptHttp() {}

    private static boolean isBenchmarkAddress(InetAddress address) {
        byte[] bytes = address.getAddress();
        return bytes.length == 4 && (bytes[0] & 255) == 198 && (bytes[1] & 254) == 18;
    }

    private static void requirePublic(InetAddress address) throws UnknownHostException {
        byte[] bytes = address.getAddress();
        int a = bytes[0] & 255, b = bytes[1] & 255, c = bytes[2] & 255;
        boolean publicRange;
        if (bytes.length == 4) {
            publicRange = !(a == 0 || a == 10 || a == 127 || a >= 224 || a == 169 && b == 254
                    || a == 172 && b >= 16 && b <= 31 || a == 192 && (b == 168 || b == 0 || b == 2 || b == 88 && c == 99)
                    || a == 100 && b >= 64 && b <= 127 || a == 198 && (b == 18 || b == 19 || b == 51 && c == 100)
                    || a == 203 && b == 0 && c == 113);
        } else {
            // Global unicast only, excluding transition, special-use and documentation ranges.
            publicRange = (a & 224) == 32 && !(a == 32 && (b == 2 || b == 1 && (c < 2 || c == 13 && (bytes[3] & 255) == 184)))
                    && !(a == 63 && b == 255 && (c & 240) == 0);
        }
        if (!publicRange || address.isAnyLocalAddress() || address.isMulticastAddress()) {
            throw new UnknownHostException("脚本仅可访问公网地址");
        }
    }

    static Map<String, String> crossHostHeaders(HttpUrl from, HttpUrl to, Map<String, String> headers) {
        String domain = from.topPrivateDomain();
        return from.isHttps() && to.isHttps() && domain != null && domain.equals(to.topPrivateDomain())
                ? headers : Collections.emptyMap();
    }

    public static byte[] get(String url) throws IOException { return get(url, Collections.emptyMap()); }

    public static byte[] get(String url, Map<String, String> headers) throws IOException {
        return request(url, headers, null);
    }

    public static byte[] post(String url, Map<String, String> headers, byte[] body) throws IOException {
        if (body == null || body.length > 64 * 1024) throw new IOException("脚本请求正文超限");
        return request(url, headers, body);
    }

    private static byte[] request(String url, Map<String, String> headers, byte[] body) throws IOException {
        if (url == null || url.length() > 8192 || headers.size() > 32) throw new IOException("脚本请求超限");
        HttpUrl target = HttpUrl.parse(url);
        for (int hop = 0; hop <= 3; hop++) {
            if (target == null || !target.username().isEmpty() || !target.password().isEmpty()) throw new IOException("无效脚本请求地址");
            // OkHttp may skip Dns.lookup for IP literals. Check these before handing them to OkHttp.
            if (target.host().indexOf(':') >= 0 || target.host().matches("[0-9.]+")) requirePublic(InetAddress.getByName(target.host()));
            Request.Builder request = new Request.Builder().url(target);
            String contentType = "application/x-www-form-urlencoded";
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                String key = entry.getKey().toLowerCase(Locale.ROOT);
                String value = entry.getValue();
                if (key.length() > 100 || value.length() > 2048 || FORBIDDEN.contains(key)
                        || key.startsWith("proxy-") || key.startsWith("x-forwarded-")) throw new IOException("脚本请求头不受支持");
                request.header(key, value);
                if (key.equals("content-type")) contentType = value;
            }
            if (body != null) request.post(RequestBody.create(MediaType.get(contentType), body));
            try (Response response = CLIENT.newCall(request.build()).execute()) {
                if (response.isRedirect()) {
                    String location = response.header("Location");
                    HttpUrl next = location == null ? null : target.resolve(location);
                    if (next == null || !target.scheme().equals(next.scheme()) || target.port() != next.port()
                            || body != null) throw new IOException("脚本请求重定向受限");
                    if (!target.host().equals(next.host())) {
                        if (!next.isHttps()) throw new IOException("脚本跨域重定向需要 HTTPS");
                        // drpy rules sign requests to m.<site> which redirect to www.<site>.
                        headers = crossHostHeaders(target, next, headers);
                    }
                    target = next;
                    continue;
                }
                if (!response.isSuccessful()) throw new IOException("脚本请求 HTTP " + response.code());
                ResponseBody result = response.body();
                if (result == null || result.contentLength() > LIMIT) throw new IOException("脚本响应为空或超限");
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                try (InputStream in = result.byteStream()) {
                    byte[] buffer = new byte[8192];
                    for (int n; (n = in.read(buffer)) != -1;) {
                        if (n > LIMIT - out.size()) throw new IOException("脚本响应超限");
                        out.write(buffer, 0, n);
                    }
                }
                return out.toByteArray();
            }
        }
        throw new IOException("脚本请求重定向次数超限");
    }
}

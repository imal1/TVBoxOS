package com.github.tvbox.osc.api;

import okhttp3.HttpUrl;
import org.junit.Test;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ScriptHttpTest {
    private final HttpUrl source = HttpUrl.get("https://m.sunnafh.com/api");
    private final Map<String, String> headers = Map.of("sign", "rule-signature");

    @Test public void keepsRuleSignatureOnSameSiteHttpsRedirect() {
        assertEquals(headers, ScriptHttp.crossHostHeaders(source, HttpUrl.get("https://www.sunnafh.com/api"), headers));
    }

    @Test public void stripsRuleSignatureAcrossSitesIncludingPrivateSuffixes() {
        assertTrue(ScriptHttp.crossHostHeaders(source, HttpUrl.get("https://sunnafh.com.example.org/api"), headers).isEmpty());
        assertTrue(ScriptHttp.crossHostHeaders(HttpUrl.get("https://one.github.io"), HttpUrl.get("https://two.github.io"), headers).isEmpty());
        assertTrue(ScriptHttp.crossHostHeaders(source, HttpUrl.get("http://www.sunnafh.com/api"), headers).isEmpty());
    }
}

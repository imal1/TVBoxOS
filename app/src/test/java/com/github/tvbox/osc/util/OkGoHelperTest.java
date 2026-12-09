package com.github.tvbox.osc.util;

import org.junit.Test;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okhttp3.logging.HttpLoggingInterceptor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class OkGoHelperTest {
    @Test public void bodyLoggingReadsResponseThroughOkHttp4() throws Exception {
        OkHttpClient.Builder builder = new OkHttpClient.Builder();
        OkGoHelper.addDebugLogging(builder, false);
        assertTrue(builder.interceptors().isEmpty());
        OkGoHelper.addDebugLogging(builder, true);
        HttpLoggingInterceptor logger = (HttpLoggingInterceptor) builder.interceptors().get(0);
        assertEquals(HttpLoggingInterceptor.Level.BODY, logger.getLevel());
        builder.addInterceptor(chain -> new Response.Builder().request(chain.request())
                .protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(ResponseBody.create("电视", MediaType.get("text/plain; charset=utf-8"))).build());
        Request request = new Request.Builder().url("http://localhost/config").build();
        try (Response response = builder.build().newCall(request).execute()) {
            assertEquals("电视", response.body().string());
        }
    }
}

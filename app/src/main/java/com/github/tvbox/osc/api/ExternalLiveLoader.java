package com.github.tvbox.osc.api;

import com.github.tvbox.osc.bean.LiveChannelGroup;
import com.lzy.okgo.OkGo;
import com.lzy.okgo.cache.CacheMode;
import com.lzy.okgo.callback.AbsCallback;
import com.lzy.okgo.model.Response;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import okhttp3.HttpUrl;
import okhttp3.ResponseBody;

public final class ExternalLiveLoader {
    private ExternalLiveLoader() {}

    // OkGo parses on its network workers and delivers the per-URL results on the main thread.
    public static void load(List<String> urls, Object tag, Consumer<List<LiveChannelGroup>> onLoaded) {
        List<List<LiveChannelGroup>> results = new ArrayList<>(Collections.nCopies(urls.size(), null));
        for (int i = 0; i < urls.size(); i++) {
            String url = urls.get(i);
            if (url == null || HttpUrl.parse(url) == null) {
                results.set(i, Collections.emptyList());
                continue;
            }
            final int index = i;
            OkGo.<List<LiveChannelGroup>>get(url).tag(tag).cacheMode(CacheMode.NO_CACHE)
                    .execute(new AbsCallback<List<LiveChannelGroup>>() {
                        @Override
                        public List<LiveChannelGroup> convertResponse(okhttp3.Response response) throws IOException {
                            try (ResponseBody body = response.body()) {
                                if (!response.isSuccessful() || body == null) return Collections.emptyList();
                                return ExternalLivePlaylist.parse(response.request().url(), body.charStream());
                            }
                        }

                        @Override
                        public void onSuccess(Response<List<LiveChannelGroup>> response) {
                            finish(response.body());
                        }

                        @Override
                        public void onError(Response<List<LiveChannelGroup>> response) {
                            finish(Collections.emptyList());
                        }

                        private void finish(List<LiveChannelGroup> groups) {
                            results.set(index, groups);
                            if (results.contains(null)) return;
                            List<LiveChannelGroup> combined = new ArrayList<>();
                            for (List<LiveChannelGroup> playlist : results) combined.addAll(playlist);
                            onLoaded.accept(combined);
                        }
                    });
        }
        if (!results.contains(null)) onLoaded.accept(Collections.emptyList());
    }
}

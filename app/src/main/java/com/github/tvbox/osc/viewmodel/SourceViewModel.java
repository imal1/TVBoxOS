package com.github.tvbox.osc.viewmodel;

import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.github.tvbox.osc.api.AggregateParser;
import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.api.SiteRuntime;
import com.github.tvbox.osc.bean.ParseBean;
import com.github.tvbox.osc.bean.SourceBean;
import com.github.tvbox.osc.ui.compose.player.VodPlaybackCallbacks;
import com.github.tvbox.osc.util.DefaultConfig;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class SourceViewModel extends ViewModel {
    public static final class PlayResult {
        public final VodPlaybackCallbacks.Token token;
        public final JSONObject info;
        public final String error;

        private PlayResult(VodPlaybackCallbacks.Token token, JSONObject info, String error) {
            this.token = token;
            this.info = info;
            this.error = error;
        }
    }

    public MutableLiveData<PlayResult> playResult = new MutableLiveData<>();
    public final MutableLiveData<PlayResult> aggregateResult = new MutableLiveData<>();
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private Future<?> pending;
    private VodPlaybackCallbacks.Token active;

    public void getPlay(String sourceKey, String playFlag, String progressKey, String url, VodPlaybackCallbacks.Token token) {
        SourceBean source = ApiConfig.get().getSource(sourceKey);
        int type = source == null ? -1 : source.getType();
        if (type == 3 || type == 4) {
            submit(token, playResult, () -> {
                JSONObject result = AggregateParser.normalize(new JSONObject(SiteRuntime.play(source, playFlag, url)));
                if (!result.has("parse") && !result.has("jx") && result.optString("playUrl").isEmpty()
                        && DefaultConfig.isVideoFormat(result.getString("url"))) {
                    result.put("parse", 0);
                }
                return withEpisode(result, url, progressKey, playFlag);
            });
            return;
        }
        cancelRequest();
        if (type != 0 && type != 1) {
            playResult.postValue(new PlayResult(token, null, "不支持的站点类型"));
            return;
        }
        try {
            JSONObject result = new JSONObject();
            String playUrl = source.getPlayerUrl() == null ? "" : source.getPlayerUrl().trim();
            result.put("parse", DefaultConfig.isVideoFormat(url) && playUrl.isEmpty() ? 0 : 1);
            result.put("url", url);
            result.put("playUrl", playUrl);
            playResult.postValue(new PlayResult(token, withEpisode(result, url, progressKey, playFlag), null));
        } catch (JSONException e) {
            playResult.postValue(new PlayResult(token, null, e.getMessage()));
        }
    }

    private static JSONObject withEpisode(JSONObject result, String url, String progressKey, String flag) throws JSONException {
        result.put("key", url);
        result.put("proKey", progressKey);
        if (result.isNull("flag")) result.put("flag", flag);
        return result;
    }

    public void getAggregate(SourceBean source, ParseBean parser, String flag, String input, VodPlaybackCallbacks.Token token) {
        List<ParseBean> parsers = new ArrayList<>(ApiConfig.get().getParseBeanList());
        submit(token, aggregateResult, () -> AggregateParser.parse(source, parser, parsers, flag, input));
    }

    private synchronized void submit(VodPlaybackCallbacks.Token token, MutableLiveData<PlayResult> target, Callable<JSONObject> request) {
        cancelRequest();
        active = token;
        pending = io.submit(() -> {
            PlayResult result;
            try {
                result = new PlayResult(token, request.call(), null);
            } catch (Exception | LinkageError e) {
                result = new PlayResult(token, null, e.getMessage());
            }
            // Guard publication too: LiveData coalesces posts before the main thread observes them.
            synchronized (this) {
                if (active == token) {
                    pending = null;
                    target.postValue(result);
                }
            }
        });
    }

    public synchronized void cancelRequest() {
        active = null;
        if (pending != null) {
            pending.cancel(true);
            pending = null;
        }
    }

    @Override
    protected void onCleared() {
        cancelRequest();
        io.shutdownNow();
    }
}

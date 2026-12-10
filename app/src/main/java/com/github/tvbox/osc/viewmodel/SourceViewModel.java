package com.github.tvbox.osc.viewmodel;

import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.bean.SourceBean;
import com.github.tvbox.osc.ui.compose.player.VodPlaybackCallbacks;
import com.github.tvbox.osc.util.DefaultConfig;
import org.json.JSONObject;

public class SourceViewModel extends ViewModel {
    public static final class PlayResult {
        public final VodPlaybackCallbacks.Token token;
        public final JSONObject info;

        PlayResult(VodPlaybackCallbacks.Token token, JSONObject info) {
            this.token = token;
            this.info = info;
        }
    }

    public MutableLiveData<PlayResult> playResult = new MutableLiveData<>();

    public void getPlay(String sourceKey, String playFlag, String progressKey, String url, VodPlaybackCallbacks.Token token) {
        SourceBean sourceBean = ApiConfig.get().getSource(sourceKey);
        int type = sourceBean != null ? sourceBean.getType() : -1;
        if (type == 0 || type == 1) {
            JSONObject result = new JSONObject();
            try {
                result.put("key", url);
                result.put("proKey", progressKey);
                String playUrl = sourceBean.getPlayerUrl().trim();
                if (DefaultConfig.isVideoFormat(url) && playUrl.isEmpty()) {
                    result.put("parse", 0);
                    result.put("url", url);
                } else {
                    result.put("parse", 1);
                    result.put("url", url);
                }
                result.put("playUrl", playUrl);
                result.put("flag", playFlag);
                playResult.postValue(new PlayResult(token, result));
            } catch (Throwable th) {
                th.printStackTrace();
                playResult.postValue(new PlayResult(token, null));
            }
        } else {
            playResult.postValue(new PlayResult(token, null));
        }
    }
}

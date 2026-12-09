package com.github.tvbox.osc.bean;

import com.github.tvbox.osc.util.HawkConfig;
import com.github.tvbox.osc.util.PlayerHelper;
import com.github.tvbox.osc.util.PlayerType;
import com.orhanobut.hawk.Hawk;

import org.json.JSONException;
import org.json.JSONObject;

import xyz.doikki.videoplayer.player.VideoView;

public class LivePlayerManager {
    private int defaultPlayer, defaultRender, defaultScale;
    private JSONObject current;

    public void init(VideoView videoView) {
        defaultPlayer = Hawk.get(HawkConfig.PLAY_TYPE, PlayerType.MEDIA3);
        defaultRender = Hawk.get(HawkConfig.PLAY_RENDER, 0);
        defaultScale = Hawk.get(HawkConfig.PLAY_SCALE, 0);
        getDefaultLiveChannelPlayer(videoView);
    }

    private JSONObject config(int type, int render, int scale) {
        JSONObject config = new JSONObject();
        try {
            config.put("pl", type == PlayerType.SYSTEM ? PlayerType.SYSTEM : PlayerType.MEDIA3);
            config.put("pr", render);
            config.put("sc", scale);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return config;
    }

    private void apply(VideoView videoView, JSONObject selected) {
        if (current != null && current.optInt("pl") == selected.optInt("pl")
                && current.optInt("pr") == selected.optInt("pr")) {
            videoView.setScreenScaleType(selected.optInt("sc"));
        } else {
            PlayerHelper.updateCfg(videoView, selected);
        }
        current = selected;
    }

    public void getDefaultLiveChannelPlayer(VideoView videoView) {
        apply(videoView, config(defaultPlayer, defaultRender, defaultScale));
    }

    public void getLiveChannelPlayer(VideoView videoView, String channelName) {
        JSONObject saved = Hawk.get(channelName, null);
        if (saved == null) {
            getDefaultLiveChannelPlayer(videoView);
            return;
        }
        apply(videoView, config(saved.optInt("pl", PlayerType.MEDIA3),
                saved.optInt("pr", defaultRender), saved.optInt("sc", defaultScale)));
    }

    public int getLivePlayerType() {
        return current.optInt("pl");
    }

    public int getLivePlayerScale() {
        return current.optInt("sc");
    }

    private void save(String channelName) {
        if (current.toString().equals(config(defaultPlayer, defaultRender, defaultScale).toString())) {
            Hawk.delete(channelName);
        } else {
            Hawk.put(channelName, current);
        }
    }

    public void changeLivePlayerType(VideoView videoView, int playerType, String channelName) {
        apply(videoView, config(playerType, current.optInt("pr"), getLivePlayerScale()));
        save(channelName);
    }

    public void changeLivePlayerScale(VideoView videoView, int scale, String channelName) {
        apply(videoView, config(getLivePlayerType(), current.optInt("pr"), scale));
        save(channelName);
    }
}

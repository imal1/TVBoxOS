package com.github.tvbox.osc.bean;

import com.github.tvbox.osc.util.HawkConfig;
import com.github.tvbox.osc.util.PlayerHelper;
import com.github.tvbox.osc.util.PlayerType;
import com.github.tvbox.osc.data.RoomAccess;
import com.orhanobut.hawk.Hawk;

import org.json.JSONException;
import org.json.JSONObject;

import xyz.doikki.videoplayer.player.VideoView;

public class LivePlayerManager {
    private int defaultPlayer, defaultRender, defaultScale;
    // Config objects are replaced on every edit. Queued writes retain their original snapshot.
    private final java.util.Map<String, JSONObject> accepted = new java.util.HashMap<>();
    private JSONObject current;
    private VideoView configuredView;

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
        if (configuredView == videoView && current != null && current.optInt("pl") == selected.optInt("pl")
                && current.optInt("pr") == selected.optInt("pr")) {
            videoView.setScreenScaleType(selected.optInt("sc"));
        } else {
            PlayerHelper.updateCfg(videoView, selected);
        }
        configuredView = videoView;
        current = selected;
    }

    public void getDefaultLiveChannelPlayer(VideoView videoView) {
        apply(videoView, config(defaultPlayer, defaultRender, defaultScale));
    }

    public void getLiveChannelPlayer(VideoView videoView, String channelName) {
        JSONObject saved = accepted.get(channelName);
        if (saved == null) saved = Hawk.get(channelName, null);
        if (saved == null) {
            getDefaultLiveChannelPlayer(videoView);
            return;
        }
        apply(videoView, config(saved.optInt("pl", PlayerType.MEDIA3),
                saved.optInt("pr", defaultRender), saved.optInt("sc", defaultScale)));
    }

    public void applyCurrentChannelPlayer(VideoView videoView) {
        apply(videoView, current);
    }

    public int getLivePlayerType() {
        return current.optInt("pl");
    }

    public int getLivePlayerScale() {
        return current.optInt("sc");
    }

    private void save(String channelName) {
        accepted.put(channelName, current);
        if (current.toString().equals(config(defaultPlayer, defaultRender, defaultScale).toString())) {
            RoomAccess.removePreference(channelName);
        } else {
            RoomAccess.savePreference(channelName, current);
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

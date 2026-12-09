package com.github.tvbox.osc.util;

import com.github.tvbox.osc.player.render.SurfaceRenderViewFactory;
import com.orhanobut.hawk.Hawk;

import org.json.JSONObject;

import xyz.doikki.videoplayer.exo.ExoMediaPlayerFactory;
import xyz.doikki.videoplayer.player.AndroidMediaPlayerFactory;
import xyz.doikki.videoplayer.player.VideoView;
import xyz.doikki.videoplayer.render.TextureRenderViewFactory;

public class PlayerHelper {
    public static void updateCfg(VideoView videoView, JSONObject config) {
        int playerType = PlayerType.normalize(config.optInt("pl", PlayerType.MEDIA3));
        videoView.setPlayerFactory(playerType == PlayerType.SYSTEM
                ? AndroidMediaPlayerFactory.create() : ExoMediaPlayerFactory.create());
        int renderType = config.optInt("pr", Hawk.get(HawkConfig.PLAY_RENDER, 0));
        videoView.setRenderViewFactory(renderType == 1
                ? SurfaceRenderViewFactory.create() : TextureRenderViewFactory.create());
        videoView.setScreenScaleType(config.optInt("sc", Hawk.get(HawkConfig.PLAY_SCALE, 0)));
    }

    public static String getPlayerName(int playerType) {
        switch (PlayerType.normalize(playerType)) {
            case PlayerType.SYSTEM: return "系统播放器";
            case PlayerType.MX: return "MXPlayer";
            case PlayerType.REEX: return "Reex";
            default: return "Media3";
        }
    }

    public static String getRenderName(int renderType) {
        if (renderType == 1) {
            return "SurfaceView";
        } else {
            return "TextureView";
        }
    }

    public static String getScaleName(int screenScaleType) {
        String scaleText = "默认";
        switch (screenScaleType) {
            case VideoView.SCREEN_SCALE_DEFAULT:
                scaleText = "默认";
                break;
            case VideoView.SCREEN_SCALE_16_9:
                scaleText = "16:9";
                break;
            case VideoView.SCREEN_SCALE_4_3:
                scaleText = "4:3";
                break;
            case VideoView.SCREEN_SCALE_MATCH_PARENT:
                scaleText = "填充";
                break;
            case VideoView.SCREEN_SCALE_ORIGINAL:
                scaleText = "原始";
                break;
            case VideoView.SCREEN_SCALE_CENTER_CROP:
                scaleText = "裁剪";
                break;
        }
        return scaleText;
    }
}

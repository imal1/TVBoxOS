package com.github.tvbox.osc.ui.activity;

import android.annotation.TargetApi;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.compose.ui.platform.ComposeView;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;

import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.bean.ParseBean;
import com.github.tvbox.osc.bean.SourceBean;
import com.github.tvbox.osc.bean.VodInfo;
import com.github.tvbox.osc.cache.CacheManager;
import com.github.tvbox.osc.data.RoomAccess;
import com.github.tvbox.osc.event.RefreshEvent;
import com.github.tvbox.osc.player.thirdparty.MXPlayer;
import com.github.tvbox.osc.player.thirdparty.ReexPlayer;
import com.github.tvbox.osc.ui.compose.player.VodEngineBridgeController;
import com.github.tvbox.osc.ui.compose.player.VodOverlayMode;
import com.github.tvbox.osc.ui.compose.player.VodEpisodeProgress;
import com.github.tvbox.osc.ui.compose.player.VodEpisodeSelection;
import com.github.tvbox.osc.ui.compose.player.VodLineChoice;
import com.github.tvbox.osc.ui.compose.player.VodPlaybackCallbacks;
import com.github.tvbox.osc.ui.compose.player.VodParseChoice;
import com.github.tvbox.osc.ui.compose.player.VodPlayerCommand;
import com.github.tvbox.osc.ui.compose.player.VodPlayerConfigSnapshot;
import com.github.tvbox.osc.ui.compose.player.VodPlayerOverlayHost;
import com.github.tvbox.osc.ui.compose.player.VodPlayerStateMachine;
import com.github.tvbox.osc.util.AdBlocker;
import com.github.tvbox.osc.util.AppManager;
import com.github.tvbox.osc.util.DefaultConfig;
import com.github.tvbox.osc.util.HawkConfig;
import com.github.tvbox.osc.util.LOG;
import com.github.tvbox.osc.util.MD5;
import com.github.tvbox.osc.util.PlayerHelper;
import com.github.tvbox.osc.util.PlayerType;
import com.github.tvbox.osc.viewmodel.SourceViewModel;
import com.lzy.okgo.OkGo;
import com.lzy.okgo.callback.AbsCallback;
import com.lzy.okgo.model.HttpHeaders;
import com.lzy.okgo.model.Response;
import com.orhanobut.hawk.Hawk;

import org.greenrobot.eventbus.EventBus;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import xyz.doikki.videoplayer.player.VideoView;

/**
 * Standalone VOD Player Activity:
 * Native dkplayer VideoView (Media3 / System / external MX & Reex) underneath,
 * pure solid/gradient Compose for TV control overlay on top (ZERO Haze blur).
 */
public class PlayActivity extends ComponentActivity {
    private static final int MSG_SNIFF_TIMEOUT = 100;
    private Float appliedSpeed;
    private static final int MSG_OVERLAY_TICK = 102;

    private VideoView mVideoView;
    private VodEngineBridgeController mBridgeController;
    private VodPlayerStateMachine mStateMachine;
    private VodPlayerOverlayHost mOverlayHost;
    private SourceViewModel sourceViewModel;
    private Handler mHandler;

    private VodInfo mVodInfo;
    private JSONObject mVodPlayerCfg;
    private String sourceKey;
    private SourceBean sourceBean;
    private boolean mxInstalled = false;
    private boolean reexInstalled = false;
    private final VodPlaybackCallbacks callbacks = new VodPlaybackCallbacks(
            action -> {
                Handler handler = mHandler;
                if (handler != null) {
                    handler.post(action);
                } else {
                    new Handler(Looper.getMainLooper()).post(action);
                }
            },
            () -> !isFinishing() && !isDestroyed());
    private VodPlaybackCallbacks.Token token;
    private boolean replayFromStart;
    private boolean resumed;
    private Runnable pendingStart;
    private String legacyProgressKey;
    private long activePlaySessionId = 0L;
    private int autoRetryCount = 0;

    private String playSubtitle;
    private String progressKey;
    private String webUrl;

    private WebView mSysWebView;
    private final Object parseTag = new Object();

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (com.github.tvbox.osc.ui.compose.TvMainActivity.awaitStartup(this)) return;
        AppManager.getInstance().addActivity(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        mStateMachine = new VodPlayerStateMachine();
        mxInstalled = MXPlayer.getPackageInfo() != null;
        reexInstalled = ReexPlayer.getPackageInfo() != null;

        initHandler();
        initViews();
        initBackHandler();
        initViewModel();
        initData();
    }

    private void initHandler() {
        mHandler = new Handler(Looper.getMainLooper(), new Handler.Callback() {
            @Override
            public boolean handleMessage(@NonNull Message msg) {
                switch (msg.what) {
                    case MSG_SNIFF_TIMEOUT:
                        if (callbacks.accepts((VodPlaybackCallbacks.Token) msg.obj)) {
                            stopParse();
                            errorWithRetry("嗅探超时", false);
                        }
                        return true;
                    case MSG_OVERLAY_TICK:
                        mStateMachine.onTick(SystemClock.elapsedRealtime());
                        renderOverlay();
                        if (resumed && !isFinishing() && !isDestroyed()) {
                            mHandler.sendEmptyMessageDelayed(MSG_OVERLAY_TICK, 500L);
                        }
                        return true;
                }
                return false;
            }
        });
    }

    void onRenderingInfo(VideoView producer, int what) {
        if (what == xyz.doikki.videoplayer.player.AbstractPlayer.MEDIA_INFO_RENDERING_START
                && !producer.hasRenderedFirstFrame()) {
            replayFromStart = false;
            autoRetryCount = 0;
        }
    }

    private VideoView createVideoView() {
        return new VideoView(this) {
            @Override public void onInfo(int what, int extra) {
                onRenderingInfo(this, what);
                super.onInfo(what, extra);
            }

            @Override protected void setInitOptions() {
                super.setInitOptions();
                mMediaPlayer.setPlayerEventListener(callbacks.engineListener(token, this));
            }
        };
    }

    private void initViews() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        mVideoView = createVideoView();
        mVideoView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(mVideoView);

        ComposeView overlayView = new ComposeView(this);
        overlayView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(overlayView);

        setContentView(root);

        View decor = getWindow().getDecorView();
        decor.post(() -> {
            if (decor.getWindowInsetsController() != null) {
                decor.getWindowInsetsController().hide(WindowInsets.Type.systemBars());
            }
        });

        mOverlayHost = new VodPlayerOverlayHost(new VodPlayerOverlayHost.Actions() {
            @Override
            public void onTogglePlayPause() {
                togglePlayPause();
            }

            @Override
            public void onSeekStep(int direction) {
                executeCommand(mStateMachine.onSeekStep(direction, SystemClock.elapsedRealtime()));
                renderOverlay();
            }

            @Override
            public boolean onTimelineConfirm(boolean seeking) {
                boolean next = mStateMachine.onTimelineConfirm(seeking, SystemClock.elapsedRealtime());
                renderOverlay();
                return next;
            }

            @Override
            public void onRetry() {
                autoRetryCount = 0;
                play(replayFromStart);
            }

            @Override
            public void onPlayPrev() {
                playPrevious();
            }

            @Override
            public void onPlayNext() {
                playNext();
            }

            @Override
            public void onReplay() {
                replayEpisode();
            }

            @Override
            public void onCycleScale() {
                executeCommands(mStateMachine.cycleScale(SystemClock.elapsedRealtime()));
                renderOverlay();
            }

            @Override
            public void onCycleSpeed() {
                executeCommands(mStateMachine.cycleSpeed(SystemClock.elapsedRealtime()));
                renderOverlay();
            }

            @Override
            public void onCyclePlayer() {
                executeCommands(mStateMachine.cyclePlayerType(SystemClock.elapsedRealtime()));
                renderOverlay();
            }

            @Override
            public void onCycleSkipStart() {
                executeCommands(mStateMachine.cycleSkipStart(SystemClock.elapsedRealtime()));
                renderOverlay();
            }

            @Override
            public void onCycleSkipEnd() {
                executeCommands(mStateMachine.cycleSkipEnd(SystemClock.elapsedRealtime()));
                renderOverlay();
            }

            @Override public void onDecreaseSkipStart() {
                executeCommands(mStateMachine.decreaseSkipStart(SystemClock.elapsedRealtime()));
                renderOverlay();
            }

            @Override public void onDecreaseSkipEnd() {
                executeCommands(mStateMachine.decreaseSkipEnd(SystemClock.elapsedRealtime()));
                renderOverlay();
            }

            @Override public void onSelectEpisode(@NonNull String line, int index) {
                List<VodInfo.VodSeries> episodes = mVodInfo.seriesMap.get(line);
                if (episodes == null || index < 0 || index >= episodes.size()) return;
                mVodInfo.playFlag = line;
                mVodInfo.playIndex = index;
                autoRetryCount = 0;
                play();
            }

            @Override
            public void onCycleSkipStep() {
                executeCommands(mStateMachine.cycleSkipStep(SystemClock.elapsedRealtime()));
                renderOverlay();
            }

            @Override
            public void onSelectParse(@NonNull String parseName) {
                executeCommand(mStateMachine.selectParse(parseName, SystemClock.elapsedRealtime()));
                renderOverlay();
            }

            @Override
            public void onToggleTools() {
                mStateMachine.toggleMenu(SystemClock.elapsedRealtime());
                renderOverlay();
            }

            @Override
            public void onInteraction() {
                mStateMachine.touchInteraction(SystemClock.elapsedRealtime());
            }
        });
        mOverlayHost.attachTo(overlayView);

        mBridgeController = new VodEngineBridgeController(this);
        mBridgeController.setCanChangePosition(false);
        mBridgeController.setEnableInNormal(true);
        mBridgeController.setGestureEnabled(true);
        mVideoView.setVideoController(mBridgeController);
    }

    public static boolean isVodPlayingState(int playState, boolean enginePlaying) {
        return playState == VideoView.STATE_PLAYING
                || (playState == VideoView.STATE_BUFFERED && enginePlaying);
    }

    public static boolean isVodPausedState(int playState, boolean enginePlaying) {
        return playState == VideoView.STATE_PAUSED
                || (playState == VideoView.STATE_BUFFERED && !enginePlaying);
    }

    void bindEngineCallbacks(VodPlaybackCallbacks.Token engine) {
        appliedSpeed = null;
        mBridgeController.setCallbacks(new VodEngineBridgeController.Callbacks() {
            @Override
            public void onPlayStateChanged(int playState) {
                if (!callbacks.accepts(engine)) return;
                long now = SystemClock.elapsedRealtime();
                boolean enginePlaying = mVideoView != null && mVideoView.isPlaying();
                if (enginePlaying && (playState == VideoView.STATE_PLAYING || playState == VideoView.STATE_BUFFERED)) {
                    applySpeedWhilePlaying(mStateMachine.getState().getConfig().getSpeed());
                }
                boolean rendered = mVideoView != null && mVideoView.hasRenderedFirstFrame();
                boolean isPlaying = rendered && isVodPlayingState(playState, enginePlaying);
                boolean isPaused = rendered && isVodPausedState(playState, enginePlaying);
                boolean isBuffering = playState == VideoView.STATE_BUFFERING || playState == VideoView.STATE_PREPARING
                        || (!rendered && (playState == VideoView.STATE_PREPARED || playState == VideoView.STATE_BUFFERED
                        || playState == VideoView.STATE_PLAYING || playState == VideoView.STATE_PAUSED));
                boolean isCompleted = playState == VideoView.STATE_PLAYBACK_COMPLETED;
                boolean isError = playState == VideoView.STATE_ERROR;

                if (isError) {
                    errorWithRetry("视频播放出错", false);
                    return;
                }
                VodPlayerCommand cmd = mStateMachine.onEnginePlayStateChanged(
                        isPlaying,
                        isPaused,
                        isBuffering,
                        isCompleted,
                        false,
                        now,
                        engine.session
                );
                renderOverlay();
                executeCommand(cmd);
            }

            @Override
            public void onProgressChanged(long durationMs, long positionMs, int bufferedPercent) {
                if (!callbacks.accepts(engine)) return;
                VodPlayerCommand cmd = mStateMachine.onProgressUpdate(
                        positionMs,
                        durationMs,
                        bufferedPercent,
                        engine.session
                );
                renderOverlay();
                executeCommand(cmd);
            }

            @Override
            public void onSingleTap() {
                if (!callbacks.accepts(engine)) return;
                if (mStateMachine.getState().getOverlayMode() == VodOverlayMode.Hidden) {
                    mStateMachine.showControls(SystemClock.elapsedRealtime());
                } else {
                    mStateMachine.hideOverlay();
                }
                renderOverlay();
            }
        });

    }

    private void replayEpisode() {
        autoRetryCount = 0;
        play(true);
    }

    private void initBackHandler() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                VodPlayerCommand cmd = mStateMachine.onBackPressed(SystemClock.elapsedRealtime());
                renderOverlay();
                if (cmd instanceof VodPlayerCommand.ExitActivity) {
                    finish();
                }
            }
        });
    }

    private void renderOverlay() {
        if (mOverlayHost != null && mStateMachine != null) {
            mOverlayHost.render(mStateMachine.getState());
        }
    }

    private void executeCommands(@Nullable List<? extends VodPlayerCommand> commands) {
        if (commands == null) return;
        for (VodPlayerCommand cmd : commands) {
            executeCommand(cmd);
        }
    }

    void executeCommand(@Nullable VodPlayerCommand cmd) {
        if (cmd == null) return;
        if (cmd instanceof VodPlayerCommand.TogglePlayPause) {
            togglePlayPause();
        } else if (cmd instanceof VodPlayerCommand.SeekTo) {
            long targetMs = ((VodPlayerCommand.SeekTo) cmd).getPositionMs();
            if (mVideoView != null && mBridgeController.isPlaybackActive()) {
                mVideoView.seekTo(targetMs);
            }
        } else if (cmd instanceof VodPlayerCommand.PlayPrev) {
            playPrevious();
        } else if (cmd instanceof VodPlayerCommand.PlayNext) {
            boolean rmProgress = ((VodPlayerCommand.PlayNext) cmd).getRemoveProgress();
            String preProgressKey = progressKey;
            playNext();
            if (rmProgress && preProgressKey != null) {
                CacheManager.save(MD5.string2MD5(preProgressKey), 0L);
            }
        } else if (cmd instanceof VodPlayerCommand.Retry) {
            autoRetryCount = 0;
            play(replayFromStart);
        } else if (cmd instanceof VodPlayerCommand.ApplyScale) {
            int sc = ((VodPlayerCommand.ApplyScale) cmd).getScaleType();
            if (mVideoView != null) {
                mVideoView.setScreenScaleType(sc);
            }
        } else if (cmd instanceof VodPlayerCommand.ApplySpeed) {
            float sp = ((VodPlayerCommand.ApplySpeed) cmd).getSpeed();
            applySpeedWhilePlaying(sp);
        } else if (cmd instanceof VodPlayerCommand.SwitchPlayer) {
            autoRetryCount = 0;
            play(replayFromStart);
        } else if (cmd instanceof VodPlayerCommand.SelectParse) {
            String name = ((VodPlayerCommand.SelectParse) cmd).getParseName();
            for (ParseBean pb : ApiConfig.get().getParseBeanList()) {
                if (name.equals(pb.getName())) {
                    ApiConfig.get().setDefaultParse(pb);
                    autoRetryCount = 0;
                    doParse(pb);
                    break;
                }
            }
        } else if (cmd instanceof VodPlayerCommand.PersistConfig) {
            syncStateConfigToJsonAndNotify();
        } else if (cmd instanceof VodPlayerCommand.PersistStepSec) {
            RoomAccess.savePreference(HawkConfig.PLAY_TIME_STEP, ((VodPlayerCommand.PersistStepSec) cmd).getStepSec());
        } else if (cmd instanceof VodPlayerCommand.ExitActivity) {
            finish();
        }
    }

    private void togglePlayPause() {
        if (mVideoView == null) return;
        if (mVideoView.isPlaying()) {
            mVideoView.pause();
        } else if (mBridgeController.isPlaybackActive()) {
            mVideoView.start();
        }
        mStateMachine.touchInteraction(SystemClock.elapsedRealtime());
        renderOverlay();
    }

    private void syncStateConfigToJsonAndNotify() {
        if (mVodPlayerCfg == null || mVodInfo == null) return;
        VodPlayerConfigSnapshot cfg = mStateMachine.getState().getConfig();
        try {
            mVodPlayerCfg.put("pl", cfg.getPlayerType());
            mVodPlayerCfg.put("pr", cfg.getRenderType());
            mVodPlayerCfg.put("sc", cfg.getScaleType());
            mVodPlayerCfg.put("sp", (double) cfg.getSpeed());
            mVodPlayerCfg.put("st", cfg.getSkipStartSec());
            mVodPlayerCfg.put("et", cfg.getSkipEndSec());
        } catch (JSONException e) {
            e.printStackTrace();
        }
        mVodInfo.playerCfg = mVodPlayerCfg.toString();
        EventBus.getDefault().post(new RefreshEvent(RefreshEvent.TYPE_REFRESH, mVodPlayerCfg));
    }

    private void applySpeedWhilePlaying(float speed) {
        if (!resumed || mVideoView == null || !mVideoView.isPlaying()) return;
        if (appliedSpeed == null || appliedSpeed != speed) {
            mVideoView.setSpeed(speed);
            appliedSpeed = speed;
        }
    }

    private void setTip(String msg, boolean loading, boolean err) {
        if (err) {
            mStateMachine.onError(msg, activePlaySessionId);
        } else if (loading) {
            mStateMachine.onLoadingTip(msg, activePlaySessionId);
        } else {
            mStateMachine.setToast(msg);
        }
        renderOverlay();
    }

    private void errorWithRetry(String err, boolean finish) {
        if (!autoRetry()) {
            runOnUiThread(() -> {
                if (finish) {
                    Toast.makeText(PlayActivity.this, err, Toast.LENGTH_SHORT).show();
                    finish();
                } else {
                    setTip(err, false, true);
                }
            });
        }
    }

    private void playUrl(VodPlaybackCallbacks.Token request, String url, HashMap<String, String> headers) {
        callbacks.dispatch(request, () -> {
            if (!resumed) {
                pendingStart = () -> playUrl(request, url, headers);
                return;
            }
            stopParse();
            if (mVideoView == null) return;
            token = callbacks.begin(request.session);
            mBridgeController.stopProgress();
            mVideoView.release();
            bindEngineCallbacks(token);
            try {
                int playerType = mVodPlayerCfg.getInt("pl");
                if (playerType >= 10) {
                    VodInfo.VodSeries vs = currentSeries();
                    String playTitle = mVodInfo.name + (vs != null ? " " + vs.name : "");
                    setTip("正在调用外部播放器 " + PlayerHelper.getPlayerName(playerType), true, false);
                    boolean callResult = false;
                    switch (playerType) {
                        case 10:
                            callResult = MXPlayer.run(PlayActivity.this, url, playTitle, playSubtitle, headers);
                            break;
                        case 11:
                            callResult = ReexPlayer.run(PlayActivity.this, url, playTitle, playSubtitle, headers);
                            break;
                    }
                    setTip("调用外部播放器 " + PlayerHelper.getPlayerName(playerType) + (callResult ? " 成功" : " 失败"), callResult, !callResult);
                    return;
                }
            } catch (JSONException e) {
                e.printStackTrace();
            }

            PlayerHelper.updateCfg(mVideoView, mVodPlayerCfg);
            final VodPlaybackCallbacks.Token engineToken = token;
            final String pKey = progressKey;
            final String lKey = legacyProgressKey;
            final boolean replay = replayFromStart;
            final String cacheKey = MD5.string2MD5(pKey);
            CacheManager.preloadEpisodeProgress(
                    cacheKey, MD5.string2MD5(lKey), MD5.string2MD5(url), replay,
                    position -> callbacks.dispatch(engineToken, () ->
                            startInternalPlayback(engineToken, url, headers, pKey, cacheKey, replay, position)),
                    error -> callbacks.dispatch(engineToken, () -> {
                        android.util.Log.e("PlayActivity", "Failed to read playback progress", error);
                        setTip("读取播放进度失败，请重新加载", false, true);
                    })
            );
        });
    }

    private void startInternalPlayback(
            VodPlaybackCallbacks.Token engineToken,
            String url,
            HashMap<String, String> headers,
            String pKey,
            String cacheKey,
            boolean replay,
            long position
    ) {
        if (!callbacks.accepts(engineToken)) return;
        if (!resumed) {
            pendingStart = () -> startInternalPlayback(engineToken, url, headers, pKey, cacheKey, replay, position);
            return;
        }
        if (mVideoView == null) return;
        mVideoView.setProgressManager(new VodEpisodeProgress(
                position,
                mVodPlayerCfg.optInt("st", 0) * 1000L,
                replay,
                progress -> CacheManager.save(cacheKey, progress)
        ));
        mVideoView.setProgressKey(pKey);
        if (headers != null) {
            mVideoView.setUrl(url, headers);
        } else {
            mVideoView.setUrl(url);
        }
        mVideoView.start();
    }

    private void initViewModel() {
        sourceViewModel = new ViewModelProvider(this).get(SourceViewModel.class);
        sourceViewModel.playResult.observe(this, new Observer<SourceViewModel.PlayResult>() {
            @Override
            public void onChanged(SourceViewModel.PlayResult result) {
                if (result == null || !callbacks.accepts(result.token)) return;
                JSONObject info = result.info;
                if (info != null) {
                    try {
                        boolean parse = info.optString("parse", "1").equals("1");
                        boolean jx = info.optString("jx", "0").equals("1");
                        playSubtitle = info.optString("subt", "");
                        String playUrl = info.optString("playUrl", "");
                        String flag = info.optString("flag");
                        String url = info.getString("url");
                        HashMap<String, String> headers = null;
                        if (info.has("header")) {
                            try {
                                JSONObject hds = new JSONObject(info.getString("header"));
                                Iterator<String> keys = hds.keys();
                                while (keys.hasNext()) {
                                    String key = keys.next();
                                    if (headers == null) {
                                        headers = new HashMap<>();
                                    }
                                    headers.put(key, hds.getString(key));
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                        if (parse || jx) {
                            boolean userJxList = (playUrl.isEmpty() && ApiConfig.get().getVipParseFlags().contains(flag)) || jx;
                            initParse(flag, userJxList, playUrl, url);
                        } else {
                            updateParseRow(false, null);
                            playUrl(result.token, playUrl + url, headers);
                        }
                    } catch (Throwable th) {
                        errorWithRetry("获取播放信息错误", true);
                    }
                } else {
                    errorWithRetry("获取播放信息错误", true);
                }
            }
        });
    }

    private void initData() {
        Intent intent = getIntent();
        if (intent != null && intent.getExtras() != null) {
            Bundle bundle = intent.getExtras();
            mVodInfo = (VodInfo) bundle.getSerializable("VodInfo");
            sourceKey = bundle.getString("sourceKey");
            sourceBean = ApiConfig.get().getSource(sourceKey);
            if (mVodInfo == null || currentSeries() == null) {
                Toast.makeText(this, "缺少播放信息", Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
            initPlayerCfg();
            play();
        } else {
            finish();
        }
    }

    @Nullable
    private VodInfo.VodSeries currentSeries() {
        if (mVodInfo == null || mVodInfo.seriesMap == null || mVodInfo.playFlag == null) return null;
        List<VodInfo.VodSeries> list = mVodInfo.seriesMap.get(mVodInfo.playFlag);
        if (list == null || mVodInfo.playIndex < 0 || mVodInfo.playIndex >= list.size()) return null;
        return list.get(mVodInfo.playIndex);
    }

    private void initPlayerCfg() {
        try {
            mVodPlayerCfg = new JSONObject(mVodInfo.playerCfg);
        } catch (Throwable th) {
            mVodPlayerCfg = new JSONObject();
        }
        try {
            int defaultType = Hawk.get(HawkConfig.PLAY_TYPE, PlayerType.MEDIA3);
            mVodPlayerCfg.put("pl", PlayerType.forVod(!TextUtils.isEmpty(mVodInfo.playerCfg),
                    mVodPlayerCfg.opt("pl"), defaultType));
            if (!mVodPlayerCfg.has("pr")) {
                mVodPlayerCfg.put("pr", Hawk.get(HawkConfig.PLAY_RENDER, 0));
            }
            if (!mVodPlayerCfg.has("sc")) {
                mVodPlayerCfg.put("sc", Hawk.get(HawkConfig.PLAY_SCALE, 0));
            }
            if (!mVodPlayerCfg.has("sp")) {
                mVodPlayerCfg.put("sp", 1.0f);
            }
            if (!mVodPlayerCfg.has("st")) {
                mVodPlayerCfg.put("st", 0);
            }
            if (!mVodPlayerCfg.has("et")) {
                mVodPlayerCfg.put("et", 0);
            }
        } catch (Throwable ignored) {
        }

        mStateMachine.updateConfig(new VodPlayerConfigSnapshot(
                mVodPlayerCfg.optInt("pl", PlayerType.MEDIA3),
                mVodPlayerCfg.optInt("pr", 0),
                mVodPlayerCfg.optInt("sc", 0),
                (float) mVodPlayerCfg.optDouble("sp", 1.0),
                mVodPlayerCfg.optInt("st", 0),
                mVodPlayerCfg.optInt("et", 0),
                Hawk.get(HawkConfig.PLAY_TIME_STEP, 5),
                mxInstalled,
                reexInstalled
        ));
        renderOverlay();
    }

    private void updateParseRow(boolean show, @Nullable ParseBean selected) {
        List<VodParseChoice> choices = new ArrayList<>();
        if (show) {
            List<ParseBean> parseBeans = ApiConfig.get().getParseBeanList();
            String selectedName = selected != null ? selected.getName()
                    : (ApiConfig.get().getDefaultParse() != null ? ApiConfig.get().getDefaultParse().getName() : null);
            if (parseBeans != null) {
                for (ParseBean pb : parseBeans) {
                    if (pb != null && !TextUtils.isEmpty(pb.getName())) {
                        choices.add(new VodParseChoice(pb.getName(), pb.getName().equals(selectedName)));
                    }
                }
            }
        }
        mStateMachine.updateParseOptions(show, choices);
        renderOverlay();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (mStateMachine == null) return super.dispatchKeyEvent(event);
        if (event != null && event.getAction() == KeyEvent.ACTION_DOWN) {
            int keyCode = event.getKeyCode();
            VodOverlayMode mode = mStateMachine.getState().getOverlayMode();

            if (keyCode == KeyEvent.KEYCODE_MENU) {
                mStateMachine.toggleMenu(SystemClock.elapsedRealtime());
                renderOverlay();
                return true;
            }

            if (mode == VodOverlayMode.Hidden) {
                switch (keyCode) {
                    case KeyEvent.KEYCODE_DPAD_CENTER:
                    case KeyEvent.KEYCODE_ENTER:
                    case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                        executeCommand(mStateMachine.onCenterPressedWhenHidden(SystemClock.elapsedRealtime()));
                        renderOverlay();
                        return true;
                    case KeyEvent.KEYCODE_DPAD_LEFT:
                        executeCommand(mStateMachine.onSeekStep(-1, SystemClock.elapsedRealtime()));
                        renderOverlay();
                        return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT:
                        executeCommand(mStateMachine.onSeekStep(1, SystemClock.elapsedRealtime()));
                        renderOverlay();
                        return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN:
                        mStateMachine.showTools(SystemClock.elapsedRealtime());
                        renderOverlay();
                        return true;
                    case KeyEvent.KEYCODE_DPAD_UP:
                        mStateMachine.showControls(SystemClock.elapsedRealtime());
                        renderOverlay();
                        return true;
                }
            } else {
                // Any navigation key resets the 5s auto-hide timer while letting Compose handle focus
                mStateMachine.touchInteraction(SystemClock.elapsedRealtime());
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mStateMachine == null) return;
        resumed = true;
        mHandler.sendEmptyMessage(MSG_OVERLAY_TICK);
        Runnable start = pendingStart;
        pendingStart = null;
        if (start != null) start.run();
        else if (mVideoView != null) {
            mVideoView.resume();
        }
    }

    @Override
    protected void onPause() {
        if (mStateMachine == null) {
            super.onPause();
            return;
        }
        resumed = false;
        mHandler.removeMessages(MSG_OVERLAY_TICK);
        super.onPause();
        if (mVideoView != null) {
            mVideoView.pause();
        }
    }

    @Override
    protected void onDestroy() {
        if (mStateMachine == null) {
            super.onDestroy();
            return;
        }
        token = callbacks.begin(-1L);
        pendingStart = null;
        mHandler.removeCallbacksAndMessages(null);
        stopParse();
        if (mVideoView != null) {
            mVideoView.release();
            mVideoView = null;
        }
        AppManager.getInstance().finishActivity(this);
        super.onDestroy();
    }

    private void playNext() {
        if (mVodInfo == null || mVodInfo.seriesMap.get(mVodInfo.playFlag) == null) {
            Toast.makeText(this, "已经是最后一集了!", Toast.LENGTH_SHORT).show();
            return;
        }
        List<VodInfo.VodSeries> list = mVodInfo.seriesMap.get(mVodInfo.playFlag);
        if (list == null || mVodInfo.playIndex + 1 >= list.size()) {
            Toast.makeText(this, "已经是最后一集了!", Toast.LENGTH_SHORT).show();
            return;
        }
        mVodInfo.playIndex++;
        play();
    }

    private void playPrevious() {
        if (mVodInfo == null || mVodInfo.seriesMap.get(mVodInfo.playFlag) == null || mVodInfo.playIndex - 1 < 0) {
            Toast.makeText(this, "已经是第一集了!", Toast.LENGTH_SHORT).show();
            return;
        }
        mVodInfo.playIndex--;
        play();
    }

    private boolean autoRetry() {
        if (autoRetryCount < 3) {
            autoRetryCount++;
            play(replayFromStart);
            return true;
        }
        return false;
    }

    public void play() {
        autoRetryCount = 0;
        play(false);
    }

    void play(boolean fromStart) {
        replayFromStart = fromStart;
        VodInfo.VodSeries vs = currentSeries();
        if (vs == null) {
            errorWithRetry("当前剧集无效", true);
            return;
        }
        List<VodInfo.VodSeries> list = mVodInfo.seriesMap.get(mVodInfo.playFlag);
        boolean hasPrev = mVodInfo.playIndex > 0;
        boolean hasNext = list != null && mVodInfo.playIndex + 1 < list.size();

        activePlaySessionId = mStateMachine.beginEpisode(
                mVodInfo.name != null ? mVodInfo.name : "",
                vs.name != null ? vs.name : "",
                hasPrev,
                hasNext,
                SystemClock.elapsedRealtime()
        );
        token = callbacks.begin(activePlaySessionId);
        pendingStart = null;
        stopParse();
        mBridgeController.stopProgress();
        mVideoView.release();
        updateEpisodeChoices();
        updateParseRow(false, null);
        EventBus.getDefault().post(new RefreshEvent(RefreshEvent.TYPE_REFRESH,
                new VodEpisodeSelection(sourceKey, mVodInfo.id, mVodInfo.playFlag, mVodInfo.playIndex)));
        legacyProgressKey = mVodInfo.sourceKey + mVodInfo.id + mVodInfo.playFlag + mVodInfo.playIndex;
        int originalIndex = mVodInfo.reverseSort ? list.size() - 1 - mVodInfo.playIndex : mVodInfo.playIndex;
        progressKey = new org.json.JSONArray().put(sourceKey).put(mVodInfo.id).put(mVodInfo.playFlag).put(originalIndex).toString();
        sourceViewModel.getPlay(sourceKey, mVodInfo.playFlag, progressKey, vs.url, token);
    }

    private void updateEpisodeChoices() {
        List<VodLineChoice> lines = new ArrayList<>();
        for (Map.Entry<String, List<VodInfo.VodSeries>> entry : mVodInfo.seriesMap.entrySet()) {
            if (entry.getValue() == null || entry.getValue().isEmpty() || entry.getKey() == null) continue;
            List<String> names = new ArrayList<>();
            for (VodInfo.VodSeries item : entry.getValue()) names.add(item.name != null ? item.name : "");
            lines.add(new VodLineChoice(entry.getKey(), names));
        }
        String synopsis = mVodInfo.des == null ? "" : android.text.Html.fromHtml(mVodInfo.des, android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim();
        mStateMachine.setEpisodeChoices(synopsis, lines, mVodInfo.playFlag, mVodInfo.playIndex);
    }

    private void initParse(String flag, boolean useParse, String playUrl, final String url) {
        webUrl = url;
        ParseBean parseBean = null;
        if (useParse) {
            parseBean = ApiConfig.get().getDefaultParse();
        } else {
            if (playUrl.startsWith("json:")) {
                parseBean = new ParseBean();
                parseBean.setType(1);
                parseBean.setUrl(playUrl.substring(5));
            } else if (playUrl.startsWith("parse:")) {
                String parseRedirect = playUrl.substring(6);
                for (ParseBean pb : ApiConfig.get().getParseBeanList()) {
                    if (pb.getName().equals(parseRedirect)) {
                        parseBean = pb;
                        break;
                    }
                }
            }
            if (parseBean == null) {
                parseBean = new ParseBean();
                parseBean.setType(0);
                parseBean.setUrl(playUrl);
            }
        }
        updateParseRow(useParse, parseBean);
        doParse(parseBean);
    }

    private JSONObject jsonParse(String input, String json) throws JSONException {
        JSONObject jsonPlayData = new JSONObject(json);
        String url = jsonPlayData.getString("url");
        if (url.startsWith("//")) {
            url = "https:" + url;
        }
        if (!url.startsWith("http")) {
            return null;
        }
        JSONObject headers = new JSONObject();
        String ua = jsonPlayData.optString("user-agent", "");
        if (ua.trim().length() > 0) {
            headers.put("User-Agent", " " + ua);
        }
        String referer = jsonPlayData.optString("referer", "");
        if (referer.trim().length() > 0) {
            headers.put("Referer", " " + referer);
        }
        JSONObject taskResult = new JSONObject();
        taskResult.put("header", headers);
        taskResult.put("url", url);
        return taskResult;
    }

    private void stopParse() {
        mHandler.removeMessages(MSG_SNIFF_TIMEOUT);
        if (mSysWebView != null) {
            WebView old = mSysWebView;
            mSysWebView = null;
            old.stopLoading();
            if (old.getParent() instanceof ViewGroup) ((ViewGroup) old.getParent()).removeView(old);
            old.destroy();
        }
        OkGo.getInstance().cancelTag(parseTag);
    }

    private void doParse(ParseBean pb) {
        final VodPlaybackCallbacks.Token request = token = callbacks.begin(activePlaySessionId);
        final String input = webUrl;
        stopParse();
        if (pb == null) {
            errorWithRetry("无可用解析接口", false);
            return;
        }
        if (pb.getType() == 0) {
            setTip("正在嗅探播放地址", true, false);
            mHandler.removeMessages(MSG_SNIFF_TIMEOUT);
            mHandler.sendMessageDelayed(mHandler.obtainMessage(MSG_SNIFF_TIMEOUT, request), 20_000L);
            loadWebView(pb.getUrl() + input, request);
        } else if (pb.getType() == 1) {
            setTip("正在解析播放地址", true, false);
            HttpHeaders reqHeaders = new HttpHeaders();
            try {
                JSONObject jsonObject = new JSONObject(pb.getExt());
                if (jsonObject.has("header")) {
                    JSONObject headerJson = jsonObject.optJSONObject("header");
                    if (headerJson != null) {
                        Iterator<String> keys = headerJson.keys();
                        while (keys.hasNext()) {
                            String key = keys.next();
                            reqHeaders.put(key, headerJson.optString(key, ""));
                        }
                    }
                }
            } catch (Throwable e) {
                e.printStackTrace();
            }
            OkGo.<String>get(pb.getUrl() + input)
                    .tag(parseTag)
                    .headers(reqHeaders)
                    .execute(new AbsCallback<String>() {
                        @Override
                        public String convertResponse(okhttp3.Response response) throws Throwable {
                            if (response.body() != null) {
                                return response.body().string();
                            } else {
                                throw new IllegalStateException("网络请求错误");
                            }
                        }

                        @Override
                        public void onSuccess(Response<String> response) {
                            if (!callbacks.accepts(request)) return; // OkGo delivers on the main thread.
                            String json = response.body();
                            try {
                                JSONObject rs = jsonParse(input, json);
                                if (rs == null) {
                                    errorWithRetry("解析错误", false);
                                    return;
                                }
                                HashMap<String, String> headers = null;
                                if (rs.has("header")) {
                                    try {
                                        JSONObject hds = rs.getJSONObject("header");
                                        Iterator<String> keys = hds.keys();
                                        while (keys.hasNext()) {
                                            String key = keys.next();
                                            if (headers == null) {
                                                headers = new HashMap<>();
                                            }
                                            headers.put(key, hds.getString(key));
                                        }
                                    } catch (Throwable ignored) {
                                    }
                                }
                                playUrl(request, rs.getString("url"), headers);
                            } catch (Throwable e) {
                                e.printStackTrace();
                                errorWithRetry("解析错误", false);
                            }
                        }

                        @Override
                        public void onError(Response<String> response) {
                            super.onError(response);
                            callbacks.dispatch(request, () -> errorWithRetry("解析错误", false));
                        }
                    });
        }
    }

    private void loadWebView(String url, VodPlaybackCallbacks.Token request) {
        mSysWebView = new MyWebView(this);
        configWebViewSys(mSysWebView, request);
        mSysWebView.loadUrl(url);
    }

    private boolean checkVideoFormat(String url) {
        return DefaultConfig.isVideoFormat(url);
    }

    private static class MyWebView extends WebView {
        MyWebView(@NonNull Context context) {
            super(context);
        }

        @Override
        public boolean dispatchKeyEvent(KeyEvent event) {
            return false;
        }
    }

    private void configWebViewSys(WebView webView, VodPlaybackCallbacks.Token request) {
        if (webView == null) return;
        boolean debugOpen = Hawk.get(HawkConfig.DEBUG_OPEN, false);
        ViewGroup.LayoutParams layoutParams = debugOpen
                ? new ViewGroup.LayoutParams(800, 400)
                : new ViewGroup.LayoutParams(1, 1);
        webView.setFocusable(false);
        webView.setFocusableInTouchMode(false);
        webView.clearFocus();
        webView.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        addContentView(webView, layoutParams);

        final WebSettings settings = webView.getSettings();
        settings.setNeedInitialFocus(false);
        settings.setAllowContentAccess(true);
        settings.setAllowFileAccess(true);
        settings.setAllowUniversalAccessFromFileURLs(true);
        settings.setAllowFileAccessFromFileURLs(true);
        settings.setDatabaseEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setJavaScriptEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setBlockNetworkImage(!debugOpen);
        settings.setUseWideViewPort(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setSupportMultipleWindows(false);
        settings.setLoadWithOverviewMode(true);
        settings.setBuiltInZoomControls(true);
        settings.setSupportZoom(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        }
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setDefaultTextEncodingName("utf-8");

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage consoleMessage) {
                return false;
            }

            @Override
            public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
                return true;
            }

            @Override
            public boolean onJsPrompt(WebView view, String url, String message, String defaultValue, JsPromptResult result) {
                return true;
            }
        });
        webView.setWebViewClient(new SysWebClient(request));
        webView.setBackgroundColor(Color.BLACK);
    }

    private class SysWebClient extends WebViewClient {
        private final VodPlaybackCallbacks.Token request;
        private final AtomicBoolean found = new AtomicBoolean();

        SysWebClient(VodPlaybackCallbacks.Token request) { this.request = request; }

        @Override
        public void onReceivedSslError(WebView webView, SslErrorHandler sslErrorHandler, SslError sslError) {
            sslErrorHandler.proceed();
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return false;
        }

        WebResourceResponse checkIsVideo(String url, HashMap<String, String> headers) {
            if (url.endsWith("/favicon.ico")) {
                return new WebResourceResponse("image/png", null, null);
            }
            LOG.i("shouldInterceptRequest url:" + url);
            boolean ad = AdBlocker.isAd(url);
            if (!ad && checkVideoFormat(url) && found.compareAndSet(false, true)) {
                playUrl(request, url, headers);
            }
            return (ad || found.get()) ? AdBlocker.createEmptyResource() : null;
        }

        @Nullable
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, String url) {
            WebResourceResponse response = checkIsVideo(url, null);
            return response == null ? super.shouldInterceptRequest(view, url) : response;
        }

        @Nullable
        @Override
        @TargetApi(Build.VERSION_CODES.LOLLIPOP)
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            String url = "";
            try {
                url = request.getUrl().toString();
            } catch (Throwable ignored) {
            }
            HashMap<String, String> webHeaders = new HashMap<>();
            try {
                Map<String, String> hds = request.getRequestHeaders();
                for (String k : hds.keySet()) {
                    if (k.equalsIgnoreCase("user-agent")
                            || k.equalsIgnoreCase("referer")
                            || k.equalsIgnoreCase("origin")) {
                        webHeaders.put(k, " " + hds.get(k));
                    }
                }
            } catch (Throwable ignored) {
            }
            WebResourceResponse response = checkIsVideo(url, webHeaders);
            return response == null ? super.shouldInterceptRequest(view, request) : response;
        }
    }
}

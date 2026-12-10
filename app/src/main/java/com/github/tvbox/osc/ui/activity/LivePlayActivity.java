package com.github.tvbox.osc.ui.activity;

import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.compose.ui.platform.ComposeView;

import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.api.ExternalLiveLoader;
import com.github.tvbox.osc.bean.LiveChannelGroup;
import com.github.tvbox.osc.bean.LiveChannelItem;
import com.github.tvbox.osc.bean.LivePlayerManager;
import com.github.tvbox.osc.ui.compose.player.LiveChannelModel;
import com.github.tvbox.osc.ui.compose.player.LiveLoadStatus;
import com.github.tvbox.osc.ui.compose.player.LiveDrawerMode;
import com.github.tvbox.osc.ui.compose.player.LiveEngineBridgeController;
import com.github.tvbox.osc.ui.compose.player.LiveGroupModel;
import com.github.tvbox.osc.ui.compose.player.LivePlayerCommand;
import com.github.tvbox.osc.ui.compose.player.LivePlayerOverlayHost;
import com.github.tvbox.osc.ui.compose.player.LivePlayerStateMachine;
import com.github.tvbox.osc.ui.compose.player.LivePreferencesSnapshot;
import com.github.tvbox.osc.ui.compose.player.LiveSettingCategory;
import com.github.tvbox.osc.util.AppManager;
import com.github.tvbox.osc.util.HawkConfig;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.lzy.okgo.OkGo;
import com.lzy.okgo.callback.AbsCallback;
import com.lzy.okgo.model.Response;
import com.github.tvbox.osc.data.RoomAccess;
import com.orhanobut.hawk.Hawk;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import xyz.doikki.videoplayer.player.VideoView;

/**
 * Standalone Live TV Player Activity:
 * Native dkplayer VideoView (Media3 / System with per-channel memory via LivePlayerManager) underneath,
 * pure solid-scrim Compose dual drawers & password modal on top (ZERO Haze blur, NO fake EPG/logos).
 */
public class LivePlayActivity extends ComponentActivity {
    private final Object liveLoadTag = new Object();
    private int loadGeneration;
    private boolean foreground;
    private long loadConfigVersion = -1L;
    private Runnable pendingLoad;
    private Runnable pendingEngineEvent;
    private static final long TICK_INTERVAL_MS = 500L;

    private VideoView mVideoView;
    private LiveEngineBridgeController mBridgeController;
    private LivePlayerStateMachine mStateMachine;
    private LivePlayerOverlayHost mOverlayHost;
    private final LivePlayerManager livePlayerManager = new LivePlayerManager();
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat clockFormat = new SimpleDateFormat("HH:mm:ss", Locale.US);

    private int tickCounter = 0;

    private final Runnable mTickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!foreground || isFinishing() || isDestroyed()) return;
            if (loadConfigVersion != ApiConfig.get().getActiveConfigVersion()) loadLiveChannels();
            long now = SystemClock.elapsedRealtime();
            tickCounter++;
            if (tickCounter % 2 == 0) {
                if (mStateMachine.getState().getPreferences().getShowTime()) {
                    mStateMachine.updateClock(clockFormat.format(new Date()));
                }
                if (mStateMachine.getState().getPreferences().getShowNetSpeed() && mVideoView != null) {
                    mStateMachine.updateNetSpeed(mVideoView.getTcpSpeed());
                }
            }
            LivePlayerCommand cmd = mStateMachine.onTick(now);
            renderOverlay();
            executeCommand(cmd);
            mHandler.postDelayed(this, TICK_INTERVAL_MS);
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (com.github.tvbox.osc.ui.compose.TvMainActivity.awaitStartup(this)) return;
        AppManager.getInstance().addActivity(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        mStateMachine = new LivePlayerStateMachine();
        initViews();
        initBackHandler();
        initPreferences();
    }

    private void initViews() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        mVideoView = new VideoView(this);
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

        mOverlayHost = new LivePlayerOverlayHost(new LivePlayerOverlayHost.Actions() {
            @Override
            public void onSelectBrowsingGroup(int groupIndex) {
                mStateMachine.selectBrowsingGroup(groupIndex, SystemClock.elapsedRealtime());
                renderOverlay();
            }

            @Override
            public void onSelectChannel(int groupIndex, int channelIndex) {
                LivePlayerCommand cmd = mStateMachine.selectChannelFromDrawer(
                        groupIndex, channelIndex, SystemClock.elapsedRealtime());
                renderOverlay();
                executeCommand(cmd);
            }

            @Override
            public void onOpenPasswordForGroup(int groupIndex) {
                mStateMachine.openPasswordPrompt(groupIndex, -1);
                renderOverlay();
            }

            @Override
            public void onSubmitPassword(@NonNull String password) {
                LivePlayerCommand cmd = mStateMachine.submitGroupPassword(password, SystemClock.elapsedRealtime());
                renderOverlay();
                executeCommand(cmd);
            }

            @Override
            public void onCancelPassword() {
                mStateMachine.cancelPasswordPrompt(SystemClock.elapsedRealtime());
                renderOverlay();
            }

            @Override
            public void onSelectSettingCategory(@NonNull LiveSettingCategory category) {
                mStateMachine.selectSettingCategory(category, SystemClock.elapsedRealtime());
                renderOverlay();
            }

            @Override
            public void onSelectSourceIndex(int sourceIndex) {
                LivePlayerCommand cmd = mStateMachine.selectSourceIndexFromSettings(
                        sourceIndex, SystemClock.elapsedRealtime());
                renderOverlay();
                executeCommand(cmd);
            }

            @Override
            public void onSelectScale(int scaleType) {
                LivePlayerCommand cmd = mStateMachine.selectScaleFromSettings(
                        scaleType, SystemClock.elapsedRealtime());
                renderOverlay();
                executeCommand(cmd);
            }

            @Override
            public void onSelectPlayerType(int playerType) {
                LivePlayerCommand cmd = mStateMachine.selectPlayerTypeFromSettings(
                        playerType, SystemClock.elapsedRealtime());
                renderOverlay();
                executeCommand(cmd);
            }

            @Override
            public void onSelectTimeout(int timeoutIndex) {
                LivePlayerCommand cmd = mStateMachine.selectTimeoutFromSettings(
                        timeoutIndex, SystemClock.elapsedRealtime());
                renderOverlay();
                executeCommand(cmd);
            }

            @Override
            public void onTogglePreference(int prefIndex) {
                LivePlayerCommand cmd = mStateMachine.togglePreferenceFromSettings(
                        prefIndex, SystemClock.elapsedRealtime());
                renderOverlay();
                executeCommand(cmd);
            }

            @Override
            public void onRetryLoad() {
                loadLiveChannels();
            }

            @Override
            public void onRetryCurrentStream() {
                executeCommand(mStateMachine.retryFailedChannel(SystemClock.elapsedRealtime()));
                renderOverlay();
            }

            @Override
            public void onOpenChannelDrawer() {
                mStateMachine.openChannelDrawer(SystemClock.elapsedRealtime());
                renderOverlay();
            }

            @Override
            public void onExit() {
                finish();
            }

            @Override
            public void onDrawerInteraction() {
                mStateMachine.touchDrawerInteraction(SystemClock.elapsedRealtime());
            }
        });
        mOverlayHost.attachTo(overlayView);
    }

    void replaceEngine(final long session) {
        pendingEngineEvent = null;
        FrameLayout parent = (FrameLayout) mVideoView.getParent();
        if (mBridgeController != null) mBridgeController.setCallbacks(null);
        mVideoView.release();
        parent.removeView(mVideoView);
        final VideoView producer = new VideoView(this);
        mVideoView = producer;
        parent.addView(producer, 0, new FrameLayout.LayoutParams(-1, -1));
        mBridgeController = new LiveEngineBridgeController(this);
        mBridgeController.setCanChangePosition(false);
        mBridgeController.setEnableInNormal(true);
        mBridgeController.setGestureEnabled(true);
        mBridgeController.setDoubleTapTogglePlayEnabled(false);
        mBridgeController.setCallbacks(new LiveEngineBridgeController.Callbacks() {
            @Override
            public void onPlayStateChanged(int playState) {
                mHandler.post(() -> {
                    if (producer != mVideoView || isFinishing() || isDestroyed()) return;
                    Runnable deliver = () -> deliverEngineState(session, playState);
                    if (foreground) {
                        deliver.run();
                    } else if (playState == VideoView.STATE_ERROR || playState == VideoView.STATE_PLAYBACK_COMPLETED) {
                        pendingEngineEvent = deliver;
                    }
                });
            }

            private void deliverEngineState(long boundSession, int playState) {
                long now = SystemClock.elapsedRealtime();
                boolean enginePlaying = mVideoView != null && mVideoView.isPlaying();
                boolean isPlaying = producer.hasRenderedFirstFrame() && isLivePlayingState(playState, enginePlaying);
                boolean isBuffering = isLiveBufferingState(playState);
                boolean isError = playState == VideoView.STATE_ERROR
                        || playState == VideoView.STATE_PLAYBACK_COMPLETED;

                LivePlayerCommand cmd = mStateMachine.onEnginePlayStateChanged(
                        boundSession,
                        isPlaying,
                        isBuffering,
                        isError,
                        now
                );
                renderOverlay();
                executeCommand(cmd);
            }

            @Override
            public void onSingleTap() {
                mStateMachine.toggleChannelDrawer(SystemClock.elapsedRealtime());
                renderOverlay();
            }

            @Override
            public void onLongPress() {
                mStateMachine.toggleSettingDrawer(SystemClock.elapsedRealtime());
                renderOverlay();
            }

            @Override
            public void onSwitchSource(int direction) {
                LivePlayerCommand cmd = mStateMachine.switchSource(direction, SystemClock.elapsedRealtime());
                renderOverlay();
                executeCommand(cmd);
            }
        });
        mVideoView.setVideoController(mBridgeController);
        mVideoView.setProgressManager(null);
    }

    private void initBackHandler() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                LivePlayerCommand cmd = mStateMachine.onBackPressed(SystemClock.elapsedRealtime());
                renderOverlay();
                if (cmd instanceof LivePlayerCommand.ExitActivity) {
                    finish();
                }
            }
        });
    }

    private void initPreferences() {
        livePlayerManager.init(mVideoView);
        LivePreferencesSnapshot prefs = new LivePreferencesSnapshot(
                livePlayerManager.getLivePlayerScale(),
                livePlayerManager.getLivePlayerType(),
                Hawk.get(HawkConfig.LIVE_CONNECT_TIMEOUT, 1),
                Hawk.get(HawkConfig.LIVE_SHOW_TIME, false),
                Hawk.get(HawkConfig.LIVE_SHOW_NET_SPEED, false),
                Hawk.get(HawkConfig.LIVE_CHANNEL_REVERSE, false),
                Hawk.get(HawkConfig.LIVE_CROSS_GROUP, false)
        );
        mStateMachine.updatePreferences(prefs);
        if (prefs.getShowTime()) {
            mStateMachine.updateClock(clockFormat.format(new Date()));
        }
        if (prefs.getShowNetSpeed()) {
            mStateMachine.updateNetSpeed(-1L);
        }
        renderOverlay();
    }

    private void loadLiveChannels() {
        long version = ApiConfig.get().getActiveConfigVersion();
        if (loadGeneration > 0 && version != loadConfigVersion) {
            LivePreferencesSnapshot preferences = mStateMachine.getState().getPreferences();
            mStateMachine = new LivePlayerStateMachine();
            mStateMachine.updatePreferences(preferences);
            if (mBridgeController != null) replaceEngine(mStateMachine.getSessionId());
        }
        loadConfigVersion = version;
        loadGeneration++;
        pendingLoad = null;
        OkGo.getInstance().cancelTag(liveLoadTag);
        mStateMachine.setLoading("正在加载直播频道...");
        renderOverlay();

        List<LiveChannelGroup> list = ApiConfig.get().getChannelGroupList();
        if (list != null && list.size() == 1 && list.get(0).getGroupName() != null
                && list.get(0).getGroupName().startsWith("http://127.0.0.1")) {
            loadProxyLives(list.get(0).getGroupName());
        } else {
            loadExternalLives(list, null);
        }
    }

    private void loadExternalLives(List<LiveChannelGroup> configured, @Nullable String proxyError) {
        List<String> urls = ApiConfig.get().getExternalLiveUrls();
        if (urls.isEmpty()) {
            if (proxyError != null) showLoadError(proxyError); else applyLoadedGroups(configured);
            return;
        }
        final int generation = loadGeneration;
        List<LiveChannelGroup> groups = configured == null ? new ArrayList<>() : new ArrayList<>(configured);
        ExternalLiveLoader.load(urls, liveLoadTag, external -> acceptLoad(generation, () -> {
            groups.addAll(external);
            if (external.isEmpty() && groups.stream().noneMatch(g -> g.getLiveChannels() != null && !g.getLiveChannels().isEmpty())) {
                showLoadError("未能读取可用的直播频道，请检查播放列表后重试");
            } else {
                applyLoadedGroups(groups);
            }
        }));
    }

    private void showLoadError(String message) {
        mStateMachine.setLoadError(message);
        renderOverlay();
    }

    private void loadProxyLives(String url) {
        final int generation = loadGeneration;
        OkGo.<String>get(url)
                .tag(liveLoadTag)
                .execute(new AbsCallback<String>() {
                    @Override
                    public String convertResponse(okhttp3.Response response) throws Throwable {
                        if (response.body() == null) {
                            throw new IllegalStateException("直播频道响应为空");
                        }
                        return response.body().string();
                    }

                    @Override
                    public void onSuccess(Response<String> response) {
                        acceptLoad(generation, () -> {
                            try {
                                JsonArray lives = new Gson().fromJson(response.body(), JsonArray.class);
                                ApiConfig.get().loadLives(lives);
                                loadExternalLives(ApiConfig.get().getChannelGroupList(), null);
                            } catch (RuntimeException error) {
                                loadExternalLives(Collections.emptyList(), "解析直播频道失败：" + error.getMessage());
                            }
                        });
                    }

                    @Override
                    public void onError(Response<String> response) {
                        acceptLoad(generation, () -> loadExternalLives(Collections.emptyList(),
                                "加载直播频道列表失败，请检查网络连接"));
                    }
                });
    }

    private void acceptLoad(int generation, Runnable apply) {
        mHandler.post(() -> {
            if (generation != loadGeneration || isFinishing() || isDestroyed()) return;
            if (loadConfigVersion != ApiConfig.get().getActiveConfigVersion()) {
                if (foreground) loadLiveChannels();
                return;
            }
            if (foreground) apply.run(); else pendingLoad = apply;
        });
    }

    private void applyLoadedGroups(@Nullable List<LiveChannelGroup> rawGroups) {
        List<LiveGroupModel> models = new ArrayList<>();
        int channelNum = 0;
        if (rawGroups != null) {
            for (int gIdx = 0; gIdx < rawGroups.size(); gIdx++) {
                LiveChannelGroup grp = rawGroups.get(gIdx);
                List<LiveChannelModel> chModels = new ArrayList<>();
                List<LiveChannelItem> rawChannels = grp.getLiveChannels();
                if (rawChannels != null) {
                    for (int cIdx = 0; cIdx < rawChannels.size(); cIdx++) {
                        LiveChannelItem ch = rawChannels.get(cIdx);
                        List<String> urls = ch.getChannelUrls() != null
                                ? new ArrayList<>(ch.getChannelUrls())
                                : new ArrayList<>();
                        List<String> names = ch.getChannelSourceNames() != null
                                ? new ArrayList<>(ch.getChannelSourceNames())
                                : new ArrayList<>();
                        chModels.add(new LiveChannelModel(
                                gIdx,
                                cIdx,
                                ++channelNum,
                                ch.getChannelName() != null ? ch.getChannelName() : "",
                                names,
                                urls
                        ));
                    }
                }
                models.add(new LiveGroupModel(
                        gIdx,
                        grp.getGroupName() != null ? grp.getGroupName() : "",
                        grp.getGroupPassword() != null ? grp.getGroupPassword() : "",
                        chModels
                ));
            }
        }
        String lastChannel = Hawk.get(HawkConfig.LIVE_CHANNEL, "");
        LivePlayerCommand cmd = mStateMachine.onChannelsLoaded(models, lastChannel, SystemClock.elapsedRealtime());
        renderOverlay();
        executeCommand(cmd);
    }

    void executeCommand(@Nullable LivePlayerCommand cmd) {
        if (cmd == null) return;
        if (cmd instanceof LivePlayerCommand.PlayStream) {
            LivePlayerCommand.PlayStream ps = (LivePlayerCommand.PlayStream) cmd;
            if (mVideoView == null) return;
            replaceEngine(ps.getSessionId());
            if (ps.getRequestedPlayerType() != null) {
                livePlayerManager.changeLivePlayerType(mVideoView, ps.getRequestedPlayerType(), ps.getChannelName());
            } else if (ps.isSourceSwitchOnly()) {
                livePlayerManager.applyCurrentChannelPlayer(mVideoView);
            } else {
                livePlayerManager.getLiveChannelPlayer(mVideoView, ps.getChannelName());
            }
            if (!ps.isSourceSwitchOnly()) {
                RoomAccess.savePreference(HawkConfig.LIVE_CHANNEL, ps.getChannelName());
                // Sync per-channel remembered playerType & scale back to state machine
                LivePreferencesSnapshot cur = mStateMachine.getState().getPreferences();
                mStateMachine.updatePreferences(new LivePreferencesSnapshot(
                        livePlayerManager.getLivePlayerScale(),
                        livePlayerManager.getLivePlayerType(),
                        cur.getTimeoutIndex(),
                        cur.getShowTime(),
                        cur.getShowNetSpeed(),
                        cur.getChannelReverse(),
                        cur.getCrossGroup()
                ));
                renderOverlay();
            }
            mVideoView.setUrl(ps.getUrl());
            mVideoView.start();
        } else if (cmd instanceof LivePlayerCommand.ApplyScale) {
            LivePlayerCommand.ApplyScale sc = (LivePlayerCommand.ApplyScale) cmd;
            if (mVideoView != null) {
                livePlayerManager.changeLivePlayerScale(mVideoView, sc.getScaleType(), sc.getChannelName());
            }
        } else if (cmd instanceof LivePlayerCommand.SaveTimeoutIndex) {
            RoomAccess.savePreference(HawkConfig.LIVE_CONNECT_TIMEOUT, ((LivePlayerCommand.SaveTimeoutIndex) cmd).getIndex());
        } else if (cmd instanceof LivePlayerCommand.SavePreferenceToggle) {
            LivePlayerCommand.SavePreferenceToggle pref = (LivePlayerCommand.SavePreferenceToggle) cmd;
            switch (pref.getPrefIndex()) {
                case 0:
                    RoomAccess.savePreference(HawkConfig.LIVE_SHOW_TIME, pref.getEnabled());
                    if (pref.getEnabled()) {
                        mStateMachine.updateClock(clockFormat.format(new Date()));
                        renderOverlay();
                    }
                    break;
                case 1:
                    RoomAccess.savePreference(HawkConfig.LIVE_SHOW_NET_SPEED, pref.getEnabled());
                    if (pref.getEnabled() && mVideoView != null) {
                        mStateMachine.updateNetSpeed(mVideoView.getTcpSpeed());
                        renderOverlay();
                    }
                    break;
                case 2:
                    RoomAccess.savePreference(HawkConfig.LIVE_CHANNEL_REVERSE, pref.getEnabled());
                    break;
                case 3:
                    RoomAccess.savePreference(HawkConfig.LIVE_CROSS_GROUP, pref.getEnabled());
                    break;
            }
        } else if (cmd instanceof LivePlayerCommand.StopPlayback) {
            if (mVideoView != null) {
                replaceEngine(mStateMachine.getSessionId());
            }
        } else if (cmd instanceof LivePlayerCommand.ExitActivity) {
            finish();
        }
    }

    public static boolean isLivePlayingState(int playState, boolean enginePlaying) {
        return playState == VideoView.STATE_PLAYING
                || (playState == VideoView.STATE_BUFFERED && enginePlaying);
    }

    public static boolean isLiveBufferingState(int playState) {
        return playState == VideoView.STATE_PREPARING
                || playState == VideoView.STATE_PREPARED
                || playState == VideoView.STATE_BUFFERING;
    }

    private void renderOverlay() {
        if (mOverlayHost != null && mStateMachine != null) {
            mOverlayHost.render(mStateMachine.getState());
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (mStateMachine == null) return super.dispatchKeyEvent(event);
        if (event != null && event.getAction() == KeyEvent.ACTION_DOWN) {
            int keyCode = event.getKeyCode();
            boolean hasPassword = mStateMachine.getState().getPasswordPrompt() != null;
            LiveDrawerMode drawer = mStateMachine.getState().getDrawerMode();

            if (mStateMachine.getState().getLoadStatus() != LiveLoadStatus.Ready.INSTANCE) {
                return super.dispatchKeyEvent(event);
            }
            if (!hasPassword && keyCode == KeyEvent.KEYCODE_MENU && mStateMachine.getState().getCanOpenSettingsMenu()) {
                mStateMachine.toggleSettingDrawer(SystemClock.elapsedRealtime());
                renderOverlay();
                return true;
            }
            if (drawer == LiveDrawerMode.None && mStateMachine.getState().getStreamErrorBanner() != null) {
                return super.dispatchKeyEvent(event);
            }

            if (mStateMachine.getState().getHandlesPlaybackKeys()) {
                switch (keyCode) {
                    case KeyEvent.KEYCODE_DPAD_UP: {
                        LivePlayerCommand cmd = mStateMachine.zapChannel(-1, SystemClock.elapsedRealtime(), true);
                        renderOverlay();
                        executeCommand(cmd);
                        return true;
                    }
                    case KeyEvent.KEYCODE_DPAD_DOWN: {
                        LivePlayerCommand cmd = mStateMachine.zapChannel(1, SystemClock.elapsedRealtime(), true);
                        renderOverlay();
                        executeCommand(cmd);
                        return true;
                    }
                    case KeyEvent.KEYCODE_DPAD_LEFT: {
                        LivePlayerCommand cmd = mStateMachine.switchSource(-1, SystemClock.elapsedRealtime());
                        renderOverlay();
                        executeCommand(cmd);
                        return true;
                    }
                    case KeyEvent.KEYCODE_DPAD_RIGHT: {
                        LivePlayerCommand cmd = mStateMachine.switchSource(1, SystemClock.elapsedRealtime());
                        renderOverlay();
                        executeCommand(cmd);
                        return true;
                    }
                    case KeyEvent.KEYCODE_DPAD_CENTER:
                    case KeyEvent.KEYCODE_ENTER:
                    case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: {
                        mStateMachine.openChannelDrawer(SystemClock.elapsedRealtime());
                        renderOverlay();
                        return true;
                    }
                }
            } else if (!hasPassword) {
                mStateMachine.touchDrawerInteraction(SystemClock.elapsedRealtime());
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mStateMachine == null) return;
        foreground = true;
        mStateMachine.resumeConnectionDeadline(SystemClock.elapsedRealtime());
        if (loadConfigVersion != ApiConfig.get().getActiveConfigVersion()) {
            loadLiveChannels();
        } else if (pendingLoad != null) {
            Runnable apply = pendingLoad;
            pendingLoad = null;
            apply.run();
        } else if (pendingEngineEvent != null) {
            Runnable deliver = pendingEngineEvent;
            pendingEngineEvent = null;
            deliver.run();
        } else if (mVideoView != null) {
            mVideoView.resume();
        }
        mHandler.postDelayed(mTickRunnable, TICK_INTERVAL_MS);
    }

    @Override
    protected void onPause() {
        if (mStateMachine == null) {
            super.onPause();
            return;
        }
        foreground = false;
        mHandler.removeCallbacks(mTickRunnable);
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
        loadGeneration++;
        pendingLoad = null;
        pendingEngineEvent = null;
        OkGo.getInstance().cancelTag(liveLoadTag);
        mHandler.removeCallbacksAndMessages(null);
        if (mVideoView != null) {
            mVideoView.release();
            mVideoView = null;
        }
        AppManager.getInstance().finishActivity(this);
        super.onDestroy();
    }
}

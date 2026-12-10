package com.github.tvbox.osc.api;

import android.app.Activity;
import android.os.Handler;
import android.os.SystemClock;

import com.github.tvbox.osc.bean.LiveChannelGroup;
import com.github.tvbox.osc.bean.LiveChannelItem;
import com.github.tvbox.osc.ui.activity.LivePlayActivity;
import com.github.tvbox.osc.ui.compose.player.LiveLoadStatus;
import com.github.tvbox.osc.ui.compose.player.LivePlayerStateMachine;
import com.github.tvbox.osc.ui.compose.player.LivePlayerUiState;
import com.github.tvbox.osc.util.HawkConfig;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.lzy.okgo.OkGo;
import com.lzy.okgo.callback.Callback;
import com.lzy.okgo.model.Response;
import com.lzy.okgo.request.GetRequest;
import com.orhanobut.hawk.Hawk;

import net.bytebuddy.ByteBuddy;
import net.bytebuddy.dynamic.loading.ClassReloadingStrategy;
import net.bytebuddy.implementation.StubMethod;

import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

import static java.util.Collections.singletonList;
import static net.bytebuddy.matcher.ElementMatchers.namedOneOf;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

@RunWith(MockitoJUnitRunner.class)
public class ExternalLiveActivityTest {
    private static final String PLAYLIST = "https://example.test/live.m3u";
    private final Object tag = new Object();
    private final LivePlayActivity activity = mock(LivePlayActivity.class, CALLS_REAL_METHODS);
    @Mock private ApiConfig config;
    @Mock private MockedStatic<ApiConfig> api;
    @Mock private MockedStatic<OkGo> okGo;
    @Mock private MockedStatic<Hawk> hawk;
    @Mock private MockedStatic<SystemClock> clock;

    // Direct super calls bypass Mockito. Stub only the two throwing Android SDK methods.
    private static ClassReloadingStrategy androidStubs;

    @BeforeClass public static void stubAndroidLifecycle() {
        androidStubs = ClassReloadingStrategy.fromInstalledAgent(ClassReloadingStrategy.Strategy.REDEFINITION);
        new ByteBuddy().redefine(Activity.class)
                .method(namedOneOf("onPause", "onResume")).intercept(StubMethod.INSTANCE)
                .make().load(Activity.class.getClassLoader(), androidStubs);
    }

    @AfterClass public static void restoreAndroidLifecycle() throws Exception {
        androidStubs.reset(Activity.class);
    }

    @Before public void setUp() throws Exception {
        api.when(ApiConfig::get).thenReturn(config);
        when(config.getActiveConfigVersion()).thenReturn(1L);
        when(config.getExternalLiveUrls()).thenReturn(singletonList(PLAYLIST));
        OkGo client = mock(OkGo.class);
        okGo.when(OkGo::getInstance).thenReturn(client);
        hawk.when(() -> Hawk.get(HawkConfig.LIVE_CHANNEL, "")).thenReturn("");

        Handler handler = mock(Handler.class);
        when(handler.post(any(Runnable.class))).thenAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return true;
        });
        doReturn(false).when(activity).isDestroyed();
        doReturn(false).when(activity).isFinishing();
        field("mHandler").set(activity, handler);
        field("liveLoadTag").set(activity, tag);
        field("mStateMachine").set(activity, new LivePlayerStateMachine());
    }

    @Test public void inlineAndExternalChannelsShareOnePlaybackList() throws Exception {
        when(config.getChannelGroupList()).thenReturn(singletonList(group("Inline")));
        hawk.when(() -> Hawk.get(HawkConfig.LIVE_CHANNEL, "")).thenReturn("External");
        Queue<Callback<List<LiveChannelGroup>>> requests = requestsTo(PLAYLIST);

        invoke("onResume");
        succeed(requests.remove(), singletonList(group("External")));

        LivePlayerUiState state = state();
        assertEquals(LiveLoadStatus.Ready.INSTANCE, state.getLoadStatus());
        assertEquals(2, state.getGroups().size());
        assertEquals("Inline", state.getGroups().get(0).getChannels().get(0).getChannelName());
        assertEquals("External", state.getCurrentChannel().getChannelName());
        assertEquals(1, state.getPlayingGroupIndex());
        assertEquals(2, state.getCurrentChannel().getChannelNum());
        assertEquals(singletonList("https://example.test/External"), state.getCurrentChannel().getSourceUrls());
    }

    @Test public void lateCompletionAfterRetryCannotReplaceNewChannels() throws Exception {
        Queue<Callback<List<LiveChannelGroup>>> requests = requestsTo(PLAYLIST);
        invoke("onResume");
        Callback<List<LiveChannelGroup>> first = requests.remove();
        invoke("loadLiveChannels");
        succeed(requests.remove(), singletonList(group("Retry")));
        succeed(first, singletonList(group("Stale")));

        assertEquals("Retry", state().getCurrentChannel().getChannelName());
    }

    @Test public void completionFromChangedConfigStartsFreshLoad() throws Exception {
        Queue<Callback<List<LiveChannelGroup>>> oldRequests = requestsTo(PLAYLIST);
        invoke("onResume");
        String newPlaylist = "https://example.test/new.m3u";
        when(config.getActiveConfigVersion()).thenReturn(2L);
        when(config.getExternalLiveUrls()).thenReturn(singletonList(newPlaylist));
        Queue<Callback<List<LiveChannelGroup>>> newRequests = requestsTo(newPlaylist);
        succeed(oldRequests.remove(), singletonList(group("Stale")));

        assertTrue(state().getLoadStatus() instanceof LiveLoadStatus.Loading);
        assertNull(state().getCurrentChannel());
        succeed(newRequests.remove(), singletonList(group("Current")));
        assertEquals("Current", state().getCurrentChannel().getChannelName());
    }

    @Test public void pausedCompletionBecomesPlayableOnResume() throws Exception {
        Queue<Callback<List<LiveChannelGroup>>> requests = requestsTo(PLAYLIST);
        invoke("onResume");
        invoke("onPause");
        succeed(requests.remove(), singletonList(group("Deferred")));
        assertTrue(state().getLoadStatus() instanceof LiveLoadStatus.Loading);
        assertNull(state().getCurrentChannel());

        invoke("onResume");
        assertEquals("Deferred", state().getCurrentChannel().getChannelName());
        assertTrue(requests.isEmpty());
    }

    @Test public void localProxyChannelsRemainPlayableWithExternalPlaylist() throws Exception {
        String proxy = "http://127.0.0.1:9978/proxy";
        LiveChannelGroup placeholder = new LiveChannelGroup();
        placeholder.setGroupName(proxy);
        when(config.getChannelGroupList()).thenReturn(singletonList(placeholder));
        JsonObject entry = new JsonObject();
        entry.addProperty("group", "Proxy");
        JsonArray lives = new JsonArray();
        lives.add(entry);
        doAnswer(call -> {
            when(config.getChannelGroupList()).thenReturn(singletonList(group("Proxy")));
            return null;
        }).when(config).loadLives(lives);
        Queue<Callback<String>> proxyRequests = requestsTo(proxy);
        Queue<Callback<List<LiveChannelGroup>>> externalRequests = requestsTo(PLAYLIST);

        invoke("onResume");
        succeed(proxyRequests.remove(), lives.toString());
        succeed(externalRequests.remove(), singletonList(group("External")));

        verify(config).loadLives(lives);
        assertEquals("Proxy", state().getCurrentChannel().getChannelName());
        assertEquals("External", state().getGroups().get(1).getChannels().get(0).getChannelName());
    }

    // Capture at the HTTP boundary so both loaders and their activity callbacks run normally.
    @SuppressWarnings("unchecked")
    private <T> Queue<Callback<T>> requestsTo(String url) {
        Queue<Callback<T>> callbacks = new ArrayDeque<>();
        GetRequest<T> request = mock(GetRequest.class, RETURNS_SELF);
        okGo.when(() -> OkGo.<T>get(url)).thenReturn(request);
        doAnswer(call -> callbacks.add(call.getArgument(0))).when(request).execute(any(Callback.class));
        return callbacks;
    }

    private static <T> void succeed(Callback<T> callback, T body) {
        callback.onSuccess(Response.success(false, body, null, null));
    }

    private static LiveChannelGroup group(String name) {
        LiveChannelItem channel = new LiveChannelItem();
        channel.setChannelName(name);
        channel.setChannelUrls(new ArrayList<>(singletonList("https://example.test/" + name)));
        LiveChannelGroup group = new LiveChannelGroup();
        group.setGroupName(name);
        group.setLiveChannels(new ArrayList<>(singletonList(channel)));
        return group;
    }

    private LivePlayerUiState state() throws Exception {
        return ((LivePlayerStateMachine) field("mStateMachine").get(activity)).getState();
    }

    private static Field field(String name) throws Exception {
        Field field = LivePlayActivity.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private void invoke(String name) throws Exception {
        Method method = LivePlayActivity.class.getDeclaredMethod(name);
        method.setAccessible(true);
        method.invoke(activity);
    }
}

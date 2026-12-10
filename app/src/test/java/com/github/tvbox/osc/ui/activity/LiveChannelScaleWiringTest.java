package com.github.tvbox.osc.ui.activity;

import com.github.tvbox.osc.bean.LivePlayerManager;
import com.github.tvbox.osc.data.RoomAccess;
import com.github.tvbox.osc.ui.compose.player.*;
import com.github.tvbox.osc.util.PlayerType;
import com.orhanobut.hawk.Hawk;
import org.json.JSONObject;
import org.junit.Test;
import org.mockito.MockedStatic;
import xyz.doikki.videoplayer.player.VideoView;
import java.lang.reflect.Field;
import java.util.*;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class LiveChannelScaleWiringTest {
    @Test public void scaleSurvivesEngineRebuildBeforeWriterRuns() throws Exception { play(false); }
    @Test public void revisitingChannelBeforeWriterRunsRestoresItsOwnScale() throws Exception { play(true); }

    private void play(boolean revisit) throws Exception {
        Map<String, Object> disk = new HashMap<>();
        Queue<Runnable> writes = new ArrayDeque<>();
        try (MockedStatic<Hawk> hawk = mockStatic(Hawk.class);
             MockedStatic<RoomAccess> room = mockStatic(RoomAccess.class)) {
            hawk.when(() -> Hawk.get(anyString(), any())).thenAnswer(call ->
                    disk.getOrDefault(call.getArgument(0), call.getArgument(1)));
            room.when(() -> RoomAccess.savePreference(anyString(), any())).thenAnswer(call -> {
                String key = call.getArgument(0);
                Object value = call.getArgument(1);
                writes.add(() -> disk.put(key, value));
                return null;
            });
            LivePlayActivity activity = mock(LivePlayActivity.class, CALLS_REAL_METHODS);
            VideoView view = mock(VideoView.class);
            LivePlayerManager manager = new LivePlayerManager();
            LivePlayerStateMachine machine = new LivePlayerStateMachine();
            set(activity, "livePlayerManager", manager);
            set(activity, "mVideoView", view);
            set(activity, "mStateMachine", machine);
            doNothing().when(activity).replaceEngine(anyLong());
            manager.init(view);
            List<LiveChannelModel> channels = new ArrayList<>();
            for (String name : Arrays.asList("A", "B")) {
                channels.add(new LiveChannelModel(0, channels.size(), channels.size()+1, name,
                        Collections.singletonList("线路"), Collections.singletonList("https://example.test/" + name)));
            }
            activity.executeCommand(machine.onChannelsLoaded(Collections.singletonList(
                    new LiveGroupModel(0, "组", "", channels)), "A", 0L));
            activity.executeCommand(machine.selectScaleFromSettings(3, 1L));
            if (revisit) {
                activity.executeCommand(machine.selectChannelFromDrawer(0, 1, 2L));
                activity.executeCommand(machine.selectScaleFromSettings(2, 3L));
                activity.executeCommand(machine.selectChannelFromDrawer(0, 0, 4L));
                assertEquals(3, machine.getState().getPreferences().getScaleType());
            }
            clearInvocations(view);
            activity.executeCommand(machine.selectPlayerTypeFromSettings(PlayerType.SYSTEM, 5L));
            verify(view, atLeastOnce()).setScreenScaleType(3);
            assertEquals(3, manager.getLivePlayerScale());
            assertEquals(3, machine.getState().getPreferences().getScaleType());
            assertEquals(PlayerType.SYSTEM, machine.getState().getPreferences().getPlayerType());
            assertTrue(disk.isEmpty());
            writes.forEach(Runnable::run);
            JSONObject saved = (JSONObject)disk.get("A");
            assertEquals(3, saved.getInt("sc"));
            assertEquals(PlayerType.SYSTEM, saved.getInt("pl"));
            if (revisit) assertEquals(2, ((JSONObject)disk.get("B")).getInt("sc"));
        }
    }

    private void set(LivePlayActivity activity, String name, Object value) throws Exception {
        Field field = LivePlayActivity.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(activity, value);
    }
}

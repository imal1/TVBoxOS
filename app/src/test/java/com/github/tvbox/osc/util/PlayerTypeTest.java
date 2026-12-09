package com.github.tvbox.osc.util;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class PlayerTypeTest {
    @Test public void removedMissingAndUnknownSelectionsUseMedia3() {
        assertEquals(2, PlayerType.normalize(null));
        assertEquals(2, PlayerType.normalize(1));
        assertEquals(2, PlayerType.normalize(99));
    }

    @Test public void onlyNewProgramsInheritTheGlobalPlayer() {
        for (int global : new int[]{0, 10, 11}) {
            assertEquals(global, PlayerType.forVod(false, null, global));
            for (Object invalid : new Object[]{null, "bad", 1, 10.5, 42}) {
                assertEquals(2, PlayerType.forVod(true, invalid, global));
            }
            assertEquals(0, PlayerType.forVod(true, 0, global));
            assertEquals(11, PlayerType.forVod(true, "11", global));
        }
    }

    @Test public void firstHistorySaveKeepsThePlayerOnReopen() {
        for (int global : new int[]{0, 10, 11}) {
            String saved = PlayerType.initialVodConfig(global);
            JsonObject reopened = JsonParser.parseString(saved).getAsJsonObject();
            int stored = reopened.get("pl").getAsInt();
            assertEquals(global, stored);
            assertEquals(global, PlayerType.forVod(true, stored, 2));
            assertEquals(2, PlayerType.forVod(true, null, global));
        }
    }

    @Test public void cyclingSkipsRemovedAndUnavailablePlayers() {
        assertEquals(2, PlayerType.next(0, false, false));
        assertEquals(0, PlayerType.next(2, false, false));
        assertEquals(10, PlayerType.next(2, true, true));
        assertEquals(11, PlayerType.next(2, false, true));
        assertEquals(11, PlayerType.next(10, true, true));
        assertEquals(0, PlayerType.next(11, true, true));
    }

    @Test public void supportedSelectionsKeepTheirPersistentIds() {
        for (int id : new int[]{0, 2, 10, 11}) {
            assertEquals(id, PlayerType.normalize(id));
        }
    }
}

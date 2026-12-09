package com.github.tvbox.osc.util;

import com.google.gson.JsonObject;

public final class PlayerType {
    public static final int SYSTEM = 0;
    public static final int MEDIA3 = 2;
    public static final int MX = 10;
    public static final int REEX = 11;

    private PlayerType() {}

    public static int normalize(Integer stored) {
        if (stored != null && (stored == SYSTEM || stored == MX || stored == REEX)) return stored;
        return MEDIA3;
    }

    public static String initialVodConfig(int globalPlayer) {
        JsonObject config = new JsonObject();
        config.addProperty("pl", normalize(globalPlayer));
        return config.toString();
    }

    public static int forVod(boolean hasHistory, Object storedPlayer, int globalPlayer) {
        if (!hasHistory) return normalize(globalPlayer);
        if (storedPlayer instanceof Integer) return normalize((Integer) storedPlayer);
        if (storedPlayer instanceof String) {
            try {
                return normalize(Integer.parseInt((String) storedPlayer));
            } catch (NumberFormatException ignored) {
                return MEDIA3;
            }
        }
        return MEDIA3;
    }

    public static int next(int current, boolean mxInstalled, boolean reexInstalled) {
        switch (normalize(current)) {
            case SYSTEM: return MEDIA3;
            case MEDIA3: if (mxInstalled) return MX;
            case MX: if (reexInstalled) return REEX;
            default: return SYSTEM;
        }
    }
}

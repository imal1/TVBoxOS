package com.github.tvbox.osc.base;

import android.app.Application;

import com.github.tvbox.osc.data.AppDataManager;
import com.github.tvbox.osc.server.ControlManager;
import com.github.tvbox.osc.data.StartupRecovery;
import com.github.tvbox.osc.util.HawkConfig;
import com.github.tvbox.osc.util.OkGoHelper;
import com.github.tvbox.osc.util.PlayerType;
import com.github.tvbox.osc.data.RoomAccess;
import com.orhanobut.hawk.Hawk;

/**
 * Application entry point. Initializes Hawk, OkGo/DoH, 9978 ControlManager, and Room AppDataManager.
 * Legacy LoadSir and AutoSize have been removed after full Compose for TV migration.
 */
public class App extends Application {
    private static App instance;

    @Override
    public void onCreate() {
        super.onCreate();
        if (android.os.Process.isIsolated()) return;
        instance = this;
        AppDataManager.init();
        startup = StartupRecovery.forApplication(this::initializeServices);
        startup.start();
    }

    private StartupRecovery startup;
    private boolean initialized;

    public StartupRecovery getStartup() {
        return startup;
    }

    private void initializeServices() {
        if (!initialized) initParams();
        OkGoHelper.init();
        if (!initialized) {
            ControlManager.init(this);
            initialized = true;
        }
    }

    private void initParams() {
        Hawk.init(this).build();
        RoomAccess.putPreference(HawkConfig.DEBUG_OPEN, false);
        Integer stored = Hawk.get(HawkConfig.PLAY_TYPE);
        int selected = PlayerType.normalize(stored);
        if (stored == null || stored != selected) {
            RoomAccess.putPreference(HawkConfig.PLAY_TYPE, selected);
        }
    }

    public static App getInstance() {
        return instance;
    }
}

package com.github.tvbox.osc.server;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;

import com.github.tvbox.osc.event.RefreshEvent;
import com.github.tvbox.osc.receiver.SearchReceiver;

import org.greenrobot.eventbus.EventBus;

import java.io.IOException;


/**
 * @author pj567
 * @date :2021/1/4
 * @description:
 */
public class ControlManager {
    private static ControlManager instance;
    private RemoteServer mServer = null;
    public static Context mContext;

    private ControlManager() {

    }

    public static ControlManager get() {
        if (instance == null) {
            synchronized (ControlManager.class) {
                if (instance == null) {
                    instance = new ControlManager();
                }
            }
        }
        return instance;
    }

    public static void init(Context context) {
        mContext = context;
    }

    public String getAddress(boolean local) {
        RemoteServer server = mServer;
        if (server == null || !server.isStarting()) {
            return "";
        }
        return local ? server.getLoadAddress() : server.getServerAddress();
    }

    public boolean isRunning() {
        RemoteServer server = mServer;
        return server != null && server.isStarting();
    }

    public synchronized void startServer() {
        if (mServer != null && mServer.isStarting()) {
            return;
        }
        mServer = null;
        if (RemoteServer.serverPort < 9978 || RemoteServer.serverPort >= 9999) {
            RemoteServer.serverPort = 9978;
        }
        do {
            RemoteServer candidate = new RemoteServer(RemoteServer.serverPort, mContext);
            candidate.setDataReceiver(new DataReceiver() {
                @Override
                public void onTextReceived(String text) {
                    if (!TextUtils.isEmpty(text)) {
                        Intent intent = new Intent();
                        Bundle bundle = new Bundle();
                        bundle.putString("title", text);
                        intent.setAction(SearchReceiver.action);
                        intent.setPackage(mContext.getPackageName());
                        intent.setComponent(new ComponentName(mContext, SearchReceiver.class));
                        intent.putExtras(bundle);
                        mContext.sendBroadcast(intent);
                    }
                }

                @Override
                public void onApiReceived(String url) {
                    EventBus.getDefault().post(new RefreshEvent(RefreshEvent.TYPE_API_URL_CHANGE, url));
                }

                @Override
                public void onPushReceived(String url) {
                    EventBus.getDefault().post(new RefreshEvent(RefreshEvent.TYPE_PUSH_URL, url));
                }
            });
            try {
                candidate.start();
                mServer = candidate;
                break;
            } catch (IOException ex) {
                RemoteServer.serverPort++;
                candidate.stop();
            }
        } while (RemoteServer.serverPort < 9999);
    }

    public synchronized void stopServer() {
        if (mServer != null) {
            if (mServer.isStarting()) {
                mServer.stop();
            }
            mServer = null;
        }
    }
}
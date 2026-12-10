package com.github.tvbox.osc.receiver;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.github.tvbox.osc.ui.compose.TvMainActivity;
import com.github.tvbox.osc.ui.compose.nav.TvInternalCommandBus;

/**
 * Non-exported receiver that routes LAN remote search broadcasts (9978) through the in-process
 * TvInternalCommandBus and brings TvMainActivity to the foreground without trusting external extras.
 */
public class SearchReceiver extends BroadcastReceiver {
    public static String action = "android.content.movie.search.Action";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (action.equals(intent.getAction()) && intent.getExtras() != null) {
            String title = intent.getExtras().getString("title");
            if (!TvInternalCommandBus.enqueueRemoteSearch(title)) {
                return;
            }
            Intent newIntent = new Intent(context, TvMainActivity.class);
            newIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            context.startActivity(newIntent);
        }
    }
}

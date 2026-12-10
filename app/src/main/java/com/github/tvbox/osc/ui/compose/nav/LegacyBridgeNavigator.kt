package com.github.tvbox.osc.ui.compose.nav

import android.content.Context
import android.content.Intent
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.ui.activity.LivePlayActivity
import com.github.tvbox.osc.ui.activity.PlayActivity

/**
 * Explicit Intent launcher from the Compose TV shell to standalone player Activities
 * (PlayActivity & LivePlayActivity). All legacy non-player Activities have been retired.
 */
object LegacyBridgeNavigator {

    fun openLivePlayer(context: Context) {
        context.startActivity(Intent(context, LivePlayActivity::class.java))
    }

    /**
     * Preserves PlayActivity's case-sensitive Intent extra contract: "VodInfo" and "sourceKey".
     */
    fun openVodPlayer(context: Context, vodInfo: VodInfo, sourceKey: String) {
        val intent = Intent(context, PlayActivity::class.java).apply {
            putExtra("VodInfo", vodInfo)
            putExtra("sourceKey", sourceKey)
        }
        context.startActivity(intent)
    }
}

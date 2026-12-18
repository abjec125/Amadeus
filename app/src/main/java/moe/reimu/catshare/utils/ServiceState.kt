package io.github.abjec125.amadeus.share.utils

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import dev.local.sunwindowdemo.BuildConfig

object ServiceState {
    const val ACTION_QUERY_RECEIVER_STATE = "${BuildConfig.APPLICATION_ID}.QUERY_RECEIVER_STATE"
    const val ACTION_UPDATE_RECEIVER_STATE = "${BuildConfig.APPLICATION_ID}.UPDATE_RECEIVER_STATE"
    const val ACTION_STOP_SERVICE = "${BuildConfig.APPLICATION_ID}.STOP_SERVICE"
    private const val PREFS_NAME = "amadeus_share_state"
    private const val KEY_RECEIVER_RUNNING = "receiver_running"
    private const val GATT_SERVICE_CLASS =
        "io.github.abjec125.amadeus.share.services.GattServerService"

    fun getQueryIntent() = Intent(ACTION_QUERY_RECEIVER_STATE)
    fun getUpdateIntent(isRunning: Boolean) = Intent(ACTION_UPDATE_RECEIVER_STATE).apply {
        putExtra("isRunning", isRunning)
    }

    fun getStopIntent() = Intent(ACTION_STOP_SERVICE)

    /** GattServerService 与 TileService 不在同一进程，必须 commit 落盘。 */
    fun setReceiverRunning(context: Context, running: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_RECEIVER_RUNNING, running)
            .commit()
    }

    fun isReceiverRunning(context: Context): Boolean {
        val running = try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            am?.getRunningServices(Int.MAX_VALUE)?.any {
                it.service.className == GATT_SERVICE_CLASS
            } == true
        } catch (t: Throwable) {
            false
        }

        // ActivityManager 是权威来源；false 时清掉可能残留的旧标志，避免“点了没反应”。
        if (!running && isPrefRunning(context)) {
            setReceiverRunning(context, false)
        }
        return running
    }

    private fun isPrefRunning(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_RECEIVER_RUNNING, false)
    }
}
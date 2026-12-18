package io.github.abjec125.amadeus.share.services


import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import io.github.abjec125.amadeus.share.StartReceiverActivity
import io.github.abjec125.amadeus.share.utils.ServiceState
import io.github.abjec125.amadeus.share.utils.TAG
import io.github.abjec125.amadeus.share.utils.registerInternalBroadcastReceiver
import java.lang.ref.WeakReference
import kotlin.random.Random

class ReceiverTileService : TileService() {
    private class MyReceiver(tileService: ReceiverTileService) : BroadcastReceiver() {
        private val serviceRef = WeakReference(tileService)

        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == ServiceState.ACTION_UPDATE_RECEIVER_STATE) {
                serviceRef.get()?.onRunningStateChanged(
                    intent.getBooleanExtra("isRunning", false)
                )
            }
        }

    }

    private var receiver: MyReceiver? = null
    // 由服务状态广播维护，避免 onClick 依赖可能被覆盖的 qsTile.state
    @Volatile
    private var isRunning = false

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    override fun onClick() {
        // 与 App 内点「接收」走同一条通道：启动透明 StartReceiverActivity，
        // 它 onCreate 里 startService(GattServerService) 后立刻 finish。
        // 关键：Activity resume 让进程进入 TOP，服务在 TOP 状态启动，BLE 广播的
        // App Importance = higher than Foreground Service，对端才会读 GATT 特征值。
        // 之前改成纯 root 静默拉起，进程只是普通 FGS，对端报「蓝牙不可连接」。
        // 主题透明+禁动画+立刻finish(<1秒)，不会像20秒保活那样卡视频。
        val running = ServiceState.isReceiverRunning(this)
        isRunning = running
        Log.d(TAG, "tile onClick via Activity, running=$running")
        val intent = StartReceiverActivity.getIntent(this, running)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    this,
                    Random.nextInt(),
                    intent,
                    PendingIntent.FLAG_IMMUTABLE
                )
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun onRunningStateChanged(enabled: Boolean) {
        isRunning = enabled
        qsTile?.state = if (enabled) {
            Tile.STATE_ACTIVE
        } else {
            Tile.STATE_INACTIVE
        }
        qsTile?.updateTile()
    }

    override fun onStartListening() {
        super.onStartListening()
        Log.d(TAG, "onStartListening")
        isRunning = ServiceState.isReceiverRunning(this)
        onRunningStateChanged(isRunning)

        val r = MyReceiver(this)
        registerInternalBroadcastReceiver(
            r, IntentFilter().apply {
                addAction(ServiceState.ACTION_UPDATE_RECEIVER_STATE)
            }
        )
        receiver = r

        sendBroadcast(ServiceState.getQueryIntent())
    }

    override fun onStopListening() {
        super.onStopListening()
        Log.d(TAG, "onStopListening")
        receiver?.let {
            unregisterReceiver(it)
        }
        receiver = null
    }
}
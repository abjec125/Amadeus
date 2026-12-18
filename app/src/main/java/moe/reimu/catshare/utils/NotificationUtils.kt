package io.github.abjec125.amadeus.share.utils

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast
import androidx.annotation.RequiresPermission
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.abjec125.amadeus.share.MainActivity
import dev.local.sunwindowdemo.R

object NotificationUtils {
    const val RECEIVER_FG_CHAN_ID = "RECEIVER_FG"
    const val SENDER_CHAN_ID = "SENDER"
    const val RECEIVER_CHAN_ID = "RECEIVER"
    const val OTHER_CHAN_ID = "OTHER"
    // 焦点通知专用渠道。注意：egg 是系统应用（固定重要性），LOW 也能提升为胶囊；
    // 第三方 App 必须用 HIGH，否则不弹胶囊、也不会 heads-up，只在下拉栏可见。
    const val FOCUS_CHAN_ID = "TRANSFER_FOCUS2"

    const val GATT_SERVER_FG_ID = 1
    // 焦点通知专用 id（普通通知，可划掉；对齐 egg）
    const val RECEIVER_FG_ID = 2
    const val SENDER_FG_ID = 3
    // 前台服务保活通知专用 id（低调、不 promoted、不弹窗），与焦点通知分离，
    // 避免焦点通知划掉后被 FGS 强制重新显示。
    const val RECEIVER_KEEP_ID = 12
    const val SENDER_KEEP_ID = 13

    // ---- 焦点通知（Live Updates / 状态栏胶囊）----
    // 大通知只在传输开始 notify 一次；进度阶段只更新状态栏胶囊，不再 notify 大通知，
    // 因此划掉后不会反复弹出。点胶囊时通过广播唤出缓存的最新大通知。
    private const val ACTION_SHOW_FOCUS = "io.github.abjec125.amadeus.share.SHOW_TRANSFER_NOTIFICATION"

    // 缓存最近一次焦点通知，供"点胶囊唤出大通知"使用
    @Volatile
    private var cachedFocusId = -1
    @Volatile
    private var cachedFocusNotification: Notification? = null

    /** 缓存焦点通知但不发布（进度阶段用：只更新胶囊，不重建大通知） */
    fun cacheFocus(id: Int, n: Notification) {
        cachedFocusId = id
        cachedFocusNotification = n
    }

    /** 发布焦点通知并缓存（开始阶段用） */
    @RequiresPermission(Manifest.permission.POST_NOTIFICATIONS)
    fun postFocus(context: Context, id: Int, n: Notification) {
        cacheFocus(id, n)
        try {
            NotificationManagerCompat.from(context).notify(id, n)
        } catch (t: Throwable) {
            Log.w("AmadeusShareNotify", "postFocus failed: ${t.javaClass.simpleName}")
        }
    }

    /** 重新显示缓存的焦点通知（点胶囊时调用） */
    @RequiresPermission(Manifest.permission.POST_NOTIFICATIONS)
    fun showCachedFocus(context: Context) {
        val n = cachedFocusNotification ?: return
        val id = cachedFocusId
        if (id < 0) return
        try {
            NotificationManagerCompat.from(context).notify(id, n)
            Log.i("AmadeusShareNotify", "showCachedFocus: re-posted id=$id")
        } catch (t: Throwable) {
            Log.w("AmadeusShareNotify", "showCachedFocus failed: ${t.javaClass.simpleName}")
        }
    }

    /** 接收 SystemUI hook 的"点胶囊"广播，唤出大通知 */
    class FocusShowReceiver : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (ACTION_SHOW_FOCUS != intent.action) return
            if (CHIP_TOKEN != intent.getStringExtra("token")) return
            showCachedFocus(context)
        }
    }

    // ---- hook SystemUI 进度胶囊兜底（与 Amadeus 模块 TransferChip 共享协议）----
    private const val CHIP_ACTION = "io.github.abjec125.amadeus.share.TRANSFER_PROGRESS"
    private const val CHIP_TOKEN = "amadeus_transfer_chip_v9"

    /** 把传输进度推送给 SystemUI hook，在状态栏画胶囊。percent<0 表示准备/确认阶段。 */
    fun pushTransferChip(context: Context, percent: Int, title: String?) {
        try {
            val i = Intent(CHIP_ACTION)
                .putExtra("token", CHIP_TOKEN)
                .putExtra("percent", percent)
                .putExtra("title", title)
            context.sendBroadcast(i)
        } catch (t: Throwable) {
            Log.w("AmadeusShareNotify", "pushTransferChip failed: ${t.javaClass.simpleName}")
        }
    }

    /** 传输结束，通知 SystemUI hook 移除胶囊。 */
    fun clearTransferChip(context: Context) {
        try {
            val i = Intent(CHIP_ACTION)
                .putExtra("token", CHIP_TOKEN)
                .putExtra("done", true)
            context.sendBroadcast(i)
        } catch (t: Throwable) {
            Log.w("AmadeusShareNotify", "clearTransferChip failed: ${t.javaClass.simpleName}")
        }
    }

    fun createChannels(context: Context) {
        val manager = NotificationManagerCompat.from(context)
        val channels = listOf(
            NotificationChannelCompat.Builder(
                RECEIVER_FG_CHAN_ID,
                NotificationManagerCompat.IMPORTANCE_LOW
            ).setName("Receiver persistent notification (can be disabled)").build(),
            NotificationChannelCompat.Builder(
                SENDER_CHAN_ID,
                NotificationManagerCompat.IMPORTANCE_HIGH
            ).setName("Sending files").build(),
            NotificationChannelCompat.Builder(
                RECEIVER_CHAN_ID,
                NotificationManagerCompat.IMPORTANCE_HIGH
            ).setName("Receiving files").build(),
            NotificationChannelCompat.Builder(
                OTHER_CHAN_ID,
                NotificationManagerCompat.IMPORTANCE_DEFAULT
            ).setName("Other notifications").build(),
            // 焦点通知专用：HIGH importance（第三方 App 必须 HIGH 才会被提升为胶囊/弹通知）。
            // 注意渠道重要性创建后不可改，改级别必须用新 channel id。
            NotificationChannelCompat.Builder(
                FOCUS_CHAN_ID,
                NotificationManagerCompat.IMPORTANCE_HIGH
            ).setName("传输进度").build(),
        )
        manager.createNotificationChannelsCompat(channels)
    }

    /**
     * 构建"有人要发文件给你"的焦点通知（状态栏时间旁胶囊）。
     *
     * 严格满足 Android 官方 Live Updates 晋升要求：
     *  - contentTitle 非空
     *  - setOngoing(true)（FLAG_ONGOING_EVENT）
     *  - setRequestPromotedOngoing(true)
     *  - 允许样式 BigTextStyle（无自定义 RemoteViews / 非 groupSummary / 非 colorized）
     *  - 通知渠道 IMPORTANCE_HIGH（非 IMPORTANCE_MIN）
     *  - setShortCriticalText 提供胶囊文案（≤7 字符）
     * 最终是否出现胶囊由系统决定；不满足时系统自动退化为普通通知，无需兜底。
     */
    @RequiresPermission(Manifest.permission.POST_NOTIFICATIONS)
    fun buildPromotedReceiveNotification(
        context: Context,
        liveKey: String,
        senderName: String,
        fileName: String,
        fileCount: Int,
        acceptIntent: PendingIntent,
        rejectIntent: PendingIntent,
    ): Notification {
        val body = if (fileCount > 1) "$fileName 等 $fileCount 个文件" else fileName
        // 用 FOCUS 低优先级渠道（对齐 egg），只下拉可见、不 heads-up；点通知打开 App
        val builder = NotificationCompat.Builder(context, FOCUS_CHAN_ID)
            .setSmallIcon(R.drawable.ic_downloading)
            .setContentTitle(senderName)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, 0,
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            )
            .addAction(R.drawable.ic_done, "接收", acceptIntent)
            .addAction(R.drawable.ic_close, "拒绝", rejectIntent)

        // 胶囊文案：≤7 字符（"接收文件"）
        builder.setShortCriticalText("接收文件")

        // 始终请求提升。划掉大通知后系统原生会降级为状态栏小胶囊，
        // 不能用 deleteIntent + setRequestPromotedOngoing(false) 干预，否则胶囊彻底消失。
        builder.setRequestPromotedOngoing(true)

        // 系统原生焦点通知胶囊已能正常工作（对齐 egg），不再推送到 hook 自绘胶囊。

        val n = builder.build()

        // 官方 Live Updates 三层诊断：权限/用户开关 → 结构资格 → 系统是否真的提升。
        if (android.os.Build.VERSION.SDK_INT >= 36) {
            try {
                val nm = context.getSystemService(android.app.NotificationManager::class.java)
                val allowed = nm.canPostPromotedNotifications()
                val promotable = n.hasPromotableCharacteristics()
                val promoted = (n.flags and android.app.Notification.FLAG_PROMOTED_ONGOING) != 0
                Log.i(
                    "AmadeusShareNotify",
                    "LiveUpdate allowed=$allowed promotable=$promotable promoted=$promoted flags=${n.flags}"
                )
            } catch (t: Throwable) {
                Log.w("AmadeusShareNotify", "LiveUpdate diagnose failed: ${t.javaClass.simpleName}: ${t.message}")
            }
        }

        return n
    }

    /**
     * 构建带进度的焦点通知（ProgressStyle），用于接收/发送传输中显示进度条。
     * ProgressStyle 是官方允许的 Live Updates 样式之一，配合 setRequestPromotedOngoing 可在胶囊显示进度。
     */
    @RequiresPermission(Manifest.permission.POST_NOTIFICATIONS)
    fun buildProgressNotification(
        context: Context,
        channelId: String,
        smallIcon: Int,
        contentTitle: String,
        subText: String,
        contentText: String,
        progress: Int, // 0..100；<0 表示不确定进度（准备阶段）
        cancelIntent: PendingIntent?,
        liveKey: String,
    ): Notification {
        val contentIntent = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val shortText = if (progress in 0..100) "$progress%" else contentTitle

        // 严格对齐系统彩蛋 egg 的 UniverseProgressNotifier：
        // 用原生 Notification.Builder + 原生 ProgressStyle + setProgressTrackerIcon + setFlag(ONGOING_EVENT)，
        // 这样进度阶段才会被系统提升为状态栏胶囊（Compat 版 ProgressStyle 在进度阶段不会出胶囊）。
        if (android.os.Build.VERSION.SDK_INT >= 36) {
            return try {
                val trackerIcon = android.graphics.drawable.Icon.createWithResource(context, smallIcon)
                val style = android.app.Notification.ProgressStyle()
                    .setProgressTrackerIcon(trackerIcon)
                    .setProgressSegments(listOf(android.app.Notification.ProgressStyle.Segment(100)))
                if (progress < 0) {
                    style.setProgressIndeterminate(true)
                } else {
                    style.setProgress(progress.coerceIn(0, 100))
                }
                val nb = android.app.Notification.Builder(context, channelId)
                    .setSmallIcon(smallIcon)
                    .setContentTitle(contentTitle)
                    .setSubText(subText)
                    .setContentText(contentText)
                    .setCategory(android.app.Notification.CATEGORY_PROGRESS)
                    .setContentIntent(contentIntent)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setLocalOnly(true)
                    .setFlag(android.app.Notification.FLAG_ONGOING_EVENT, true)
                    .setRequestPromotedOngoing(true)
                    .setShortCriticalText(shortText)
                    .setStyle(style)
                if (cancelIntent != null) {
                    nb.addAction(android.R.drawable.ic_delete, "取消", cancelIntent)
                }
                val n = nb.build()
                diagnosePromotable("progress", n)
                n
            } catch (t: Throwable) {
                Log.w("AmadeusShareNotify", "native progress build failed, fallback compat: ${t.javaClass.simpleName}: ${t.message}")
                buildProgressCompat(context, channelId, smallIcon, contentTitle, subText, contentText, progress, cancelIntent, contentIntent, shortText)
            }
        }

        return buildProgressCompat(context, channelId, smallIcon, contentTitle, subText, contentText, progress, cancelIntent, contentIntent, shortText)
    }

    /** 进度通知的 NotificationCompat 兜底路径（API<36 或原生构造失败） */
    @RequiresPermission(Manifest.permission.POST_NOTIFICATIONS)
    private fun buildProgressCompat(
        context: Context, channelId: String, smallIcon: Int,
        contentTitle: String, subText: String, contentText: String, progress: Int,
        cancelIntent: PendingIntent?, contentIntent: PendingIntent, shortText: String,
    ): Notification {
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(smallIcon)
            .setContentTitle(contentTitle)
            .setSubText(subText)
            .setContentText(contentText)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .setContentIntent(contentIntent)
            .setShortCriticalText(shortText)
        if (cancelIntent != null) {
            builder.addAction(android.R.drawable.ic_delete, "取消", cancelIntent)
        }
        if (android.os.Build.VERSION.SDK_INT >= 36) {
            val seg = NotificationCompat.ProgressStyle.Segment(100)
            val ps = NotificationCompat.ProgressStyle()
                .setProgress(progress.coerceIn(0, 100))
                .setProgressSegments(listOf(seg))
            if (progress < 0) ps.setProgressIndeterminate(true)
            builder.setStyle(ps)
        } else {
            builder.setProgress(100, progress.coerceIn(0, 100), progress < 0)
        }
        builder.setRequestPromotedOngoing(true)
        val n = builder.build()
        diagnosePromotable("progress-compat", n)
        return n
    }

    /** 焦点通知晋升诊断：每次只打一次，避免进度阶段刷屏 */
    private var lastDiagnose = ""
    private fun diagnosePromotable(tag: String, n: Notification) {
        if (android.os.Build.VERSION.SDK_INT < 36) return
        try {
            val promotable = n.hasPromotableCharacteristics()
            val promoted = (n.flags and android.app.Notification.FLAG_PROMOTED_ONGOING) != 0
            val key = "$tag|$promotable|$promoted"
            if (key == lastDiagnose) return
            lastDiagnose = key
            Log.i("AmadeusShareNotify", "LiveUpdate $tag promotable=$promotable promoted=$promoted flags=${n.flags}")
        } catch (t: Throwable) {
            Log.w("AmadeusShareNotify", "diagnose failed: ${t.javaClass.simpleName}")
        }
    }

    /** 前台服务保活通知：低调、不提升为焦点、不弹窗，只做 FGS 保活 */
    @RequiresPermission(Manifest.permission.POST_NOTIFICATIONS)
    fun buildKeepNotification(context: Context, title: String, text: String): Notification =
        NotificationCompat.Builder(context, RECEIVER_FG_CHAN_ID)
            .setSmallIcon(R.drawable.ic_downloading)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

    /** 查询系统是否允许本 App 发布焦点通知（API 36+）；否则 false */
    fun canPostPromoted(context: Context): Boolean = try {
        if (android.os.Build.VERSION.SDK_INT >= 36) {
            context.getSystemService(android.app.NotificationManager::class.java)
                .canPostPromotedNotifications()
        } else false
    } catch (t: Throwable) {
        Log.w("AmadeusShareNotify", "canPostPromoted: ${t.javaClass.simpleName}")
        false
    }

    fun showBusyToast(context: Context) {
        Toast.makeText(context, R.string.app_busy_toast, Toast.LENGTH_LONG).show()
    }

    fun showBluetoothToast(context: Context) {
        Toast.makeText(context, R.string.bluetooth_disabled, Toast.LENGTH_LONG).show()
    }

    fun showWifiToast(context: Context) {
        Toast.makeText(context, R.string.wifi_disabled, Toast.LENGTH_LONG).show()
    }
}

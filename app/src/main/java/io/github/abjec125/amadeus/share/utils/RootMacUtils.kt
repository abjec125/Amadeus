package io.github.abjec125.amadeus.share.utils

import io.github.abjec125.amadeus.share.AppSettings
import android.content.Context
import android.net.wifi.p2p.WifiP2pManager
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * MAC 地址读取（去 Shizuku / Amadeus 自写版）。
 *
 * 互传联盟协议把 p2p0 的 MAC 作为认证信息填进 P2pInfo.mac。Android 10+ 不再允许普通
 * App 读取 MAC，CatShare 原版用 Shizuku user-service（root 进程）读。本实现直接用
 * KernelSU/Magisk 的 su，不依赖 Shizuku，双兜底：
 *   1) root shell 读 /sys/class/net/p2p0/address
 *   2) WifiP2pManager.requestDeviceInfo()（普通进程即可拿 P2P deviceAddress）
 * 同时保留手动配置优先。
 *
 * 接口签名与 ShizukuUtils 完全一致，调用点只需改类名。
 */
object RootMacUtils {
    private const val TAG = "AmadeusShareRootMac"

    /** 与 ShizukuUtils.getMacAddress(context, name, callback) 同签名 */
    fun getMacAddress(context: Context, name: String, l: (String?) -> Unit) {
        // 手动配置优先（和原版一致）
        if (name == "p2p0") {
            val manualMac = try {
                AppSettings(context).manualMacAddress
            } catch (t: Throwable) {
                ""
            }
            if (!manualMac.isNullOrEmpty()) {
                Log.d(TAG, "Using manual MAC: $manualMac")
                l(normalize(manualMac))
                return
            }
        }
        // su 读网卡，放后台线程（不能阻塞主线程）
        Thread {
            val result = getMacAddressByName(name)
            l(result)
        }.start()
    }

    /** suspend 版，与 ShizukuUtils.getMacAddress(context,name) 同签名 */
    suspend fun getMacAddress(context: Context, name: String): String? {
        val fut = CompletableDeferred<String?>()
        getMacAddress(context, name) { fut.complete(it) }
        return fut.await()
    }

    /** 与 ShizukuUtils.getP2pDeviceAddress 同签名（context/p2pManager/channel 保留兼容） */
    suspend fun getP2pDeviceAddress(
        context: Context,
        p2pManager: WifiP2pManager,
        channel: WifiP2pManager.Channel
    ): String? {
        // 先走 su 读 p2p0
        getMacAddress(context, "p2p0")?.let { return it }
        // 退一步：用传入的 channel 直接问 WifiP2pManager（已经是 P2P 组场景）
        return try {
            val fut = CompletableDeferred<String?>()
            p2pManager.requestDeviceInfo(channel) { info ->
                fut.complete(
                    info?.deviceAddress?.takeIf {
                        it.isNotEmpty() && it != "02:00:00:00:00:00"
                    }
                )
            }
            kotlinx.coroutines.withTimeoutOrNull(3000) { fut.await() }
        } catch (t: Throwable) {
            Log.w(TAG, "requestDeviceInfo failed: ${t.javaClass.simpleName}")
            null
        }
    }

    /** 同步读指定网卡 MAC：sysfs -> ip link -> WifiP2pManager */
    private fun getMacAddressByName(name: String): String? {
        readMacViaShell(name)?.let {
            Log.i(TAG, "MAC via su: $it")
            return it
        }
        Log.w(TAG, "MAC unavailable for $name (root granted?)")
        return null
    }

    private fun readMacViaShell(name: String): String? {
        val cmds = listOf(
            "cat /sys/class/net/$name/address 2>/dev/null",
            "ip link show $name 2>/dev/null | grep -o 'link/ether [0-9a-fA-F:]*' | awk '{print \$2}'"
        )
        for (cmd in cmds) {
            val out = suRun(cmd) ?: continue
            val mac = normalize(out.lines().firstOrNull())
            if (mac != null) return mac
        }
        return null
    }

    /** su -c 执行命令，返回 stdout */
    private fun suRun(cmd: String): String? {
        return try {
            val p = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
            val out = BufferedReader(InputStreamReader(p.inputStream)).use { it.readText() }
            p.waitFor(3, TimeUnit.SECONDS)
            out.takeIf { it.isNotBlank() }
        } catch (t: Throwable) {
            Log.w(TAG, "suRun failed: ${t.javaClass.simpleName}: ${t.message}")
            null
        }
    }

    /** 校验并规范化 MAC（6 段十六进制） */
    private fun normalize(raw: String?): String? {
        val m = raw?.trim()?.lowercase() ?: return null
        if (!MAC_REGEX.matches(m)) return null
        if (m == "02:00:00:00:00:00" || m.all { it == '0' || it == ':' }) return null
        return m
    }

    /** root 自检 */
    fun hasRoot(): Boolean = suRun("id -u")?.trim() == "0"

    private val MAC_REGEX = Regex("^([0-9a-f]{2}:){5}[0-9a-f]{2}$")
}

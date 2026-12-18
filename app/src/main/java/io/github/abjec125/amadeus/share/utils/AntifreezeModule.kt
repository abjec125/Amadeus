package io.github.abjec125.amadeus.share.utils

import android.content.Context
import android.util.Log
import dev.local.sunwindowdemo.core.RootCommand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 检测/安装 KernelSU 防冻模块 amadeus_antifreeze。
 *
 * 背景：MIUI/HyperOS 会用 cgroup v2 冻结后台进程（cgroup.freeze=1 / wchan=do_freezer_trap），
 * 导致接收服务的 GATT 回调与 WiFi-P2P 广播收不到，磁贴冷启动接收失败。
 * 进程内线程无法自救（被冻即停摆），必须由进程外的 root 守护持续把 cgroup.freeze 刷回 0。
 * 该模块开机自启，独立于 App 进程。
 *
 * 安装策略（用户显式同意后）：把 assets 里的 module.prop/service.sh 写到
 * /data/adb/modules/amadeus_antifreeze/，设权限后立即执行 service.sh 起守护。
 */
object AntifreezeModule {
    private const val TAG = "AmadeusAntifreeze"
    private const val MODULE_ID = "amadeus_antifreeze"
    private const val MODULE_DIR = "/data/adb/modules/$MODULE_ID"

    /** 模块是否已安装（module.prop 存在即认为已装）。 */
    suspend fun isInstalled(context: Context): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            RootCommand.run(context, "[ -f $MODULE_DIR/module.prop ] && echo yes || echo no")
                .trim() == "yes"
        }.getOrDefault(false)
    }

    /**
     * 安装模块并立即启动守护。需在已取得 root 授权后调用。
     * @return 成功 true；失败 false（调用方可提示）。
     */
    suspend fun install(context: Context): Boolean = withContext(Dispatchers.IO) {
        try {
            val prop = context.assets.open("$MODULE_ID/module.prop").readBytes()
            val service = context.assets.open("$MODULE_ID/service.sh").readBytes()
            // 先写到 app 私有目录（root 可读），再用 su 搬到模块目录并设权限
            val tmpProp = File(context.cacheDir, "amf_module.prop")
            val tmpService = File(context.cacheDir, "amf_service.sh")
            tmpProp.writeBytes(prop)
            tmpService.writeBytes(service)
            val script = buildString {
                append("mkdir -p $MODULE_DIR; ")
                append("cp ${tmpProp.absolutePath} $MODULE_DIR/module.prop; ")
                append("cp ${tmpService.absolutePath} $MODULE_DIR/service.sh; ")
                append("chmod 644 $MODULE_DIR/module.prop; ")
                append("chmod 755 $MODULE_DIR/service.sh; ")
                // 立即启动守护（service.sh 内部会 (...)& 后台化并等待 boot_completed）
                append("nohup sh $MODULE_DIR/service.sh >/dev/null 2>&1 & ")
                append("echo installed")
            }
            val out = RootCommand.run(context, script, timeoutSeconds = 25)
            Log.i(TAG, "install result: $out")
            out.contains("installed")
        } catch (t: Throwable) {
            Log.w(TAG, "install failed: ${t.javaClass.simpleName}: ${t.message}")
            false
        }
    }
}

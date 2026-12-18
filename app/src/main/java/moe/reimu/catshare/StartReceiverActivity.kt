package io.github.abjec125.amadeus.share

import dev.local.sunwindowdemo.R

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import io.github.abjec125.amadeus.share.services.GattServerService

class StartReceiverActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 与 catshare / easyshare 上游一致：启动/停止服务后立即 finish。
        // 之前的 20 秒透明保活会抢占前台，导致看视频时画面定格/声音停止、桌面划不动十几秒；
        // 真正的收发靠 GattServerService 自己 startForeground 的前台服务，不需要 Activity 保活。
        // 进程防冻由 KernelSU 模块 amadeus_antifreeze 在进程外持续刷 cgroup.freeze=0 保证，
        // 进程内线程被冻会停摆、无法自救，所以不放任何进程内保活逻辑。
        if (intent.getBooleanExtra("shouldStop", false)) {
            stopService(GattServerService.getIntent(this))
            Toast.makeText(this, R.string.receiver_stopped, Toast.LENGTH_SHORT).show()
        } else {
            startService(GattServerService.getIntent(this))
            Toast.makeText(this, R.string.receiver_started, Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    companion object {
        fun getIntent(context: Context, shouldStop: Boolean): Intent {
            return Intent(context, StartReceiverActivity::class.java).apply {
                putExtra("shouldStop", shouldStop)
            }
        }
    }
}
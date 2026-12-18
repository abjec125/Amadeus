package io.github.abjec125.amadeus.share

import dev.local.sunwindowdemo.R

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import io.github.abjec125.amadeus.share.services.GattServerService
import io.github.abjec125.amadeus.share.AppSettings
import io.github.abjec125.amadeus.share.ui.theme.AmadeusShareTheme
import io.github.abjec125.amadeus.share.utils.RootMacUtils
import io.github.abjec125.amadeus.share.utils.AntifreezeModule
import kotlinx.coroutines.launch
import io.github.abjec125.amadeus.share.utils.ServiceState
import io.github.abjec125.amadeus.share.utils.registerInternalBroadcastReceiver
import java.util.ArrayList

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        checkAndRequestPermissions()
        enableEdgeToEdge()
        setContent {
            AmadeusShareTheme {
                MainScreen()
            }
        }
    }

    private fun checkAndRequestPermissions() {
        val permissionsToRequest = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                this, Manifest.permission.NEARBY_WIFI_DEVICES
            ) != PackageManager.PERMISSION_GRANTED
        ) permissionsToRequest.add(Manifest.permission.NEARBY_WIFI_DEVICES)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) permissionsToRequest.add(Manifest.permission.POST_NOTIFICATIONS)
        if (Build.VERSION.SDK_INT <= 32 && ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) permissionsToRequest.add(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 31) {
            for (perm in listOf(
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )) {
                if (ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED) {
                    permissionsToRequest.add(perm)
                }
            }
        }
        if (permissionsToRequest.isNotEmpty()) requestPermissions(permissionsToRequest.toTypedArray(), 0)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray, deviceId: Int
    ) {
        for ((name, status) in permissions.zip(grantResults.toList())) {
            if (status == PackageManager.PERMISSION_GRANTED) continue
            Toast.makeText(this, "$name not granted", Toast.LENGTH_LONG).show()
            finish()
            return
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@androidx.compose.runtime.Composable
/**
 * 互传主页内容。
 * @param embedded true = 嵌入 Amadeus 的 Detail 页（由外层 SettingsPage 提供顶栏/返回/底栏/壁纸背景），
 *                 此时不再绘制自己的返回按钮与标题；false = 独立 Activity 里全屏显示。
 */
fun MainScreen(embedded: Boolean = false) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val settings = androidx.compose.runtime.remember { AppSettings(context) }

    var receiveOn by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var rootGranted by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    // 防冻模块引导：缺失时弹窗，用户同意后自动安装
    var showAntifreezeDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var antifreezeInstalling by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var deviceName by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(settings.deviceName) }
    var showNameEdit by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var nameDraft by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(settings.deviceName) }

    androidx.compose.runtime.DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == ServiceState.ACTION_UPDATE_RECEIVER_STATE) {
                    receiveOn = intent.getBooleanExtra("isRunning", false)
                }
            }
        }
        context.registerInternalBroadcastReceiver(receiver, IntentFilter(ServiceState.ACTION_UPDATE_RECEIVER_STATE))
        context.sendBroadcast(ServiceState.getQueryIntent())
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        rootGranted = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            RootMacUtils.hasRoot()
        }
        // 检测防冻模块：有 root 但模块缺失时弹窗引导（用户同意后才安装）
        if (rootGranted && !AntifreezeModule.isInstalled(context)) {
            showAntifreezeDialog = true
        }
    }

    val pickFilesLauncher = rememberLauncherForActivityResult(ChooseFilesContract()) { pickedUris ->
        if (pickedUris.isNotEmpty()) {
            context.startActivity(
                Intent(context, ShareActivity::class.java)
                    .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(pickedUris))
            )
        }
    }

    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (embedded) Modifier else Modifier.background(MaterialTheme.colorScheme.surfaceContainer))
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (embedded) 16.dp else 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 嵌入 Amadeus Detail 页时：顶栏/返回/壁纸/底栏由外层 SettingsPage 提供，此处省略
            if (!embedded) {
                Spacer(Modifier.height(24.dp))

                // 顶部圆形返回箭头
                Row(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceBright,
                        modifier = Modifier.size(44.dp).clickable { (context as? android.app.Activity)?.finish() },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "返回",
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(28.dp))

                // 标题
                Text(
                    text = "Amadeus share",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                )

                Spacer(Modifier.height(28.dp))
            }


            // 接收 / 发送 两个大圆形按钮（图2）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                BigCircleAction(
                    label = "接收",
                    iconRes = R.drawable.ic_download,
                    active = receiveOn,
                ) {
                    val next = !receiveOn
                    receiveOn = next
                    if (next) {
                        GattServerService.start(context)
                        Toast.makeText(context, "互传10分钟关闭", Toast.LENGTH_SHORT).show()
                    } else {
                        GattServerService.stop(context)
                    }
                }
                BigCircleAction(
                    label = "发送",
                    iconRes = R.drawable.ic_upload_file,
                ) {
                    pickFilesLauncher.launch(null)
                }
            }

            Spacer(Modifier.height(36.dp))

            // 设置卡片（图2）
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceBright,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    // 设备名称
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showNameEdit = true }
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("设备名称", style = MaterialTheme.typography.titleMedium)
                            Text(
                                deviceName.ifEmpty { Build.MODEL },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (showNameEdit) {
                        androidx.compose.material3.TextField(
                            value = nameDraft,
                            onValueChange = { nameDraft = it },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            singleLine = true,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            androidx.compose.material3.TextButton(onClick = {
                                settings.deviceName = nameDraft.trim()
                                deviceName = nameDraft.trim()
                                showNameEdit = false
                            }) { Text("保存") }
                        }
                    }
                    CardDivider()

                    // Root 状态
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Root 权限", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (rootGranted) "已授权 · 可自动获取本机 MAC" else "未授权 · 请在 KernelSU/Magisk 中授予",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            painterResource(if (rootGranted) R.drawable.ic_done else R.drawable.ic_close),
                            contentDescription = null,
                            tint = if (rootGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            // 底部说明（图2）
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painterResource(R.drawable.ic_bluetooth_searching),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "“Amadeus share”会通过蓝牙扫描来寻找附近的支持互传联盟的设备。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Start,
                )
            }
            Spacer(Modifier.height(40.dp))
        }

        // 防冻模块引导弹窗：检测缺失后提示，用户同意才安装
        if (showAntifreezeDialog) {
            AlertDialog(
                onDismissRequest = { if (!antifreezeInstalling) showAntifreezeDialog = false },
                title = { Text("启用后台接收保活") },
                text = {
                    Text(
                        "为保证磁贴从后台启动接收时，系统不冻结互传进程（否则蓝牙/P2P 回调收不到、发送失败），" +
                        "需要安装一个 KernelSU 防冻模块。\n\n点击“同意安装”后会请求 root 授权并自动完成安装，开机永久生效。" +
                        "你的设备已有 root/LSPosed，这是磁贴静默接收正常工作的必要条件。"
                    )
                },
                confirmButton = {
                    TextButton(enabled = !antifreezeInstalling, onClick = {
                        antifreezeInstalling = true
                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                            val granted = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                dev.local.sunwindowdemo.core.RootCommand.requestRoot(context)
                            }
                            val ok = if (granted) AntifreezeModule.install(context) else false
                            antifreezeInstalling = false
                            showAntifreezeDialog = false
                            val msg = if (ok) "防冻模块已安装并启动" else "安装失败：请确认已授予 root 且设备为 KernelSU/Magisk"
                            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
                        }
                    }) {
                        Text(if (antifreezeInstalling) "安装中…" else "同意安装")
                    }
                },
                dismissButton = {
                    TextButton(enabled = !antifreezeInstalling, onClick = { showAntifreezeDialog = false }) {
                        Text("暂不")
                    }
                }
            )
        }
    }
}

@androidx.compose.runtime.Composable
private fun BigCircleAction(label: String, iconRes: Int, active: Boolean = false, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = CircleShape,
            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .size(88.dp)
                .clickable(onClick = onClick),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Image(
                    painter = painterResource(iconRes),
                    contentDescription = label,
                    colorFilter = ColorFilter.tint(
                        if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.surface
                    ),
                    modifier = Modifier.size(36.dp),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
    }
}

@androidx.compose.runtime.Composable
private fun CardDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .padding(horizontal = 20.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    )
}

class ChooseFilesContract : ActivityResultContract<Void?, List<Uri>>() {
    override fun createIntent(context: Context, input: Void?): Intent {
        val cf = Intent(Intent.ACTION_GET_CONTENT)
            .setType("*/*")
            .addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        return Intent.createChooser(cf, context.getString(R.string.choose_files))
    }

    override fun getSynchronousResult(context: Context, input: Void?): SynchronousResult<List<Uri>>? = null

    override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        val ret = mutableListOf<Uri>()
        val clipData = intent.clipData
        if (clipData != null) {
            for (i in 0..<clipData.itemCount) clipData.getItemAt(i).uri?.let { ret.add(it) }
        } else {
            intent.data?.let { ret.add(it) }
        }
        return ret
    }
}

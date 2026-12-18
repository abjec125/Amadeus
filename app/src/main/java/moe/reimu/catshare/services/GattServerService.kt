package io.github.abjec125.amadeus.share.services

import moe.reimu.catshare.ShareProtocol


import android.annotation.SuppressLint
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertisingSet
import android.bluetooth.le.AdvertisingSetCallback
import android.bluetooth.le.AdvertisingSetParameters
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.ParcelUuid
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import io.github.abjec125.amadeus.share.AppSettings
import io.github.abjec125.amadeus.share.BleSecurity
import dev.local.sunwindowdemo.BuildConfig
import dev.local.sunwindowdemo.R
import io.github.abjec125.amadeus.share.models.DeviceInfo
import io.github.abjec125.amadeus.share.models.P2pInfo
import io.github.abjec125.amadeus.share.utils.BleUtils
import io.github.abjec125.amadeus.share.utils.JsonWithUnknownKeys
import io.github.abjec125.amadeus.share.utils.NotificationUtils
import io.github.abjec125.amadeus.share.utils.ServiceState
import io.github.abjec125.amadeus.share.utils.RootMacUtils
import io.github.abjec125.amadeus.share.utils.TAG
import io.github.abjec125.amadeus.share.utils.checkBluetoothPermissions
import io.github.abjec125.amadeus.share.utils.registerInternalBroadcastReceiver
import java.util.Arrays
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min

class GattServerService : Service() {
    // 接收模式常驻前台，直到用户从磁贴/通知手动关闭；不再 10 分钟自动停。
    private lateinit var btManager: BluetoothManager
    private var btAdvertiser: BluetoothLeAdvertiser? = null

    private var advertisingSet: AdvertisingSet? = null

    private val localDeviceInfoLock = Object()
    private var localDeviceInfo = DeviceInfo(
        0, BleSecurity.getEncodedPublicKey(), "02:00:00:00:00:00", ShareProtocol.VERSION_CODE
    )
    private var localDeviceStatusBytes = Json.encodeToString(localDeviceInfo).toByteArray()

    private val internalReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ServiceState.ACTION_QUERY_RECEIVER_STATE -> {
                    context.sendBroadcast(ServiceState.getUpdateIntent(true))
                }

                ServiceState.ACTION_STOP_SERVICE -> {
                    Log.i(GattServerService.TAG, "Received ACTION_STOP_SERVICE")
                    stopSelf()
                }
            }
        }
    }
    private var internalReceiverRegistered = false

    private val advSetCallback = object : AdvertisingSetCallback() {
        override fun onAdvertisingSetStarted(
            advertisingSet: AdvertisingSet?, txPower: Int, status: Int
        ) {
            if (status == ADVERTISE_SUCCESS) {
                this@GattServerService.advertisingSet = advertisingSet
            } else {
                Log.e(TAG, "Advertising failed: $status")
            }
        }
    }

    private var gattServer: BluetoothGattServer? = null

    @SuppressLint("MissingPermission")
    private val gattServerCallback = object : BluetoothGattServerCallback() {
        private val writeRequests =
            ConcurrentHashMap<Pair<BluetoothDevice, Int>, Pair<ByteArray, Int>>()

        override fun onCharacteristicReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (characteristic.uuid != BleUtils.CHAR_STATUS_UUID) {
                gattServer?.sendResponse(device, requestId, 257, 0, null)
                return
            }

            val data = synchronized(localDeviceInfoLock) {
                if (offset < localDeviceStatusBytes.size) {
                    localDeviceStatusBytes.copyOfRange(offset, localDeviceStatusBytes.size)
                } else {
                    null
                }
            }
            Log.i(TAG, "GATT read req offset=$offset respLen=${data?.size ?: -1} data=${data?.let { String(it, Charsets.UTF_8) }}")

            gattServer?.sendResponse(device, requestId, 0, 0, data)
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray
        ) {
            if (characteristic.uuid != BleUtils.CHAR_P2P_UUID) {
                if (responseNeeded) {
                    gattServer?.sendResponse(device, requestId, 257, 0, null)
                }
                return
            }

            val key = Pair(device, requestId)

            val writeReq = writeRequests.getOrPut(key) {
                Pair(ByteArray(1024), 0)
            }

            System.arraycopy(value, 0, writeReq.first, offset, value.size)
            val newLength = max(writeReq.second, offset + value.size)

            val data = if (preparedWrite) {
                writeRequests[key] = writeReq.copy(second = newLength)
                if (responseNeeded) {
                    gattServer?.sendResponse(device, requestId, 0, 0, null)
                }
                return
            } else {
                writeRequests.remove(key)
                writeReq.first.copyOfRange(0, newLength)
            }

            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, 0, 0, null)
            }

            var p2pInfo: P2pInfo = JsonWithUnknownKeys.decodeFromString(data.decodeToString())
            val ecKey = p2pInfo.key
            if (ecKey != null) {
                val cipher = BleSecurity.deriveSessionKey(ecKey)
                p2pInfo = P2pInfo(
                    id = BleUtils.getSenderId(),
                    ssid = cipher.decrypt(p2pInfo.ssid),
                    psk = cipher.decrypt(p2pInfo.psk),
                    mac = cipher.decrypt(p2pInfo.mac),
                    port = p2pInfo.port,
                    key = null,
                    catShare = ShareProtocol.VERSION_CODE,
                )
            }
            startService(P2pReceiverService.getIntent(this@GattServerService, p2pInfo))
        }
    }

    override fun onCreate() {
        super.onCreate()

        if (!checkBluetoothPermissions()) {
            stopSelf()
            return
        }

        try {
            btManager = getSystemService(BluetoothManager::class.java)
            val btAdapter = btManager.adapter
            if (btAdapter == null || !btAdapter.isEnabled) {
                throw IllegalStateException("Bluetooth not enabled")
            }
            btAdvertiser = btAdapter.bluetoothLeAdvertiser
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize BT", e)
            NotificationUtils.showBluetoothToast(this)
            stopSelf()
            return
        }

        try {
            startForeground(
                NotificationUtils.GATT_SERVER_FG_ID,
                createNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT >= 31 && e is ForegroundServiceStartNotAllowedException) {
                Log.e(TAG, "Service startup not allowed", e)
            } else {
                Log.e(TAG, "Service startup failed", e)
            }
            stopSelf()
            return
        }

        RootMacUtils.getMacAddress(this, "p2p0") {
            if (it != null) {
                updateMacAddress(it)
            }
        }

        startAdv()

        registerInternalBroadcastReceiver(internalReceiver, IntentFilter().apply {
            addAction(ServiceState.ACTION_QUERY_RECEIVER_STATE)
            addAction(ServiceState.ACTION_STOP_SERVICE)
        })
        internalReceiverRegistered = true
        ServiceState.setReceiverRunning(this, true)
        sendBroadcast(ServiceState.getUpdateIntent(true))
    }

    private fun createNotification(): Notification {
        val pi = PendingIntent.getBroadcast(
            this,
            0,
            ServiceState.getStopIntent(),
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, NotificationUtils.RECEIVER_FG_CHAN_ID)
            .setSmallIcon(R.drawable.ic_bluetooth_searching)
            .setContentTitle(getString(R.string.noti_receiver_title))
            .setContentText(getString(R.string.discoverable_desc))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(R.drawable.ic_close, getString(R.string.stop), pi)
            .build()
    }

    override fun onBind(intent: Intent): IBinder? {
        return null
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    fun startAdv() {
        val advertiser = btAdvertiser ?: return

        val advData = AdvertiseData.Builder().apply {
            addServiceUuid(ParcelUuid(BleUtils.ADV_SERVICE_UUID))
            addServiceData(
                ParcelUuid.fromString(
                    String.format(
                        "000001ff-0000-1000-8000-00805f9b34fb",
                        java.lang.Byte.valueOf(0),
                        java.lang.Byte.valueOf(0),
                    )
                ), Arrays.copyOfRange(BleUtils.RANDOM_DATA, 0, 6)
            )
        }.build()
        val scanRespData = AdvertiseData.Builder().apply {
            val data = ByteArray(27)
            System.arraycopy(ByteArray(8), 0, data, 0, 8)
            System.arraycopy(BleUtils.RANDOM_DATA, 0, data, 8, 2)

            val name = AppSettings(this@GattServerService).deviceName
            var nameBytes = name.toByteArray(Charsets.UTF_8)
            if (nameBytes.size > 15) {
                var str = String(nameBytes.copyOf(15), Charsets.UTF_8)
                var length = str.length - 1

                // Scan backwards for char boundary
                while (length >= 0 && !name.startsWith(str)) {
                    str = str.substring(0, length)
                    length -= 1
                }

                nameBytes = (str + "\t").toByteArray(Charsets.UTF_8)
            }
            System.arraycopy(nameBytes, 0, data, 10, min(nameBytes.size, 16))

            data[26] = 1

            addServiceData(ParcelUuid.fromString("0000ffff-0000-1000-8000-00805f9b34fb"), data)
        }.build()

        val params = AdvertisingSetParameters.Builder().apply {
            setLegacyMode(true)
            setConnectable(true)
            setScannable(true)
            setInterval(160)
            setTxPowerLevel(1)
        }.build()

        try {
            advertiser.startAdvertisingSet(
                params, advData, scanRespData, null, null, 0, 0, advSetCallback
            )

            gattServer = btManager.openGattServer(this, gattServerCallback).apply {
                addService(buildGattService())
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "Got SecurityException when trying to advertise", e)
            stopSelf()
        }
    }

    private fun buildGattService(): BluetoothGattService {
        val svc = BluetoothGattService(
            BleUtils.SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY
        )
        svc.addCharacteristic(
            BluetoothGattCharacteristic(BleUtils.CHAR_STATUS_UUID, 10, 17)
        )
        svc.addCharacteristic(
            BluetoothGattCharacteristic(BleUtils.CHAR_P2P_UUID, 10, 17)
        )
        return svc
    }

    @SuppressLint("MissingPermission")
    override fun onDestroy() {
        super.onDestroy()
        if (internalReceiverRegistered) {
            unregisterReceiver(internalReceiver)
        }
        ServiceState.setReceiverRunning(this, false)
        sendBroadcast(ServiceState.getUpdateIntent(false))

        try {
            advertisingSet?.run {
                btAdvertiser?.stopAdvertisingSet(advSetCallback)
            }

        } catch (e: Exception) {
            Log.e(TAG, "Failed to stop advertising", e)
        }
        advertisingSet = null


        try {
            gattServer?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to stop GATT server", e)
        }
        gattServer = null
    }

    private fun updateMacAddress(mac: String) {
        Log.i(TAG, "Updating local MAC address to $mac")
        synchronized(localDeviceInfoLock) {
            localDeviceInfo = DeviceInfo(
                state = localDeviceInfo.state,
                mac = mac,
                key = localDeviceInfo.key,
                catShare = ShareProtocol.VERSION_CODE,
            )
            localDeviceStatusBytes = Json.encodeToString(localDeviceInfo).toByteArray()
        }
    }

    companion object {
        fun getIntent(context: Context): Intent {
            return Intent(context, GattServerService::class.java)
        }

        fun start(context: Context) {
            context.startService(getIntent(context))
        }

        fun stop(context: Context) {
            context.stopService(getIntent(context))
        }
    }
}
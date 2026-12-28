package com.example.service

import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.example.VoltLinkApp
import com.example.bluetooth.BluetoothBatteryMonitor
import com.example.bluetooth.BluetoothBatteryReceiver
import com.example.bluetooth.BluetoothPermissionsHelper
import com.example.notifications.LowBatteryNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class BatteryMonitorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var receiverRegistered = false
    private var observeJob: Job? = null
    private val btReceiver = BluetoothBatteryReceiver()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (!BluetoothPermissionsHelper.hasBluetoothPermission(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        val initialNotification = LowBatteryNotifier.buildMonitorNotification(
            context = this,
            connectedCount = 0,
            lowestLevel = null,
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                LowBatteryNotifier.MONITOR_NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
        } else {
            startForeground(LowBatteryNotifier.MONITOR_NOTIFICATION_ID, initialNotification)
        }

        registerDynamicReceiver()
        observeDevices()
        (application as? VoltLinkApp)?.container?.bluetoothMonitor?.refreshConnectedDevices()

        return START_STICKY
    }

    private fun registerDynamicReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothBatteryMonitor.ACTION_BATTERY_LEVEL_CHANGED)
        }
        ContextCompat.registerReceiver(
            this,
            btReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED,
        )
        receiverRegistered = true
    }

    private fun observeDevices() {
        if (observeJob != null) return
        val app = application as? VoltLinkApp ?: return
        observeJob = serviceScope.launch {
            app.container.repository.devicesFlow.collectLatest { devices ->
                val connected = devices.filter { it.isConnected }
                val lowest = connected
                    .mapNotNull { it.batteryLevel.takeIf { lvl -> lvl in 0..100 } }
                    .minOrNull()
                val notification = LowBatteryNotifier.buildMonitorNotification(
                    context = this@BatteryMonitorService,
                    connectedCount = connected.size,
                    lowestLevel = lowest,
                )
                val manager = getSystemService(NotificationManager::class.java)
                manager?.notify(LowBatteryNotifier.MONITOR_NOTIFICATION_ID, notification)
            }
        }
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            try {
                unregisterReceiver(btReceiver)
            } catch (_: IllegalArgumentException) {
            }
            receiverRegistered = false
        }
        observeJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.example.action.STOP_BATTERY_MONITOR"

        fun start(context: Context): Boolean {
            if (!BluetoothPermissionsHelper.hasBluetoothPermission(context)) return false
            val intent = Intent(context, BatteryMonitorService::class.java)
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, BatteryMonitorService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }
    }
}

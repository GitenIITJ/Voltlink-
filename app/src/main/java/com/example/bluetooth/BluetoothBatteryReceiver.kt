package com.example.bluetooth

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.VoltLinkApp
import com.example.widget.BatteryWidgetProvider

class BluetoothBatteryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? VoltLinkApp ?: return
        val monitor = app.container.bluetoothMonitor

        when (intent.action) {
            BluetoothAdapter.ACTION_STATE_CHANGED -> {
                monitor.checkAdapterStatus()
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                if (state == BluetoothAdapter.STATE_ON) {
                    monitor.refreshConnectedDevices()
                }
                BatteryWidgetProvider.requestUpdateAll(context)
            }

            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                val device = intent.parcelableDevice() ?: return
                monitor.handleConnectionChange(device, connected = true)
            }

            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                val device = intent.parcelableDevice() ?: return
                monitor.handleConnectionChange(device, connected = false)
            }

            BluetoothBatteryMonitor.ACTION_BATTERY_LEVEL_CHANGED -> {
                val device = intent.parcelableDevice() ?: return
                val level = intent.getIntExtra(BluetoothBatteryMonitor.EXTRA_BATTERY_LEVEL, -1)
                if (level in 0..100) {
                    monitor.handleBatteryBroadcast(device, level)
                }
            }
        }
    }

    private fun Intent.parcelableDevice(): BluetoothDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
    }
}

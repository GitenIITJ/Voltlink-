package com.example.bluetooth

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import androidx.core.content.ContextCompat

enum class DeviceCategory(val label: String) {
    PHONE("Phone"),
    HEADPHONES("Headphones"),
    EARBUDS("Earbuds"),
    CHARGING_CASE("Charging Case"),
    WATCH("Watch"),
    SPEAKER("Speaker"),
    KEYBOARD("Keyboard"),
    MOUSE("Mouse"),
    CONTROLLER("Controller"),
    GENERIC("Accessory");

    companion object {
        fun fromKey(key: String): DeviceCategory =
            entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: GENERIC
    }
}

enum class AdapterStatus {
    UNSUPPORTED,
    PERMISSION_NEEDED,
    DISABLED,
    ENABLED,
}

object PhoneBatteryReader {
    fun readBatteryLevel(context: Context): Int {
        return try {
            val bm = context.getSystemService(BatteryManager::class.java)
            val fromProp = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            if (fromProp in 0..100) {
                fromProp
            } else {
                val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else -1
            }
        } catch (_: Exception) {
            -1
        }
    }
}

object BluetoothPermissionsHelper {
    fun requiredBluetoothPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
            )
        } else {
            arrayOf(Manifest.permission.BLUETOOTH)
        }
    }

    fun hasBluetoothPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun hasScanPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_SCAN,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun adapterStatus(context: Context, adapter: BluetoothAdapter?): AdapterStatus {
        if (adapter == null) return AdapterStatus.UNSUPPORTED
        if (!hasBluetoothPermission(context)) return AdapterStatus.PERMISSION_NEEDED
        return try {
            if (adapter.isEnabled) AdapterStatus.ENABLED else AdapterStatus.DISABLED
        } catch (_: SecurityException) {
            AdapterStatus.PERMISSION_NEEDED
        }
    }
}

object WatchAppLauncher {
    private val CANDIDATE_PACKAGES = listOf(
        "com.titan.smartworld",
        "com.titancompany.smartworld",
        "com.titan.smart",
        "com.titan.reflex",
        "com.fastrack.smartworld",
        "com.fastrack.reflex",
    )

    fun findWatchAppIntent(context: Context): Intent? {
        val pm = context.packageManager
        for (pkg in CANDIDATE_PACKAGES) {
            val launch = pm.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return launch
            }
        }
        return null
    }
}

object DeviceClassifier {
    fun classify(device: BluetoothDevice?, name: String): DeviceCategory {
        val lower = name.lowercase()
        when {
            lower.contains("case") || lower.contains("cradle") || lower.contains("charging box") ||
                lower.contains("dock") ->
                return DeviceCategory.CHARGING_CASE
            lower.contains("buds") || lower.contains("airpod") || lower.contains("earbud") ||
                lower.contains("pods") || lower.contains("freebuds") || lower.contains("wf-") ->
                return DeviceCategory.EARBUDS
            lower.contains("watch") || lower.contains("band") || lower.contains("fit") ||
                lower.contains("garmin") || lower.contains("whoop") || lower.contains("titan") ||
                lower.contains("fastrack") || lower.contains("reflex") || lower.contains("noise") ||
                lower.contains("amazfit") || lower.contains("fire-boltt") || lower.contains("fireboltt") ||
                lower.contains("crest") || lower.contains("smart talk") || lower.contains("evoke") ||
                lower.contains("celestor") || lower.contains("miracle") || lower.contains("crown") ->
                return DeviceCategory.WATCH
            lower.contains("speaker") || lower.contains("soundlink") || lower.contains("jbl") ||
                lower.contains("boom") || lower.contains("flip") || (lower.contains("bose") && lower.contains("mini")) ->
                return DeviceCategory.SPEAKER
            lower.contains("headphone") || lower.contains("wh-") || lower.contains("studio") ||
                lower.contains("quietcomfort") || lower.contains("momentum") || lower.contains("hd ") ->
                return DeviceCategory.HEADPHONES
            lower.contains("keyboard") || lower.contains("mx keys") ->
                return DeviceCategory.KEYBOARD
            lower.contains("mouse") || lower.contains("mx master") || lower.contains("trackpad") ->
                return DeviceCategory.MOUSE
            lower.contains("controller") || lower.contains("xbox") || lower.contains("dualsense") ||
                lower.contains("gamepad") ->
                return DeviceCategory.CONTROLLER
        }

        return try {
            val btClass = device?.bluetoothClass
            when (btClass?.deviceClass) {
                BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
                BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
                BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE -> DeviceCategory.HEADPHONES
                BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
                BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO -> DeviceCategory.SPEAKER
                BluetoothClass.Device.WEARABLE_WRIST_WATCH -> DeviceCategory.WATCH
                else -> when (btClass?.majorDeviceClass) {
                    BluetoothClass.Device.Major.AUDIO_VIDEO -> DeviceCategory.HEADPHONES
                    BluetoothClass.Device.Major.WEARABLE -> DeviceCategory.WATCH
                    BluetoothClass.Device.Major.PERIPHERAL -> DeviceCategory.KEYBOARD
                    else -> DeviceCategory.GENERIC
                }
            }
        } catch (_: SecurityException) {
            DeviceCategory.GENERIC
        }
    }
}

package com.example.bluetooth

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import com.example.data.VoltLinkRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class DiscoveredServiceInfo(
    val serviceUuid: String,
    val label: String,
    val characteristics: List<String>,
)

class BluetoothBatteryMonitor(
    private val context: Context,
    private val repository: VoltLinkRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(BluetoothManager::class.java)
    private val adapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private val _adapterStatus = MutableStateFlow(AdapterStatus.PERMISSION_NEEDED)
    val adapterStatus: StateFlow<AdapterStatus> = _adapterStatus.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _lastProbeMessage = MutableStateFlow<String?>(null)
    val lastProbeMessage: StateFlow<String?> = _lastProbeMessage.asStateFlow()

    private val _discoveredServices = MutableStateFlow<List<DiscoveredServiceInfo>>(emptyList())
    val discoveredServices: StateFlow<List<DiscoveredServiceInfo>> = _discoveredServices.asStateFlow()

    private val activeGattClients = ConcurrentHashMap<String, BluetoothGatt>()
    private var activeAdScanJob: Job? = null

    fun checkAdapterStatus(): AdapterStatus {
        val status = BluetoothPermissionsHelper.adapterStatus(context, adapter)
        _adapterStatus.value = status
        return status
    }

    fun clearProbeMessage() {
        _lastProbeMessage.value = null
        _discoveredServices.value = emptyList()
    }

    fun refreshConnectedDevices() {
        val status = checkAdapterStatus()
        if (status != AdapterStatus.ENABLED) return
        val btAdapter = adapter ?: return

        scope.launch {
            _isRefreshing.value = true
            try {
                val connectedAddresses = mutableSetOf<String>()
                val bondedDevices = try {
                    btAdapter.bondedDevices.orEmpty()
                } catch (_: SecurityException) {
                    emptySet()
                }

                val gattConnected = try {
                    bluetoothManager?.getConnectedDevices(BluetoothProfile.GATT).orEmpty()
                } catch (_: SecurityException) {
                    emptyList()
                }
                val gattServerConnected = try {
                    bluetoothManager?.getConnectedDevices(BluetoothProfile.GATT_SERVER).orEmpty()
                } catch (_: SecurityException) {
                    emptyList()
                }
                val allLeConnectedMap = (gattConnected + gattServerConnected)
                    .mapNotNull { dev -> dev.address?.let { it to dev } }
                    .toMap()

                for (device in bondedDevices) {
                    val address = device.address ?: continue
                    val isConnected = isDeviceConnectedSafely(device) || allLeConnectedMap.containsKey(address)
                    val name = getSafeName(device)
                    val category = DeviceClassifier.classify(device, name).name
                    val level = readHiddenBatteryLevel(device)

                    if (isConnected) {
                        connectedAddresses.add(address)
                    }

                    repository.recordDeviceReading(
                        address = address,
                        name = name,
                        category = category,
                        batteryLevel = level,
                        isConnected = isConnected,
                        isBonded = true,
                        readingSource = if (level in 0..100) "System Bluetooth" else "Paired Device",
                    )

                    if (isConnected && level < 0) {
                        probeBleBatteryService(device, forceVerbose = false, useAutoFallback = false)
                    }
                }

                for ((address, device) in allLeConnectedMap) {
                    if (connectedAddresses.contains(address)) continue
                    connectedAddresses.add(address)
                    val name = getSafeName(device)
                    val category = DeviceClassifier.classify(device, name).name
                    val level = readHiddenBatteryLevel(device)
                    repository.recordDeviceReading(
                        address = address,
                        name = name,
                        category = category,
                        batteryLevel = level,
                        isConnected = true,
                        isBonded = bondedDevices.any { it.address == address },
                        readingSource = if (level in 0..100) "System Bluetooth" else "BLE GATT",
                    )
                    probeBleBatteryService(device, forceVerbose = false, useAutoFallback = false)
                }

                repository.syncConnectedSet(connectedAddresses)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    /**
     * Full direct BLE battery probe for smartwatches (like Titan) that don't post notifications
     * and don't report Classic HFP battery levels:
     * 1. Passive BLE advertisement scan checking 0x180F Service Data (works even while Titan app is connected!)
     * 2. Active GATT connection with TRANSPORT_LE (fallback TRANSPORT_AUTO) + cache refresh()
     * 3. Reads 0x2A19 (Battery Level) / 0x2A1A / 0x2A1B + subscribes to CCCD 0x2902 notifications
     * 4. Builds a complete GATT Service/Characteristic diagnostic report
     */
    fun forceDeepBleProbe(address: String) {
        if (!BluetoothPermissionsHelper.hasBluetoothPermission(context)) {
            _lastProbeMessage.value = "Grant Bluetooth permission first."
            return
        }
        val btAdapter = adapter ?: run {
            _lastProbeMessage.value = "Bluetooth adapter unavailable."
            return
        }
        if (address.startsWith("companion:")) {
            _lastProbeMessage.value = "Virtual companion-app entry."
            return
        }
        val device = try {
            btAdapter.getRemoteDevice(address)
        } catch (_: Exception) {
            null
        } ?: run {
            _lastProbeMessage.value = "Could not locate Bluetooth device."
            return
        }

        _discoveredServices.value = emptyList()
        _lastProbeMessage.value = "Scanning BLE advertisements & probing GATT services…"
        startPassiveAdBatteryScan(device)
        activeGattClients.remove(address)?.closeSafely()
        probeBleBatteryService(device, forceVerbose = true, useAutoFallback = false)
    }

    private fun startPassiveAdBatteryScan(targetDevice: BluetoothDevice) {
        if (!BluetoothPermissionsHelper.hasScanPermission(context)) return
        val scanner = try {
            adapter?.bluetoothLeScanner
        } catch (_: SecurityException) {
            null
        } ?: return

        activeAdScanJob?.cancel()
        val targetAddress = targetDevice.address

        val scanCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                val r = result ?: return
                val dev = r.device ?: return
                if (!dev.address.equals(targetAddress, ignoreCase = true)) return

                val serviceData = r.scanRecord?.getServiceData(BATTERY_SERVICE_PARCEL_UUID)
                if (serviceData != null && serviceData.isNotEmpty()) {
                    val level = serviceData[0].toInt() and 0xFF
                    if (level in 0..100) {
                        val name = getSafeName(dev)
                        val category = DeviceClassifier.classify(dev, name).name
                        _lastProbeMessage.value = "Found $level% directly in BLE advertisement (0x180F)!"
                        scope.launch {
                            repository.recordDeviceReading(
                                address = dev.address,
                                name = name,
                                category = category,
                                batteryLevel = level,
                                isConnected = true,
                                isBonded = true,
                                readingSource = "BLE Advertisement",
                            )
                        }
                        try {
                            scanner.stopScan(this)
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        }

        activeAdScanJob = scope.launch {
            try {
                val settings = ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .build()
                scanner.startScan(null, settings, scanCallback)
                delay(6000L)
            } catch (_: Exception) {
            } finally {
                try {
                    scanner.stopScan(scanCallback)
                } catch (_: Exception) {
                }
            }
        }
    }

    fun handleBatteryBroadcast(device: BluetoothDevice, level: Int) {
        if (!BluetoothPermissionsHelper.hasBluetoothPermission(context)) return
        val address = device.address ?: return
        val name = getSafeName(device)
        val category = DeviceClassifier.classify(device, name).name
        scope.launch {
            repository.recordDeviceReading(
                address = address,
                name = name,
                category = category,
                batteryLevel = level,
                isConnected = true,
                isBonded = true,
                readingSource = "Live Broadcast",
            )
        }
    }

    fun handleConnectionChange(device: BluetoothDevice, connected: Boolean) {
        if (!BluetoothPermissionsHelper.hasBluetoothPermission(context)) return
        val address = device.address ?: return
        val name = getSafeName(device)
        val category = DeviceClassifier.classify(device, name).name
        scope.launch {
            if (connected) {
                val level = readHiddenBatteryLevel(device)
                repository.recordDeviceReading(
                    address = address,
                    name = name,
                    category = category,
                    batteryLevel = level,
                    isConnected = true,
                    isBonded = true,
                    readingSource = if (level in 0..100) "System Bluetooth" else "Connected",
                )
                probeBleBatteryService(device, forceVerbose = false, useAutoFallback = false)
            } else {
                activeGattClients.remove(address)?.closeSafely()
                repository.setDeviceConnected(address, false)
            }
        }
    }

    fun release() {
        activeAdScanJob?.cancel()
        activeGattClients.values.forEach { it.closeSafely() }
        activeGattClients.clear()
    }

    private fun probeBleBatteryService(
        device: BluetoothDevice,
        forceVerbose: Boolean,
        useAutoFallback: Boolean,
    ) {
        val address = device.address ?: return
        if (activeGattClients.containsKey(address)) return
        if (!BluetoothPermissionsHelper.hasBluetoothPermission(context)) return

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(
                gatt: BluetoothGatt,
                status: Int,
                newState: Int,
            ) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    if (forceVerbose) {
                        // Clear stale cached GATT table (common on Titan/Realtek watches after updates/pairing)
                        refreshGattCache(gatt)
                        _lastProbeMessage.value = "Connected — discovering GATT services…"
                    }
                    try {
                        gatt.discoverServices()
                    } catch (_: SecurityException) {
                        if (forceVerbose) _lastProbeMessage.value = "Permission denied during service discovery."
                        cleanupGatt(address, gatt)
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    cleanupGatt(address, gatt)
                    if (forceVerbose && status != BluetoothGatt.GATT_SUCCESS && !useAutoFallback) {
                        _lastProbeMessage.value = "TRANSPORT_LE busy (status $status). Retrying via TRANSPORT_AUTO…"
                        probeBleBatteryService(device, forceVerbose = true, useAutoFallback = true)
                    } else if (forceVerbose && status != BluetoothGatt.GATT_SUCCESS) {
                        _lastProbeMessage.value =
                            "Watch rejected direct GATT connection (status $status). Note: some Titan watches allow only one GATT client (the Titan app) at a time."
                    }
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    if (forceVerbose) _lastProbeMessage.value = "Service discovery failed (status $status)."
                    cleanupGatt(address, gatt)
                    return
                }

                val services = gatt.services.orEmpty()
                if (forceVerbose) {
                    _discoveredServices.value = services.map { service ->
                        val chars = service.characteristics.orEmpty().map { ch ->
                            val shortChar = shortUuid(ch.uuid)
                            val props = describeProps(ch.properties)
                            "$shortChar ($props)"
                        }
                        DiscoveredServiceInfo(
                            serviceUuid = shortUuid(service.uuid),
                            label = labelForService(service.uuid),
                            characteristics = chars,
                        )
                    }
                }

                // 1. Standard Battery Service (0x180F) -> 0x2A19 / 0x2A1A / 0x2A1B
                var targetChar: BluetoothGattCharacteristic? = null
                val standardService = gatt.getService(BATTERY_SERVICE_UUID)
                if (standardService != null) {
                    targetChar = standardService.getCharacteristic(BATTERY_LEVEL_CHAR_UUID)
                        ?: standardService.getCharacteristic(BATTERY_LEVEL_STATE_CHAR_UUID)
                        ?: standardService.getCharacteristic(BATTERY_POWER_STATE_CHAR_UUID)
                }

                // 2. Fallback: scan EVERY vendor service for 0x2A19
                if (targetChar == null) {
                    for (service in services) {
                        val candidate = service.getCharacteristic(BATTERY_LEVEL_CHAR_UUID)
                        if (candidate != null) {
                            targetChar = candidate
                            break
                        }
                    }
                }

                if (targetChar == null) {
                    if (forceVerbose) {
                        _lastProbeMessage.value =
                            "Scanned ${services.size} GATT services — no standard Battery Service (0x180F/0x2A19) is exposed publicly. Review the GATT report below to inspect vendor UUIDs."
                    }
                    cleanupGatt(address, gatt)
                    return
                }

                try {
                    val canRead = (targetChar.properties and BluetoothGattCharacteristic.PROPERTY_READ) != 0
                    val canNotify = (targetChar.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0

                    if (canRead) {
                        val started = gatt.readCharacteristic(targetChar)
                        if (!started && canNotify) {
                            subscribeToBatteryNotifications(gatt, targetChar, address, forceVerbose)
                        } else if (!started && forceVerbose) {
                            _lastProbeMessage.value = "Watch refused 0x2A19 battery read."
                            cleanupGatt(address, gatt)
                        }
                    } else if (canNotify) {
                        subscribeToBatteryNotifications(gatt, targetChar, address, forceVerbose)
                    } else {
                        if (forceVerbose) _lastProbeMessage.value = "Battery characteristic found, but not readable or notifiable."
                        cleanupGatt(address, gatt)
                    }
                } catch (_: SecurityException) {
                    cleanupGatt(address, gatt)
                }
            }

            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
                status: Int,
            ) {
                handleBatteryBytes(gatt, characteristic, value, status, forceVerbose, address, device, isNotify = false)
            }

            @Deprecated("Deprecated in API 33")
            @Suppress("DEPRECATION")
            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int,
            ) {
                val bytes = characteristic.value ?: ByteArray(0)
                handleBatteryBytes(gatt, characteristic, bytes, status, forceVerbose, address, device, isNotify = false)
            }

            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
            ) {
                handleBatteryBytes(gatt, characteristic, value, BluetoothGatt.GATT_SUCCESS, forceVerbose, address, device, isNotify = true)
            }

            @Deprecated("Deprecated in API 33")
            @Suppress("DEPRECATION")
            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
            ) {
                val bytes = characteristic.value ?: ByteArray(0)
                handleBatteryBytes(gatt, characteristic, bytes, BluetoothGatt.GATT_SUCCESS, forceVerbose, address, device, isNotify = true)
            }
        }

        try {
            val gatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val transport = when {
                    useAutoFallback -> BluetoothDevice.TRANSPORT_AUTO
                    device.type == BluetoothDevice.DEVICE_TYPE_LE ||
                        device.type == BluetoothDevice.DEVICE_TYPE_DUAL -> BluetoothDevice.TRANSPORT_LE
                    else -> BluetoothDevice.TRANSPORT_AUTO
                }
                device.connectGatt(context, false, callback, transport)
            } else {
                device.connectGatt(context, false, callback)
            }
            if (gatt != null) {
                activeGattClients[address] = gatt
            }
        } catch (_: SecurityException) {
            if (forceVerbose) _lastProbeMessage.value = "Bluetooth permission missing."
        } catch (_: Exception) {
            if (forceVerbose) _lastProbeMessage.value = "Device refused BLE GATT query."
        }
    }

    private fun subscribeToBatteryNotifications(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        address: String,
        forceVerbose: Boolean,
    ) {
        try {
            gatt.setCharacteristicNotification(characteristic, true)
            val cccd = characteristic.getDescriptor(CCCD_UUID)
            if (cccd != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    gatt.writeDescriptor(cccd)
                }
            }
            if (forceVerbose) {
                _lastProbeMessage.value = "Subscribed to 0x2A19 notifications — waiting 4s for watch battery push…"
            }
            scope.launch {
                delay(4000L)
                if (activeGattClients[address] === gatt) {
                    cleanupGatt(address, gatt)
                }
            }
        } catch (_: Exception) {
            cleanupGatt(address, gatt)
        }
    }

    private fun handleBatteryBytes(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        bytes: ByteArray,
        status: Int,
        forceVerbose: Boolean,
        address: String,
        device: BluetoothDevice,
        isNotify: Boolean,
    ) {
        val isBatteryChar = characteristic.uuid == BATTERY_LEVEL_CHAR_UUID ||
            characteristic.uuid == BATTERY_LEVEL_STATE_CHAR_UUID ||
            characteristic.uuid == BATTERY_POWER_STATE_CHAR_UUID

        if (status == BluetoothGatt.GATT_SUCCESS && isBatteryChar) {
            val level = bytes.firstOrNull()?.toInt()?.and(0xFF) ?: -1
            if (level in 0..100) {
                val name = getSafeName(device)
                val category = DeviceClassifier.classify(device, name).name
                val source = if (isNotify) "BLE GATT Notify" else "BLE Battery Service"
                if (forceVerbose) {
                    _lastProbeMessage.value = "Success! Read $level% via $source."
                }
                scope.launch {
                    repository.recordDeviceReading(
                        address = address,
                        name = name,
                        category = category,
                        batteryLevel = level,
                        isConnected = true,
                        isBonded = true,
                        readingSource = source,
                    )
                }
            } else if (forceVerbose) {
                val hex = bytes.joinToString(" ") { "%02X".format(it) }
                _lastProbeMessage.value = "Received unexpected battery bytes: [$hex]"
            }
        } else if (forceVerbose) {
            _lastProbeMessage.value = "BLE battery read rejected (GATT status $status)."
        }
        cleanupGatt(address, gatt)
    }

    private fun refreshGattCache(gatt: BluetoothGatt) {
        try {
            val method = gatt.javaClass.getMethod("refresh")
            method.invoke(gatt)
        } catch (_: Exception) {
        }
    }

    private fun shortUuid(uuid: UUID): String {
        val full = uuid.toString().uppercase()
        return if (full.endsWith("-0000-1000-8000-00805F9B34FB")) {
            "0x" + full.substring(4, 8)
        } else {
            full.take(8) + "…"
        }
    }

    private fun labelForService(uuid: UUID): String {
        return when (shortUuid(uuid)) {
            "0x1800" -> "Generic Access"
            "0x1801" -> "Generic Attribute"
            "0x180A" -> "Device Info"
            "0x180D" -> "Heart Rate"
            "0x180F" -> "Battery Service"
            "0x1812" -> "HID"
            "0xFEE7", "0xFEEA", "0xFFE0", "0xFFF0", "0xFD00" -> "Vendor Smartwatch"
            else -> if (uuid.toString().startsWith("6e400001", ignoreCase = true)) {
                "Nordic UART (Vendor)"
            } else {
                "Custom Service"
            }
        }
    }

    private fun describeProps(props: Int): String {
        val list = mutableListOf<String>()
        if ((props and BluetoothGattCharacteristic.PROPERTY_READ) != 0) list.add("R")
        if ((props and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
            (props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
        ) list.add("W")
        if ((props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) list.add("N")
        if ((props and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) list.add("I")
        return list.joinToString("/").ifEmpty { "?" }
    }

    private fun cleanupGatt(address: String, gatt: BluetoothGatt) {
        activeGattClients.remove(address)
        gatt.closeSafely()
    }

    private fun BluetoothGatt.closeSafely() {
        try {
            disconnect()
        } catch (_: Exception) {
        }
        try {
            close()
        } catch (_: Exception) {
        }
    }

    private fun getSafeName(device: BluetoothDevice): String {
        return try {
            device.name?.takeIf { it.isNotBlank() } ?: device.address ?: "Bluetooth Device"
        } catch (_: SecurityException) {
            "Bluetooth Device"
        }
    }

    private fun isDeviceConnectedSafely(device: BluetoothDevice): Boolean {
        return try {
            val method = device.javaClass.getMethod("isConnected")
            (method.invoke(device) as? Boolean) ?: false
        } catch (_: Exception) {
            false
        }
    }

    private fun readHiddenBatteryLevel(device: BluetoothDevice): Int {
        return try {
            val method = device.javaClass.getMethod("getBatteryLevel")
            val result = (method.invoke(device) as? Int) ?: -1
            if (result in 0..100) result else -1
        } catch (_: Exception) {
            -1
        }
    }

    companion object {
        const val ACTION_BATTERY_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        const val EXTRA_BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"

        val BATTERY_SERVICE_UUID: UUID = UUID.fromString("0000180F-0000-1000-8000-00805f9b34fb")
        val BATTERY_SERVICE_PARCEL_UUID = ParcelUuid(BATTERY_SERVICE_UUID)
        val BATTERY_LEVEL_CHAR_UUID: UUID = UUID.fromString("00002A19-0000-1000-8000-00805f9b34fb")
        val BATTERY_POWER_STATE_CHAR_UUID: UUID = UUID.fromString("00002A1A-0000-1000-8000-00805f9b34fb")
        val BATTERY_LEVEL_STATE_CHAR_UUID: UUID = UUID.fromString("00002A1B-0000-1000-8000-00805f9b34fb")
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}

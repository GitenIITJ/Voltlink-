package com.example.data

import android.content.Context
import com.example.notifications.LowBatteryNotifier
import com.example.widget.BatteryWidgetProvider
import kotlinx.coroutines.flow.Flow

class VoltLinkRepository(
    private val context: Context,
    private val dao: VoltLinkDao,
    private val preferences: VoltLinkPreferences,
) {
    val devicesFlow: Flow<List<BluetoothDeviceEntity>> = dao.observeAllDevices()
    val recentReadingsFlow: Flow<List<BatteryReadingEntity>> = dao.observeRecentReadings()
    val activeAlertsFlow: Flow<List<AlertEventEntity>> = dao.observeActiveAlerts()
    val settingsFlow: Flow<VoltLinkSettings> = preferences.settingsFlow

    fun observeDevice(address: String): Flow<BluetoothDeviceEntity?> = dao.observeDevice(address)

    fun observeReadingsForDevice(address: String): Flow<List<BatteryReadingEntity>> =
        dao.observeReadingsForDevice(address)

    suspend fun getAllDevicesOnce(): List<BluetoothDeviceEntity> = dao.getAllDevicesOnce()

    suspend fun recordDeviceReading(
        address: String,
        name: String,
        category: String,
        batteryLevel: Int,
        isConnected: Boolean,
        isBonded: Boolean,
        readingSource: String,
    ) {
        val now = System.currentTimeMillis()
        val existing = dao.getDeviceOnce(address)
        val hasFreshLevel = batteryLevel in 0..100
        // CRITICAL: Always retain last-known battery level (e.g., for charging case/earbuds after disconnect!)
        val mergedLevel = if (hasFreshLevel) batteryLevel else (existing?.batteryLevel ?: -1)
        val mergedLastBatteryAt = if (hasFreshLevel) now else (existing?.lastBatteryAt ?: 0L)
        val mergedSource = if (hasFreshLevel) readingSource else (existing?.readingSource ?: readingSource)
        val reconnected = existing != null && !existing.isConnected && isConnected
        val disconnectedAt = if (!isConnected && (existing?.isConnected == true)) {
            now
        } else {
            existing?.lastDisconnectedAt ?: 0L
        }

        val entity = BluetoothDeviceEntity(
            address = address,
            name = name.ifBlank { existing?.name ?: "Bluetooth Device" },
            category = category,
            batteryLevel = mergedLevel,
            isConnected = isConnected,
            isBonded = isBonded,
            readingSource = mergedSource,
            alertsEnabled = existing?.alertsEnabled ?: true,
            customThreshold = existing?.customThreshold,
            lastAlertedAt = existing?.lastAlertedAt ?: 0L,
            lastBatteryAt = mergedLastBatteryAt,
            lastDisconnectedAt = disconnectedAt,
            lastUpdated = now,
        )
        dao.upsertDevice(entity)

        if (hasFreshLevel) {
            val latest = dao.getLatestReading(address)
            val tenMinutesMs = 10L * 60L * 1000L
            val eventType = if (reconnected) {
                BatteryReadingEntity.EVENT_RECONNECTED
            } else {
                BatteryReadingEntity.EVENT_LIVE
            }
            if (reconnected || latest == null || latest.level != batteryLevel || (now - latest.timestamp) > tenMinutesMs) {
                dao.insertReading(
                    BatteryReadingEntity(
                        deviceAddress = address,
                        level = batteryLevel,
                        timestamp = now,
                        eventType = eventType,
                    ),
                )
            }
            // Retain 30 days of battery history!
            val thirtyDaysAgo = now - 30L * 24L * 60L * 60L * 1000L
            dao.pruneOldReadings(thirtyDaysAgo)

            evaluateLowBatteryAlert(entity, now)
        } else if (reconnected && mergedLevel in 0..100) {
            dao.insertReading(
                BatteryReadingEntity(
                    deviceAddress = address,
                    level = mergedLevel,
                    timestamp = now,
                    eventType = BatteryReadingEntity.EVENT_RECONNECTED,
                ),
            )
        }

        BatteryWidgetProvider.requestUpdateAll(context)
    }

    private suspend fun evaluateLowBatteryAlert(device: BluetoothDeviceEntity, now: Long) {
        if (!device.isConnected || !device.alertsEnabled) return
        val settings = preferences.getSettingsOnce()
        if (!settings.alertsEnabled) return

        val threshold = device.customThreshold ?: settings.lowBatteryThreshold
        if (device.batteryLevel !in 0 until threshold) return

        val cooldownMs = settings.alertCooldownMinutes.toLong() * 60L * 1000L
        if (now - device.lastAlertedAt < cooldownMs) return

        val notified = LowBatteryNotifier.sendLowBatteryNotification(
            context = context,
            deviceAddress = device.address,
            deviceName = device.name,
            batteryLevel = device.batteryLevel,
            threshold = threshold,
            settings = settings,
        )

        dao.insertAlert(
            AlertEventEntity(
                deviceAddress = device.address,
                deviceName = device.name,
                batteryLevel = device.batteryLevel,
                threshold = threshold,
                timestamp = now,
            ),
        )
        if (notified || device.lastAlertedAt == 0L) {
            dao.updateDevice(device.copy(lastAlertedAt = now))
        }
    }

    suspend fun setDeviceConnected(address: String, connected: Boolean) {
        val now = System.currentTimeMillis()
        val existing = dao.getDeviceOnce(address)
        if (existing != null && existing.isConnected && !connected) {
            // Retain the exact battery level by recording a DISCONNECTED snapshot in history!
            if (existing.batteryLevel in 0..100) {
                dao.insertReading(
                    BatteryReadingEntity(
                        deviceAddress = address,
                        level = existing.batteryLevel,
                        timestamp = now,
                        eventType = BatteryReadingEntity.EVENT_DISCONNECTED,
                    ),
                )
            }
            dao.setDeviceConnectionState(
                address = address,
                connected = false,
                disconnectedAt = now,
                timestamp = now,
            )
        } else {
            dao.setDeviceConnectionState(
                address = address,
                connected = connected,
                disconnectedAt = existing?.lastDisconnectedAt ?: 0L,
                timestamp = now,
            )
        }
        BatteryWidgetProvider.requestUpdateAll(context)
    }

    suspend fun syncConnectedSet(connectedAddresses: Set<String>) {
        val now = System.currentTimeMillis()
        val all = dao.getAllDevicesOnce()
        for (device in all) {
            if (device.isConnected && device.address !in connectedAddresses) {
                if (device.batteryLevel in 0..100) {
                    dao.insertReading(
                        BatteryReadingEntity(
                            deviceAddress = device.address,
                            level = device.batteryLevel,
                            timestamp = now,
                            eventType = BatteryReadingEntity.EVENT_DISCONNECTED,
                        ),
                    )
                }
                dao.setDeviceConnectionState(
                    address = device.address,
                    connected = false,
                    disconnectedAt = now,
                    timestamp = now,
                )
            }
        }
        BatteryWidgetProvider.requestUpdateAll(context)
    }

    suspend fun updateDeviceAlertSettings(
        address: String,
        alertsEnabled: Boolean,
        customThreshold: Int?,
    ) {
        val existing = dao.getDeviceOnce(address) ?: return
        dao.updateDevice(
            existing.copy(
                alertsEnabled = alertsEnabled,
                customThreshold = customThreshold?.coerceIn(5, 50),
            ),
        )
        BatteryWidgetProvider.requestUpdateAll(context)
    }

    suspend fun removeDevice(address: String) {
        dao.deleteReadingsForDevice(address)
        dao.deleteDevice(address)
        BatteryWidgetProvider.requestUpdateAll(context)
    }

    /**
     * Stores a real battery percentage extracted from a companion app's notification
     * (e.g., Titan Smart World). Matches an existing watch device by name keyword when
     * possible so the user never sees duplicate rows.
     */
    suspend fun recordCompanionBatteryReading(
        companionPackage: String,
        watchName: String,
        batteryLevel: Int,
        sourceLabel: String,
    ) {
        if (batteryLevel !in 0..100) return
        val existingDevices = dao.getAllDevicesOnce()
        val pkgLower = companionPackage.lowercase()
        val matched = existingDevices.firstOrNull { dev ->
            val nameLower = dev.name.lowercase()
            dev.address == "companion:$pkgLower" ||
                (pkgLower.contains("titan") && nameLower.contains("titan")) ||
                (pkgLower.contains("fastrack") && nameLower.contains("fastrack")) ||
                (pkgLower.contains("noise") && nameLower.contains("noise")) ||
                (pkgLower.contains("boat") && nameLower.contains("boat")) ||
                ((pkgLower.contains("zepp") || pkgLower.contains("amazfit")) && nameLower.contains("amazfit")) ||
                (pkgLower.contains("garmin") && nameLower.contains("garmin")) ||
                (pkgLower.contains("fitbit") && nameLower.contains("fitbit")) ||
                (dev.category == "WATCH" && existingDevices.count { it.category == "WATCH" } == 1)
        }

        val targetAddress = matched?.address ?: "companion:$pkgLower"
        val targetName = matched?.name ?: watchName

        recordDeviceReading(
            address = targetAddress,
            name = targetName,
            category = "WATCH",
            batteryLevel = batteryLevel,
            isConnected = true,
            isBonded = matched?.isBonded ?: true,
            readingSource = sourceLabel,
        )
    }

    /**
     * Logs a user-provided real battery reading (for watches whose companion app
     * hides battery even from Android notifications).
     */
    suspend fun recordManualBatteryReading(address: String, batteryLevel: Int) {
        val existing = dao.getDeviceOnce(address) ?: return
        recordDeviceReading(
            address = existing.address,
            name = existing.name,
            category = existing.category,
            batteryLevel = batteryLevel.coerceIn(0, 100),
            isConnected = existing.isConnected,
            isBonded = existing.isBonded,
            readingSource = "Manual Entry",
        )
    }

    suspend fun dismissAlert(id: Long) = dao.dismissAlert(id)

    suspend fun dismissAllAlerts() = dao.dismissAllAlerts()
}

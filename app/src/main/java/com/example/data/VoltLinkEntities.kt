package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "bluetooth_devices")
data class BluetoothDeviceEntity(
    @PrimaryKey val address: String,
    val name: String,
    val category: String,
    val batteryLevel: Int, // 0..100, or -1 if never reported
    val isConnected: Boolean,
    val isBonded: Boolean,
    val readingSource: String,
    val alertsEnabled: Boolean = true,
    val customThreshold: Int? = null,
    val lastAlertedAt: Long = 0L,
    val lastBatteryAt: Long = 0L, // Timestamp when batteryLevel was last measured (retained across disconnects!)
    val lastDisconnectedAt: Long = 0L,
    val lastUpdated: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "battery_readings",
    indices = [Index(value = ["deviceAddress", "timestamp"])],
)
data class BatteryReadingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deviceAddress: String,
    val level: Int,
    val timestamp: Long = System.currentTimeMillis(),
    val eventType: String = EVENT_LIVE,
) {
    companion object {
        const val EVENT_LIVE = "LIVE"
        const val EVENT_DISCONNECTED = "DISCONNECTED"
        const val EVENT_RECONNECTED = "RECONNECTED"
    }
}

@Entity(tableName = "alert_events")
data class AlertEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deviceAddress: String,
    val deviceName: String,
    val batteryLevel: Int,
    val threshold: Int,
    val timestamp: Long = System.currentTimeMillis(),
    val isDismissed: Boolean = false,
)

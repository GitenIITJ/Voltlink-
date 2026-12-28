package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VoltLinkDao {
    @Query("SELECT * FROM bluetooth_devices ORDER BY isConnected DESC, lastBatteryAt DESC, name ASC")
    fun observeAllDevices(): Flow<List<BluetoothDeviceEntity>>

    @Query("SELECT * FROM bluetooth_devices ORDER BY isConnected DESC, lastBatteryAt DESC, name ASC")
    suspend fun getAllDevicesOnce(): List<BluetoothDeviceEntity>

    @Query("SELECT * FROM bluetooth_devices WHERE address = :address LIMIT 1")
    fun observeDevice(address: String): Flow<BluetoothDeviceEntity?>

    @Query("SELECT * FROM bluetooth_devices WHERE address = :address LIMIT 1")
    suspend fun getDeviceOnce(address: String): BluetoothDeviceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDevice(device: BluetoothDeviceEntity)

    @Update
    suspend fun updateDevice(device: BluetoothDeviceEntity)

    @Query("UPDATE bluetooth_devices SET isConnected = :connected, lastDisconnectedAt = :disconnectedAt, lastUpdated = :timestamp WHERE address = :address")
    suspend fun setDeviceConnectionState(
        address: String,
        connected: Boolean,
        disconnectedAt: Long,
        timestamp: Long,
    )

    @Query("DELETE FROM bluetooth_devices WHERE address = :address")
    suspend fun deleteDevice(address: String)

    @Query("SELECT * FROM battery_readings WHERE deviceAddress = :address ORDER BY timestamp ASC LIMIT 500")
    fun observeReadingsForDevice(address: String): Flow<List<BatteryReadingEntity>>

    @Query("SELECT * FROM battery_readings ORDER BY timestamp DESC LIMIT 500")
    fun observeRecentReadings(): Flow<List<BatteryReadingEntity>>

    @Query("SELECT * FROM battery_readings WHERE deviceAddress = :address ORDER BY timestamp DESC LIMIT 1")
    suspend fun getLatestReading(address: String): BatteryReadingEntity?

    @Insert
    suspend fun insertReading(reading: BatteryReadingEntity)

    @Query("DELETE FROM battery_readings WHERE deviceAddress = :address")
    suspend fun deleteReadingsForDevice(address: String)

    @Query("DELETE FROM battery_readings WHERE timestamp < :cutoff")
    suspend fun pruneOldReadings(cutoff: Long)

    @Query("SELECT * FROM alert_events WHERE isDismissed = 0 ORDER BY timestamp DESC LIMIT 100")
    fun observeActiveAlerts(): Flow<List<AlertEventEntity>>

    @Insert
    suspend fun insertAlert(event: AlertEventEntity)

    @Query("UPDATE alert_events SET isDismissed = 1 WHERE id = :id")
    suspend fun dismissAlert(id: Long)

    @Query("UPDATE alert_events SET isDismissed = 1")
    suspend fun dismissAllAlerts()
}

package com.example

import android.app.Application
import android.content.Context
import com.example.bluetooth.BluetoothBatteryMonitor
import com.example.data.AppDatabase
import com.example.data.VoltLinkPreferences
import com.example.data.VoltLinkRepository
import com.example.notifications.LowBatteryNotifier

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val database: AppDatabase by lazy { AppDatabase.getInstance(appContext) }
    val preferences: VoltLinkPreferences by lazy { VoltLinkPreferences(appContext) }
    val repository: VoltLinkRepository by lazy {
        VoltLinkRepository(
            context = appContext,
            dao = database.voltLinkDao(),
            preferences = preferences,
        )
    }
    val bluetoothMonitor: BluetoothBatteryMonitor by lazy {
        BluetoothBatteryMonitor(appContext, repository)
    }
}

class VoltLinkApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        LowBatteryNotifier.ensureChannels(this)
    }
}

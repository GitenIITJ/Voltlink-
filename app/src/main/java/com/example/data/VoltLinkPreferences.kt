package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.voltLinkDataStore: DataStore<Preferences> by preferencesDataStore(name = "voltlink_settings")

enum class WidgetThemeMode(val storageKey: String) {
    AUTO("auto"),
    DARK("dark"),
    LIGHT("light");

    companion object {
        fun fromKey(key: String?): WidgetThemeMode =
            entries.firstOrNull { it.storageKey == key } ?: LIGHT
    }
}

data class VoltLinkSettings(
    val alertsEnabled: Boolean = true,
    val lowBatteryThreshold: Int = 20,
    val alertCooldownMinutes: Int = 60,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val backgroundMonitorEnabled: Boolean = false,
    val widgetTheme: WidgetThemeMode = WidgetThemeMode.LIGHT,
    val showPhoneInWidget: Boolean = true,
    val retainDisconnectedLevels: Boolean = true,
)

class VoltLinkPreferences(private val context: Context) {
    private object Keys {
        val ALERTS_ENABLED = booleanPreferencesKey("alerts_enabled")
        val LOW_THRESHOLD = intPreferencesKey("low_battery_threshold")
        val COOLDOWN_MINUTES = intPreferencesKey("alert_cooldown_minutes")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
        val BG_MONITOR_ENABLED = booleanPreferencesKey("background_monitor_enabled")
        val WIDGET_THEME = stringPreferencesKey("widget_theme")
        val SHOW_PHONE_IN_WIDGET = booleanPreferencesKey("show_phone_in_widget")
        val RETAIN_DISCONNECTED = booleanPreferencesKey("retain_disconnected_levels")
    }

    val settingsFlow: Flow<VoltLinkSettings> = context.voltLinkDataStore.data.map { prefs ->
        VoltLinkSettings(
            alertsEnabled = prefs[Keys.ALERTS_ENABLED] ?: true,
            lowBatteryThreshold = (prefs[Keys.LOW_THRESHOLD] ?: 20).coerceIn(5, 50),
            alertCooldownMinutes = prefs[Keys.COOLDOWN_MINUTES] ?: 60,
            soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
            vibrationEnabled = prefs[Keys.VIBRATION_ENABLED] ?: true,
            backgroundMonitorEnabled = prefs[Keys.BG_MONITOR_ENABLED] ?: false,
            widgetTheme = WidgetThemeMode.fromKey(prefs[Keys.WIDGET_THEME] ?: WidgetThemeMode.LIGHT.storageKey),
            showPhoneInWidget = prefs[Keys.SHOW_PHONE_IN_WIDGET] ?: true,
            retainDisconnectedLevels = prefs[Keys.RETAIN_DISCONNECTED] ?: true,
        )
    }

    suspend fun getSettingsOnce(): VoltLinkSettings = settingsFlow.first()

    suspend fun setAlertsEnabled(enabled: Boolean) {
        context.voltLinkDataStore.edit { it[Keys.ALERTS_ENABLED] = enabled }
    }

    suspend fun setLowBatteryThreshold(threshold: Int) {
        context.voltLinkDataStore.edit { it[Keys.LOW_THRESHOLD] = threshold.coerceIn(5, 50) }
    }

    suspend fun setAlertCooldownMinutes(minutes: Int) {
        context.voltLinkDataStore.edit { it[Keys.COOLDOWN_MINUTES] = minutes }
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        context.voltLinkDataStore.edit { it[Keys.SOUND_ENABLED] = enabled }
    }

    suspend fun setVibrationEnabled(enabled: Boolean) {
        context.voltLinkDataStore.edit { it[Keys.VIBRATION_ENABLED] = enabled }
    }

    suspend fun setBackgroundMonitorEnabled(enabled: Boolean) {
        context.voltLinkDataStore.edit { it[Keys.BG_MONITOR_ENABLED] = enabled }
    }

    suspend fun setWidgetTheme(mode: WidgetThemeMode) {
        context.voltLinkDataStore.edit { it[Keys.WIDGET_THEME] = mode.storageKey }
    }

    suspend fun setShowPhoneInWidget(show: Boolean) {
        context.voltLinkDataStore.edit { it[Keys.SHOW_PHONE_IN_WIDGET] = show }
    }

    suspend fun setRetainDisconnectedLevels(retain: Boolean) {
        context.voltLinkDataStore.edit { it[Keys.RETAIN_DISCONNECTED] = retain }
    }
}

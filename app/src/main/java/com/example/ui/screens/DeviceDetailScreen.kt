package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.bluetooth.DeviceCategory
import com.example.data.BatteryReadingEntity
import com.example.data.BluetoothDeviceEntity
import com.example.ui.components.BatteryRingGauge
import com.example.ui.components.DrainHistoryChart
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.batteryStatusColor
import kotlin.math.roundToInt

@Composable
fun DeviceDetailScreen(
    device: BluetoothDeviceEntity?,
    readings: List<BatteryReadingEntity>,
    globalThreshold: Int,
    notificationSyncEnabled: Boolean,
    lastProbeMessage: String?,
    discoveredServices: List<com.example.bluetooth.DiscoveredServiceInfo>,
    hasInstalledWatchApp: Boolean,
    onBack: () -> Unit,
    onUpdateAlertSettings: (alertsEnabled: Boolean, customThreshold: Int?) -> Unit,
    onDeepBleProbe: () -> Unit,
    onOpenWatchApp: () -> Unit,
    onOpenWatchSyncSettings: () -> Unit,
    onRecordManualReading: (Int) -> Unit,
    onRemoveDevice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    var showManualDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (device == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Device no longer tracked",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(onClick = onBack) {
                    Text(stringResource(R.string.action_back))
                }
            }
            return@Box
        }

        val effectiveThreshold = device.customThreshold ?: globalThreshold
        val accent = batteryStatusColor(device.batteryLevel, effectiveThreshold)
        var sliderThreshold by remember(device.customThreshold, globalThreshold) {
            mutableFloatStateOf(effectiveThreshold.toFloat())
        }

        if (showManualDialog) {
            ManualBatteryDialog(
                deviceName = device.name,
                initialLevel = device.batteryLevel.takeIf { it in 0..100 } ?: 75,
                onDismiss = { showManualDialog = false },
                onSave = { lvl ->
                    showManualDialog = false
                    onRecordManualReading(lvl)
                },
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "topbar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("detail_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = device.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = if (device.isConnected) "Connected now" else "Disconnected · Cached",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (device.isConnected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item(key = "gauge") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BatteryRingGauge(
                            level = device.batteryLevel.takeIf { it in 0..100 },
                            threshold = effectiveThreshold,
                            size = 168.dp,
                            strokeWidth = 14.dp,
                            label = if (device.batteryLevel in 0 until effectiveThreshold) "LOW BATTERY" else "CHARGE LEVEL",
                        )
                        Text(
                            text = "Alert threshold: $effectiveThreshold%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item(key = "history") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.detail_history_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${readings.size} pts",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        DrainHistoryChart(
                            readings = readings,
                            threshold = effectiveThreshold,
                            accentColor = accent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp),
                        )

                        if (readings.size < 2) {
                            Text(
                                text = stringResource(R.string.detail_history_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item(key = "alert_override") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.detail_alert_override),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.detail_alert_override_desc, effectiveThreshold),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = device.alertsEnabled,
                                onCheckedChange = { enabled ->
                                    onUpdateAlertSettings(enabled, device.customThreshold)
                                },
                                modifier = Modifier.testTag("detail_alert_switch"),
                            )
                        }

                        if (device.alertsEnabled) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.detail_custom_threshold),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${sliderThreshold.roundToInt()}%",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Slider(
                                value = sliderThreshold,
                                onValueChange = { sliderThreshold = it },
                                onValueChangeFinished = {
                                    onUpdateAlertSettings(true, sliderThreshold.roundToInt())
                                },
                                valueRange = 5f..50f,
                                steps = 8,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary,
                                ),
                                modifier = Modifier.testTag("detail_threshold_slider"),
                            )
                        }
                    }
                }
            }

            item(key = "watch_fix") {
                val context = androidx.compose.ui.platform.LocalContext.current
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("device_watch_fix_card"),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Direct Watch Battery Probe",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Android blocks apps from reading inside Titan Smart World's private data. VoltLink instead scans BLE advertisements (0x180F), refreshes the watch's GATT cache, checks 0x2A19/2A1A/2A1B + notifications, and lets you log the level shown in the watch app.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!lastProbeMessage.isNullOrBlank()) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            ) {
                                Text(
                                    text = lastProbeMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                        if (discoveredServices.isNotEmpty()) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "Discovered GATT Services (${discoveredServices.size})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    discoveredServices.take(10).forEach { svc ->
                                        Text(
                                            text = "${svc.serviceUuid} · ${svc.label}\n  ${svc.characteristics.joinToString(", ").ifEmpty { "(none)" }}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val report = buildString {
                                                appendLine("Device: ${device.name} (${device.address})")
                                                discoveredServices.forEach { svc ->
                                                    appendLine("${svc.serviceUuid} [${svc.label}]: ${svc.characteristics.joinToString(", ")}")
                                                }
                                            }
                                            val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                                            cm?.setPrimaryClip(
                                                android.content.ClipData.newPlainText("VoltLink GATT Report", report),
                                            )
                                            android.widget.Toast.makeText(
                                                context,
                                                "GATT report copied",
                                                android.widget.Toast.LENGTH_SHORT,
                                            ).show()
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text("Copy GATT Report")
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onDeepBleProbe,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("detail_ble_probe_button"),
                            ) {
                                Text("Scan & Probe")
                            }
                            OutlinedButton(
                                onClick = { showManualDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("detail_log_manual_button"),
                            ) {
                                Text("Log %")
                            }
                        }
                        if (hasInstalledWatchApp) {
                            OutlinedButton(
                                onClick = onOpenWatchApp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("detail_open_watch_app_button"),
                            ) {
                                Text("Open Watch Companion App")
                            }
                        }
                        TextButton(
                            onClick = onOpenWatchSyncSettings,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("detail_open_notif_sync_button"),
                        ) {
                            Text(
                                if (notificationSyncEnabled) {
                                    "Optional Notification Sync Active"
                                } else {
                                    "Optional: Enable Notification Sync"
                                },
                            )
                        }
                    }
                }
            }

            item(key = "metadata") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MetaRow(stringResource(R.string.detail_type_label), DeviceCategory.fromKey(device.category).label)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MetaRow(stringResource(R.string.detail_source_label), device.readingSource)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MetaRow(stringResource(R.string.detail_address_label), device.address, mono = true)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MetaRow(stringResource(R.string.detail_bond_label), if (device.isBonded) "Paired" else "Unpaired")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MetaRow(
                            "Last Battery Reading",
                            formatRelativeTime(
                                if (device.lastBatteryAt > 0L) device.lastBatteryAt else device.lastUpdated,
                            ),
                        )
                    }
                }
            }

            if (readings.isNotEmpty()) {
                item(key = "history_log") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Recorded History Log (30 days)",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            readings.asReversed().take(20).forEachIndexed { idx, reading ->
                                if (idx > 0) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = java.text.DateFormat.getDateTimeInstance(
                                                java.text.DateFormat.SHORT,
                                                java.text.DateFormat.SHORT,
                                            ).format(java.util.Date(reading.timestamp)),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = when (reading.eventType) {
                                                BatteryReadingEntity.EVENT_DISCONNECTED -> "Retained on disconnect"
                                                BatteryReadingEntity.EVENT_RECONNECTED -> "Reconnected"
                                                else -> "Live reading"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        text = "${reading.level}%",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = batteryStatusColor(reading.level, effectiveThreshold),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "remove") {
                OutlinedButton(
                    onClick = {
                        onRemoveDevice()
                        onBack()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("detail_remove_button"),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(stringResource(R.string.detail_remove_device))
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ManualBatteryDialog(
    deviceName: String,
    initialLevel: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
) {
    var value by remember { mutableFloatStateOf(initialLevel.toFloat().coerceIn(0f, 100f)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Battery for $deviceName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter the current battery percentage shown inside your watch companion app:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${value.roundToInt()}%",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Slider(
                    value = value,
                    onValueChange = { value = it },
                    valueRange = 0f..100f,
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(value.roundToInt()) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun MetaRow(label: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = if (mono) JetBrainsMonoFontFamily else null,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

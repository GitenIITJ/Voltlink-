package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.bluetooth.AdapterStatus
import com.example.bluetooth.DeviceCategory
import com.example.data.BatteryReadingEntity
import com.example.data.BluetoothDeviceEntity
import com.example.ui.DeviceFilter
import com.example.ui.VoltLinkUiState
import com.example.ui.components.BatteryRingGauge
import com.example.ui.components.DeviceIconBadge
import com.example.ui.components.MiniSparkline
import com.example.ui.components.StatusPulseDot
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.batteryStatusColor

@Composable
fun DashboardScreen(
    state: VoltLinkUiState,
    onRefresh: () -> Unit,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onSelectFilter: (DeviceFilter) -> Unit,
    onDeviceClick: (String) -> Unit,
    onOpenWidgetTab: () -> Unit,
    onEnableWatchSync: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "header") {
                DashboardHeader(
                    state = state,
                    onRefresh = onRefresh,
                    onOpenWidgetTab = onOpenWidgetTab,
                )
            }

            item(key = "hero_summary") {
                TelemetryHeroCard(
                    state = state,
                    onRefresh = onRefresh,
                )
            }

            if (state.lowConnectedCount > 0) {
                item(key = "low_warning") {
                    LowBatteryWarningBanner(state = state)
                }
            }

            if (!state.notificationSyncEnabled) {
                item(key = "watch_sync_tip") {
                    WatchSyncCard(onEnableWatchSync = onEnableWatchSync)
                }
            }

            if (state.devices.isNotEmpty()) {
                item(key = "filters") {
                    FilterChipRow(
                        selected = state.filter,
                        threshold = state.settings.lowBatteryThreshold,
                        onSelect = onSelectFilter,
                    )
                }
            }

            if (state.filteredDevices.isEmpty()) {
                item(key = "empty_state") {
                    EmptyDashboardCard(
                        adapterStatus = state.adapterStatus,
                        hasAnyDevices = state.devices.isNotEmpty(),
                        onRequestPermissions = onRequestPermissions,
                        onEnableBluetooth = onEnableBluetooth,
                        onRefresh = onRefresh,
                        onOpenWidgetTab = onOpenWidgetTab,
                    )
                }
            } else {
                items(
                    items = state.filteredDevices,
                    key = { it.address },
                ) { device ->
                    DeviceTelemetryCard(
                        device = device,
                        globalThreshold = state.settings.lowBatteryThreshold,
                        readings = state.readingsByDevice[device.address].orEmpty(),
                        onClick = { onDeviceClick(device.address) },
                    )
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun DashboardHeader(
    state: VoltLinkUiState,
    onRefresh: () -> Unit,
    onOpenWidgetTab: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.dashboard_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.dashboard_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        IconButton(
            onClick = onOpenWidgetTab,
            modifier = Modifier.testTag("header_widget_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.Widgets,
                contentDescription = stringResource(R.string.action_pin_widget),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        }

        IconButton(
            onClick = onRefresh,
            enabled = !state.isRefreshing,
            modifier = Modifier.testTag("header_refresh_button"),
        ) {
            if (state.isRefreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.action_refresh),
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun TelemetryHeroCard(
    state: VoltLinkUiState,
    onRefresh: () -> Unit,
) {
    val statusText = when (state.adapterStatus) {
        AdapterStatus.ENABLED -> if (state.settings.backgroundMonitorEnabled) {
            stringResource(R.string.status_monitoring_live)
        } else {
            stringResource(R.string.status_monitoring_idle)
        }
        AdapterStatus.DISABLED -> stringResource(R.string.status_bt_off)
        AdapterStatus.PERMISSION_NEEDED -> stringResource(R.string.status_permission_needed)
        AdapterStatus.UNSUPPORTED -> stringResource(R.string.status_bt_unsupported)
    }

    val statusColor = when {
        state.lowConnectedCount > 0 -> MaterialTheme.colorScheme.error
        state.adapterStatus == AdapterStatus.ENABLED -> MaterialTheme.colorScheme.primary
        state.adapterStatus == AdapterStatus.DISABLED -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val heroGradient = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.surfaceContainer,
            MaterialTheme.colorScheme.surface,
        ),
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("telemetry_hero_card"),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        color = Color.Transparent,
    ) {
        Row(
            modifier = Modifier
                .background(heroGradient)
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = statusColor.copy(alpha = 0.14f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusPulseDot(
                            color = statusColor,
                            isPulsing = state.adapterStatus == AdapterStatus.ENABLED,
                            size = 7.dp,
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    StatColumn(
                        value = state.connectedCount.toString(),
                        label = stringResource(R.string.filter_connected),
                        valueColor = MaterialTheme.colorScheme.onSurface,
                    )
                    StatColumn(
                        value = state.lowConnectedCount.toString(),
                        label = "< ${state.settings.lowBatteryThreshold}%",
                        valueColor = if (state.lowConnectedCount > 0) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    StatColumn(
                        value = state.averageConnectedLevel?.let { "$it%" } ?: "—",
                        label = stringResource(R.string.summary_avg_label),
                        valueColor = MaterialTheme.colorScheme.primary,
                    )
                }

                if (state.adapterStatus == AdapterStatus.ENABLED) {
                    Text(
                        text = stringResource(R.string.alerts_threshold_desc, state.settings.lowBatteryThreshold),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            BatteryRingGauge(
                level = state.lowestConnectedLevel,
                threshold = state.settings.lowBatteryThreshold,
                size = 104.dp,
                strokeWidth = 9.dp,
                label = stringResource(R.string.summary_lowest_label).uppercase(),
                modifier = Modifier.clickable { onRefresh() },
            )
        }
    }
}

@Composable
private fun StatColumn(
    value: String,
    label: String,
    valueColor: Color,
) {
    Column {
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleLarge,
            color = valueColor,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LowBatteryWarningBanner(state: VoltLinkUiState) {
    val lowDevices = state.devices.filter { device ->
        val threshold = device.customThreshold ?: state.settings.lowBatteryThreshold
        device.isConnected && device.batteryLevel in 0 until threshold
    }
    val message = if (lowDevices.size == 1) {
        val d = lowDevices.first()
        stringResource(R.string.banner_low_battery_single, d.name, d.batteryLevel)
    } else {
        stringResource(
            R.string.banner_low_battery_multi,
            lowDevices.size,
            state.settings.lowBatteryThreshold,
        )
    }

    AnimatedVisibility(
        visible = lowDevices.isNotEmpty(),
        enter = fadeIn(tween(240)) + slideInVertically { -it / 2 },
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("low_battery_banner"),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.errorContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.BatteryAlert,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun FilterChipRow(
    selected: DeviceFilter,
    threshold: Int,
    onSelect: (DeviceFilter) -> Unit,
) {
    val options = listOf(
        DeviceFilter.ALL to stringResource(R.string.filter_all),
        DeviceFilter.CONNECTED to stringResource(R.string.filter_connected),
        DeviceFilter.LOW_BATTERY to "${stringResource(R.string.filter_low)} (<$threshold%)",
        DeviceFilter.RETAINED to "Retained",
    )

    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(options, key = { it.first.name }) { (filter, label) ->
            val isSelected = selected == filter
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(filter) },
                label = {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = isSelected,
                    borderColor = MaterialTheme.colorScheme.outline,
                    selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                ),
                modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}"),
            )
        }
    }
}

@Composable
private fun DeviceTelemetryCard(
    device: BluetoothDeviceEntity,
    globalThreshold: Int,
    readings: List<BatteryReadingEntity>,
    onClick: () -> Unit,
) {
    val threshold = device.customThreshold ?: globalThreshold
    val accent = batteryStatusColor(device.batteryLevel, threshold)
    val isLow = device.batteryLevel in 0 until threshold
    val isRetained = !device.isConnected && device.batteryLevel in 0..100

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick)
            .testTag("device_card_${device.address}"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isLow && device.isConnected) 1.5.dp else 1.dp,
            color = if (isLow && device.isConnected) {
                accent.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outline
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DeviceIconBadge(
                    categoryKey = device.category,
                    accentColor = if (device.isConnected) accent else accent.copy(alpha = 0.65f),
                )

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = device.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isLow && device.isConnected) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = accent.copy(alpha = 0.16f),
                            ) {
                                Text(
                                    text = stringResource(R.string.widget_low_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        } else if (isRetained) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                Text(
                                    text = "RETAINED",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusPulseDot(
                            color = if (device.isConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            isPulsing = device.isConnected,
                            size = 6.dp,
                        )
                        Text(
                            text = buildString {
                                append(
                                    when {
                                        device.isConnected -> "Connected"
                                        isRetained -> "Last known"
                                        else -> "Disconnected"
                                    },
                                )
                                append(" · ")
                                append(DeviceCategory.fromKey(device.category).label)
                                append(" · ")
                                append(
                                    formatRelativeTime(
                                        if (device.lastBatteryAt > 0L) device.lastBatteryAt else device.lastUpdated,
                                    ),
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (device.batteryLevel in 0..100) "${device.batteryLevel}%" else "—",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge,
                        color = if (device.isConnected) accent else accent.copy(alpha = 0.78f),
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LinearProgressIndicator(
                    progress = {
                        if (device.batteryLevel in 0..100) device.batteryLevel / 100f else 0f
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = if (device.isConnected) accent else accent.copy(alpha = 0.6f),
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                    strokeCap = StrokeCap.Round,
                )

                MiniSparkline(
                    readings = readings.takeLast(16),
                    threshold = threshold,
                    accentColor = if (device.isConnected) accent else accent.copy(alpha = 0.6f),
                    modifier = Modifier
                        .width(64.dp)
                        .height(20.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyDashboardCard(
    adapterStatus: AdapterStatus,
    hasAnyDevices: Boolean,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onRefresh: () -> Unit,
    onOpenWidgetTab: () -> Unit,
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_bt_empty_state_1798128825944)
    } else {
        null
    }

    val (title, body, primaryLabel, primaryAction) = when {
        hasAnyDevices -> EmptyStateSpec(
            title = stringResource(R.string.empty_filter_title),
            body = stringResource(R.string.empty_filter_body),
            cta = stringResource(R.string.action_refresh),
            action = onRefresh,
        )
        adapterStatus == AdapterStatus.PERMISSION_NEEDED -> EmptyStateSpec(
            title = stringResource(R.string.empty_permission_title),
            body = stringResource(R.string.empty_permission_body),
            cta = stringResource(R.string.action_grant_permissions),
            action = onRequestPermissions,
        )
        adapterStatus == AdapterStatus.DISABLED -> EmptyStateSpec(
            title = stringResource(R.string.empty_bt_off_title),
            body = stringResource(R.string.empty_bt_off_body),
            cta = stringResource(R.string.action_enable_bluetooth),
            action = onEnableBluetooth,
        )
        adapterStatus == AdapterStatus.UNSUPPORTED -> EmptyStateSpec(
            title = stringResource(R.string.empty_unsupported_title),
            body = stringResource(R.string.empty_unsupported_body),
            cta = stringResource(R.string.action_pin_widget),
            action = onOpenWidgetTab,
        )
        else -> EmptyStateSpec(
            title = stringResource(R.string.empty_no_devices_title),
            body = stringResource(R.string.empty_no_devices_body),
            cta = stringResource(R.string.action_scan_now),
            action = onRefresh,
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_empty_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = R.drawable.img_bt_empty_state_1798128825944,
                contentDescription = title,
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .clip(MaterialTheme.shapes.medium),
            )

            Icon(
                imageVector = if (adapterStatus == AdapterStatus.DISABLED) {
                    Icons.Rounded.BluetoothDisabled
                } else {
                    Icons.Rounded.Bluetooth
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )

            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )

            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = primaryAction,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("empty_primary_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Text(text = primaryLabel)
                }

                if (adapterStatus != AdapterStatus.UNSUPPORTED) {
                    OutlinedButton(
                        onClick = onOpenWidgetTab,
                        modifier = Modifier.testTag("empty_widget_button"),
                    ) {
                        Text(text = stringResource(R.string.nav_widget))
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchSyncCard(onEnableWatchSync: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("watch_sync_banner"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Bluetooth,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Titan / Smartwatch Battery Options",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    text = "Open your watch to run BLE GATT + Ad Scan, inspect exposed UUIDs, or enable optional companion sync.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                )
            }
            OutlinedButton(
                onClick = onEnableWatchSync,
                modifier = Modifier.testTag("enable_watch_sync_button"),
            ) {
                Text("Sync")
            }
        }
    }
}

private data class EmptyStateSpec(
    val title: String,
    val body: String,
    val cta: String,
    val action: () -> Unit,
)

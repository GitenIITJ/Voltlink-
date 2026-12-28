package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.bluetooth.DeviceCategory
import com.example.data.BluetoothDeviceEntity
import com.example.data.WidgetThemeMode
import com.example.ui.VoltLinkUiState

private val GlassGreen = Color(0xFF1FD167)
private val GlassAmber = Color(0xFFF5B727)
private val GlassCoral = Color(0xFFFF4D4F)
private val GlassBlue = Color(0xFF3B82F6)
private val GlassCyan = Color(0xFF38BDF8)
private val GlassAqua = Color(0xFF67E8F9)

@Composable
fun WidgetScreen(
    state: VoltLinkUiState,
    onSelectWidgetTheme: (WidgetThemeMode) -> Unit,
    onShowPhoneChange: (Boolean) -> Unit,
    onRetainDisconnectedChange: (Boolean) -> Unit,
    onPinWidget: () -> Unit,
    onRefreshWidgets: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isPreviewDark = when (state.settings.widgetTheme) {
        WidgetThemeMode.DARK -> true
        WidgetThemeMode.LIGHT -> false
        WidgetThemeMode.AUTO -> isSystemInDarkTheme()
    }

    val previewItems = buildList {
        val eligible = state.devices
            .filter { device ->
                device.isConnected || (state.settings.retainDisconnectedLevels && device.batteryLevel in 0..100)
            }
            .sortedWith(
                compareByDescending<BluetoothDeviceEntity> { it.isConnected }
                    .thenByDescending { it.batteryLevel in 0..100 }
                    .thenByDescending { it.lastBatteryAt }
                    .thenBy { it.name.lowercase() },
            )
        for (d in eligible.take(3)) {
            add(
                GlassWidgetItem(
                    name = d.name,
                    category = DeviceCategory.fromKey(d.category),
                    level = d.batteryLevel,
                    isRetained = !d.isConnected,
                    threshold = d.customThreshold ?: state.settings.lowBatteryThreshold,
                ),
            )
        }
        if (state.settings.showPhoneInWidget && size < 3) {
            add(
                GlassWidgetItem(
                    name = "This Phone",
                    category = DeviceCategory.PHONE,
                    level = state.phoneBatteryLevel,
                    isRetained = false,
                    threshold = state.settings.lowBatteryThreshold,
                ),
            )
        }
    }

    val heroItem = previewItems.firstOrNull { it.category != DeviceCategory.PHONE && !it.isRetained && it.level in 0..100 }
        ?: previewItems.firstOrNull { it.level in 0..100 }
        ?: previewItems.firstOrNull()

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "header") {
                Column {
                    Text(
                        text = stringResource(R.string.widget_screen_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Glassmorphic 4×2 Bluetooth Devices widget",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "live_preview") {
                GlassmorphicWidgetPreviewStage(
                    heroItem = heroItem,
                    items = previewItems,
                    connectedCount = state.connectedCount,
                    retainedCount = state.devices.count { !it.isConnected && it.batteryLevel in 0..100 },
                    isDark = isPreviewDark,
                )
            }

            item(key = "theme_selector") {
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
                        Text(
                            text = stringResource(R.string.widget_theme_label),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                WidgetThemeMode.LIGHT to "Frosted",
                                WidgetThemeMode.DARK to "Smoked",
                                WidgetThemeMode.AUTO to stringResource(R.string.widget_theme_auto),
                            ).forEach { (mode, label) ->
                                FilterChip(
                                    selected = state.settings.widgetTheme == mode,
                                    onClick = { onSelectWidgetTheme(mode) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("widget_theme_${mode.storageKey}"),
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Smartphone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Show Phone Fallback",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Fill an open pill slot with this phone's live battery",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.settings.showPhoneInWidget,
                                onCheckedChange = onShowPhoneChange,
                                modifier = Modifier.testTag("widget_show_phone_switch"),
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Retain Disconnected Levels",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Keep showing last-known charge for cases & watches after disconnect",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.settings.retainDisconnectedLevels,
                                onCheckedChange = onRetainDisconnectedChange,
                                modifier = Modifier.testTag("widget_retain_switch"),
                            )
                        }
                    }
                }
            }

            item(key = "actions") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onPinWidget,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pin_widget_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddToHomeScreen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(stringResource(R.string.widget_add_button))
                    }

                    OutlinedButton(
                        onClick = onRefreshWidgets,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("refresh_widget_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(stringResource(R.string.widget_refresh_button))
                    }
                }
            }

            item(key = "manual_steps") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "How to place manually",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.widget_manual_steps),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun GlassmorphicWidgetPreviewStage(
    heroItem: GlassWidgetItem?,
    items: List<GlassWidgetItem>,
    connectedCount: Int,
    retainedCount: Int,
    isDark: Boolean,
) {
    val stageBrush = Brush.linearGradient(
        colors = listOf(
            Color(0xFF9DB4D8),
            Color(0xFFBEC8E2),
            Color(0xFF8DA2C8),
        ),
    )
    val glassBrush = if (isDark) {
        Brush.linearGradient(
            colors = listOf(Color(0xDF1B2436), Color(0xDF141B29), Color(0xDF101624)),
        )
    } else {
        Brush.linearGradient(
            colors = listOf(Color(0xD9E4ECF8), Color(0xD9EEF3FA), Color(0xD9DCE5F3)),
        )
    }
    val borderStroke = if (isDark) Color(0x40FFFFFF) else Color(0xCCFFFFFF)
    val primaryText = if (isDark) Color(0xFFF1F5F9) else Color(0xFF111827)
    val mutedText = if (isDark) Color(0xFFA2B0C4) else Color(0xFF526074)
    val pillBg = if (isDark) Color(0x2EFFFFFF) else Color(0x88FFFFFF)
    val trackColor = if (isDark) Color(0x44CBD5E1) else Color(0x5594A3B8)

    val subtitle = when {
        connectedCount > 0 && retainedCount > 0 -> "Connected · $connectedCount · $retainedCount retained"
        connectedCount == 1 -> "Connected · 1 device"
        connectedCount > 1 -> "Connected · $connectedCount devices"
        retainedCount > 0 -> "Retained · $retainedCount saved"
        else -> "Tap to monitor devices"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(stageBrush)
            .padding(horizontal = 14.dp, vertical = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(14.dp, RoundedCornerShape(28.dp))
                .testTag("widget_preview_surface"),
            shape = RoundedCornerShape(28.dp),
            color = Color.Transparent,
            border = BorderStroke(1.2.dp, borderStroke),
        ) {
            Column(
                modifier = Modifier
                    .background(glassBrush)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF3B82F6), Color(0xFF6366F1), Color(0xFF818CF8)),
                                ),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bluetooth,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Bluetooth Devices",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = primaryText,
                            maxLines = 1,
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = mutedText,
                            maxLines = 1,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(if (isDark) Color(0x33FFFFFF) else Color(0x70FFFFFF)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = primaryText,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                // Body Two-Column Layout
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Left Hero Ring
                    Column(
                        modifier = Modifier.weight(0.42f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        HeroGradientRingPreview(
                            item = heroItem,
                            trackColor = trackColor,
                            primaryText = primaryText,
                            mutedText = mutedText,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            val dotColor = when {
                                heroItem == null -> mutedText
                                heroItem.level in 0 until heroItem.threshold -> GlassCoral
                                heroItem.isRetained -> mutedText
                                heroItem.level in heroItem.threshold until (heroItem.threshold + 15) -> GlassAmber
                                else -> GlassGreen
                            }
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(dotColor),
                            )
                            Text(
                                text = heroItem?.name ?: "Tap to scan",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = mutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // Right 3 Frosted Pill Rows
                    Column(
                        modifier = Modifier.weight(0.58f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (items.isEmpty()) {
                            repeat(3) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(pillBg),
                                )
                            }
                        } else {
                            items.forEach { item ->
                                PillDevicePreviewRow(
                                    item = item,
                                    pillBg = pillBg,
                                    borderStroke = borderStroke,
                                    primaryText = primaryText,
                                    mutedText = mutedText,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroGradientRingPreview(
    item: GlassWidgetItem?,
    trackColor: Color,
    primaryText: Color,
    mutedText: Color,
) {
    val iconRes = ringIconForCategory(item?.category)
    val level = item?.level ?: -1

    Box(
        modifier = Modifier.size(92.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 7.dp.toPx()
            val pad = strokePx / 2f + 2.dp.toPx()
            val arcSize = Size(size.width - pad * 2f, size.height - pad * 2f)

            drawOval(
                color = trackColor,
                topLeft = Offset(pad, pad),
                size = arcSize,
                style = Stroke(width = strokePx),
            )

            if (level in 0..100) {
                val gradientColors = when {
                    level < (item?.threshold ?: 20) -> listOf(GlassCoral, Color(0xFFFF7A59), GlassCoral)
                    level < (item?.threshold ?: 20) + 15 -> listOf(GlassAmber, Color(0xFFFFD166), GlassAmber)
                    else -> listOf(GlassBlue, GlassCyan, GlassAqua, GlassBlue)
                }
                drawArc(
                    brush = Brush.sweepGradient(gradientColors),
                    startAngle = -90f,
                    sweepAngle = (level / 100f) * 360f,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = arcSize,
                    alpha = if (item?.isRetained == true) 0.58f else 1f,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = item?.name,
                tint = when {
                    item == null -> mutedText.copy(alpha = 0.45f)
                    item.isRetained -> primaryText.copy(alpha = 0.6f)
                    else -> primaryText
                },
                modifier = Modifier.size(28.dp),
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (level in 0..100) "$level%" else "—",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = when {
                    level in 0 until (item?.threshold ?: 20) -> GlassCoral
                    item?.isRetained == true -> mutedText
                    else -> primaryText
                },
            )
        }
    }
}

@Composable
private fun PillDevicePreviewRow(
    item: GlassWidgetItem,
    pillBg: Color,
    borderStroke: Color,
    primaryText: Color,
    mutedText: Color,
) {
    val contentColor = if (item.isRetained) mutedText else primaryText
    val fillColor = when {
        item.level < 0 -> Color.Transparent
        item.level < item.threshold -> GlassCoral
        item.level < item.threshold + 15 -> GlassAmber
        else -> GlassGreen
    }.let { if (item.isRetained) it.copy(alpha = 0.58f) else it }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp),
        shape = RoundedCornerShape(18.dp),
        color = pillBg,
        border = BorderStroke(0.8.dp, borderStroke.copy(alpha = 0.7f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                painter = painterResource(ringIconForCategory(item.category)),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = item.name,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (item.level in 0..100) "${item.level}%" else "—",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (item.level in 0 until item.threshold) GlassCoral else contentColor,
            )
            // Mini horizontal battery pill icon
            Canvas(modifier = Modifier.size(width = 20.dp, height = 11.dp)) {
                val strokePx = 1.2.dp.toPx()
                val bodyW = size.width - 3.dp.toPx()
                drawRoundRect(
                    color = mutedText.copy(alpha = 0.7f),
                    topLeft = Offset(0f, 0.5.dp.toPx()),
                    size = Size(bodyW, size.height - 1.dp.toPx()),
                    cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
                    style = Stroke(width = strokePx),
                )
                drawRoundRect(
                    color = mutedText.copy(alpha = 0.7f),
                    topLeft = Offset(bodyW + 1.dp.toPx(), size.height * 0.28f),
                    size = Size(2.dp.toPx(), size.height * 0.44f),
                    cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                )
                if (item.level in 0..100) {
                    val pad = 1.8.dp.toPx()
                    val innerMaxW = bodyW - pad * 2f
                    val fillW = (innerMaxW * (item.level / 100f)).coerceAtLeast(if (item.level > 0) 2.dp.toPx() else 0f)
                    drawRoundRect(
                        color = fillColor,
                        topLeft = Offset(pad, 0.5.dp.toPx() + pad),
                        size = Size(fillW, size.height - 1.dp.toPx() - pad * 2f),
                        cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
                    )
                }
            }
        }
    }
}

private fun ringIconForCategory(category: DeviceCategory?): Int {
    return when (category) {
        DeviceCategory.PHONE -> R.drawable.ic_ring_phone
        DeviceCategory.WATCH -> R.drawable.ic_ring_watch
        DeviceCategory.EARBUDS -> R.drawable.ic_ring_earbuds
        DeviceCategory.CHARGING_CASE -> R.drawable.ic_ring_case
        DeviceCategory.HEADPHONES -> R.drawable.ic_ring_headphones
        DeviceCategory.SPEAKER -> R.drawable.ic_ring_speaker
        else -> R.drawable.ic_ring_bluetooth
    }
}

private data class GlassWidgetItem(
    val name: String,
    val category: DeviceCategory,
    val level: Int,
    val isRetained: Boolean,
    val threshold: Int,
)

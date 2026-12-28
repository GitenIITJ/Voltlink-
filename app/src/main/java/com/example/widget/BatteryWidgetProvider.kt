package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import com.example.MainActivity
import com.example.R
import com.example.VoltLinkApp
import com.example.bluetooth.DeviceCategory
import com.example.bluetooth.PhoneBatteryReader
import com.example.data.BluetoothDeviceEntity
import com.example.data.WidgetThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BatteryWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pendingResult = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            try {
                updateWidgetsNow(context, appWidgetManager, appWidgetIds)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH_WIDGET) {
            val pendingResult = goAsync()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            scope.launch {
                try {
                    val app = context.applicationContext as? VoltLinkApp
                    app?.container?.bluetoothMonitor?.refreshConnectedDevices()
                    val manager = AppWidgetManager.getInstance(context)
                    val ids = manager.getAppWidgetIds(
                        ComponentName(context, BatteryWidgetProvider::class.java),
                    )
                    if (ids.isNotEmpty()) {
                        updateWidgetsNow(context, manager, ids)
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH_WIDGET = "com.example.action.REFRESH_BATTERY_WIDGET"

        private const val BAT_HEALTHY = 0xFF1FD167.toInt()
        private const val BAT_AMBER = 0xFFF5B727.toInt()
        private const val BAT_CORAL = 0xFFFF4D4F.toInt()

        private const val HERO_BLUE = 0xFF3B82F6.toInt()
        private const val HERO_CYAN = 0xFF38BDF8.toInt()
        private const val HERO_AQUA = 0xFF67E8F9.toInt()

        private const val TRACK_LIGHT = 0x5594A3B8
        private const val TRACK_DARK = 0x44CBD5E1

        private const val TEXT_LIGHT = 0xFF111827.toInt()
        private const val TEXT_LIGHT_MUTED = 0xFF526074.toInt()
        private const val TEXT_DARK = 0xFFF1F5F9.toInt()
        private const val TEXT_DARK_MUTED = 0xFFA2B0C4.toInt()

        fun requestUpdateAll(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(
                ComponentName(appContext, BatteryWidgetProvider::class.java),
            )
            if (ids.isEmpty()) return
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                updateWidgetsNow(appContext, manager, ids)
            }
        }

        private suspend fun updateWidgetsNow(
            context: Context,
            manager: AppWidgetManager,
            widgetIds: IntArray,
        ) {
            val app = context.applicationContext as? VoltLinkApp ?: return
            val allDevices = app.container.repository.getAllDevicesOnce()
            val settings = app.container.preferences.getSettingsOnce()

            val isDark = when (settings.widgetTheme) {
                WidgetThemeMode.DARK -> true
                WidgetThemeMode.LIGHT -> false
                WidgetThemeMode.AUTO -> {
                    val nightMode = context.resources.configuration.uiMode and
                        Configuration.UI_MODE_NIGHT_MASK
                    nightMode == Configuration.UI_MODE_NIGHT_YES
                }
            }

            val items = mutableListOf<WidgetDeviceItem>()

            // Collect connected BT devices first, then retained disconnected devices with saved battery
            val eligibleBt = allDevices
                .filter { device ->
                    device.isConnected || (settings.retainDisconnectedLevels && device.batteryLevel in 0..100)
                }
                .sortedWith(
                    compareByDescending<BluetoothDeviceEntity> { it.isConnected }
                        .thenByDescending { it.batteryLevel in 0..100 }
                        .thenByDescending { it.lastBatteryAt }
                        .thenBy { it.name.lowercase() },
                )

            for (device in eligibleBt.take(3)) {
                items.add(
                    WidgetDeviceItem(
                        address = device.address,
                        name = device.name,
                        category = DeviceCategory.fromKey(device.category),
                        level = device.batteryLevel,
                        isRetained = !device.isConnected,
                        threshold = device.customThreshold ?: settings.lowBatteryThreshold,
                    ),
                )
            }

            if (settings.showPhoneInWidget && items.size < 3) {
                val phonePct = PhoneBatteryReader.readBatteryLevel(context)
                items.add(
                    WidgetDeviceItem(
                        address = null,
                        name = "This Phone",
                        category = DeviceCategory.PHONE,
                        level = phonePct,
                        isRetained = false,
                        threshold = settings.lowBatteryThreshold,
                    ),
                )
            }

            val connectedCount = allDevices.count { it.isConnected }
            val retainedCount = allDevices.count { !it.isConnected && it.batteryLevel in 0..100 }

            // Featured hero device: prioritize first connected BT device with battery, else lowest known, else phone
            val heroItem = items.firstOrNull { it.address != null && !it.isRetained && it.level in 0..100 }
                ?: items.firstOrNull { it.level in 0..100 }
                ?: items.firstOrNull()

            val heroBitmap = renderHeroRingBitmap(context, heroItem, isDark)
            val batteryBitmaps = (0 until 3).map { index ->
                val item = items.getOrNull(index)
                renderBatteryPillBitmap(item, isDark)
            }

            for (appWidgetId in widgetIds) {
                val views = buildRemoteViews(
                    context = context,
                    heroItem = heroItem,
                    heroBitmap = heroBitmap,
                    items = items,
                    batteryBitmaps = batteryBitmaps,
                    connectedCount = connectedCount,
                    retainedCount = retainedCount,
                    isDark = isDark,
                )
                manager.updateAppWidget(appWidgetId, views)
            }
        }

        private fun buildRemoteViews(
            context: Context,
            heroItem: WidgetDeviceItem?,
            heroBitmap: Bitmap,
            items: List<WidgetDeviceItem>,
            batteryBitmaps: List<Bitmap>,
            connectedCount: Int,
            retainedCount: Int,
            isDark: Boolean,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_battery_dashboard)

            val primaryText = if (isDark) TEXT_DARK else TEXT_LIGHT
            val mutedText = if (isDark) TEXT_DARK_MUTED else TEXT_LIGHT_MUTED

            views.setInt(
                R.id.widget_root,
                "setBackgroundResource",
                if (isDark) R.drawable.widget_glass_dark else R.drawable.widget_glass_light,
            )
            views.setInt(
                R.id.widget_chevron_btn,
                "setBackgroundResource",
                if (isDark) R.drawable.widget_chevron_bg_dark else R.drawable.widget_chevron_bg_light,
            )
            views.setImageViewResource(
                R.id.widget_chevron_icon,
                if (isDark) R.drawable.ic_widget_chevron_light else R.drawable.ic_widget_chevron_dark,
            )
            views.setTextColor(R.id.widget_title, primaryText)
            views.setTextColor(R.id.widget_subtitle, mutedText)

            val subtitleText = when {
                connectedCount > 0 && retainedCount > 0 ->
                    "Connected · $connectedCount · $retainedCount retained"
                connectedCount == 1 -> "Connected · 1 device"
                connectedCount > 1 -> "Connected · $connectedCount devices"
                retainedCount > 0 -> "Retained · $retainedCount saved"
                else -> "Tap to monitor devices"
            }
            views.setTextViewText(R.id.widget_subtitle, subtitleText)

            // Open main dashboard
            val rootIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val rootPending = PendingIntent.getActivity(
                context,
                0,
                rootIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, rootPending)
            views.setOnClickPendingIntent(R.id.widget_chevron_btn, rootPending)

            // Featured left hero ring
            views.setImageViewBitmap(R.id.widget_hero_ring, heroBitmap)
            if (heroItem != null) {
                val dotColor = when {
                    heroItem.level in 0 until heroItem.threshold -> BAT_CORAL
                    heroItem.isRetained -> mutedText
                    heroItem.level in heroItem.threshold until (heroItem.threshold + 15) -> BAT_AMBER
                    else -> BAT_HEALTHY
                }
                val labelText = "●  ${heroItem.name}"
                val span = SpannableString(labelText).apply {
                    setSpan(ForegroundColorSpan(dotColor), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    setSpan(ForegroundColorSpan(mutedText), 1, labelText.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                views.setTextViewText(R.id.widget_hero_label, span)
                if (heroItem.address != null) {
                    views.setOnClickPendingIntent(
                        R.id.widget_hero_container,
                        detailPendingIntent(context, heroItem.address),
                    )
                } else {
                    views.setOnClickPendingIntent(R.id.widget_hero_container, rootPending)
                }
            } else {
                views.setTextViewText(R.id.widget_hero_label, "●  Tap to scan")
                views.setTextColor(R.id.widget_hero_label, mutedText)
            }

            // Right 3 frosted pill rows
            val pillIds = listOf(
                PillIds(R.id.widget_pill_1, R.id.widget_pill_icon_1, R.id.widget_pill_name_1, R.id.widget_pill_pct_1, R.id.widget_pill_bat_1),
                PillIds(R.id.widget_pill_2, R.id.widget_pill_icon_2, R.id.widget_pill_name_2, R.id.widget_pill_pct_2, R.id.widget_pill_bat_2),
                PillIds(R.id.widget_pill_3, R.id.widget_pill_icon_3, R.id.widget_pill_name_3, R.id.widget_pill_pct_3, R.id.widget_pill_bat_3),
            )

            pillIds.forEachIndexed { index, ids ->
                val item = items.getOrNull(index)
                views.setInt(
                    ids.rowId,
                    "setBackgroundResource",
                    if (isDark) R.drawable.widget_pill_dark else R.drawable.widget_pill_light,
                )

                if (item == null) {
                    views.setViewVisibility(ids.rowId, View.INVISIBLE)
                } else {
                    views.setViewVisibility(ids.rowId, View.VISIBLE)
                    views.setImageViewResource(ids.iconId, iconResForCategory(item.category))
                    views.setInt(ids.iconId, "setColorFilter", if (item.isRetained) mutedText else primaryText)
                    views.setTextViewText(ids.nameId, item.name)
                    views.setTextColor(ids.nameId, if (item.isRetained) mutedText else primaryText)

                    val pctStr = if (item.level in 0..100) "${item.level}%" else "—"
                    val pctColor = when {
                        item.level in 0 until item.threshold -> BAT_CORAL
                        item.isRetained -> mutedText
                        else -> primaryText
                    }
                    views.setTextViewText(ids.pctId, pctStr)
                    views.setTextColor(ids.pctId, pctColor)
                    views.setImageViewBitmap(ids.batId, batteryBitmaps[index])

                    if (item.address != null) {
                        views.setOnClickPendingIntent(
                            ids.rowId,
                            detailPendingIntent(context, item.address),
                        )
                    } else {
                        views.setOnClickPendingIntent(ids.rowId, rootPending)
                    }
                }
            }

            return views
        }

        private fun detailPendingIntent(context: Context, address: String): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_DEVICE_ADDRESS, address)
            }
            return PendingIntent.getActivity(
                context,
                address.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun renderHeroRingBitmap(
            context: Context,
            item: WidgetDeviceItem?,
            isDark: Boolean,
        ): Bitmap {
            val size = 240
            val stroke = 17f
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)

            val pad = stroke / 2f + 10f
            val rect = RectF(pad, pad, size - pad, size - pad)

            // Frosted circular track
            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                color = if (isDark) TRACK_DARK else TRACK_LIGHT
            }
            canvas.drawOval(rect, trackPaint)

            if (item != null && item.level in 0..100) {
                val colors = when {
                    item.level < item.threshold -> intArrayOf(BAT_CORAL, 0xFFFF7A59.toInt(), BAT_CORAL)
                    item.level < item.threshold + 15 -> intArrayOf(BAT_AMBER, 0xFFFFD166.toInt(), BAT_AMBER)
                    else -> intArrayOf(HERO_BLUE, HERO_CYAN, HERO_AQUA, HERO_BLUE)
                }
                val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = stroke
                    strokeCap = Paint.Cap.ROUND
                    alpha = if (item.isRetained) 150 else 255
                    shader = SweepGradient(size / 2f, size / 2f, colors, null)
                }
                canvas.save()
                canvas.rotate(-90f, size / 2f, size / 2f)
                val sweep = (item.level / 100f) * 360f
                canvas.drawArc(rect, 0f, sweep, false, ringPaint)
                canvas.restore()
            }

            // Centered device silhouette icon (slightly upper half, leaving room for bold % below)
            val iconRes = if (item != null) iconResForCategory(item.category) else R.drawable.ic_ring_bluetooth
            val drawable: Drawable? = ContextCompat.getDrawable(context, iconRes)?.mutate()
            if (drawable != null) {
                val tint = when {
                    item == null -> if (isDark) 0x66F1F5F9 else 0x66111827
                    item.isRetained -> if (isDark) 0x99F1F5F9.toInt() else 0x99111827.toInt()
                    else -> if (isDark) TEXT_DARK else TEXT_LIGHT
                }
                DrawableCompat.setTint(drawable, tint)
                val iconSz = 78
                val left = (size - iconSz) / 2
                val top = 50
                drawable.setBounds(left, top, left + iconSz, top + iconSz)
                drawable.draw(canvas)
            }

            // Bold percentage tucked inside lower half of hero ring
            val pctText = if (item != null && item.level in 0..100) "${item.level}%" else "—"
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = when {
                    item == null -> if (isDark) TEXT_DARK_MUTED else TEXT_LIGHT_MUTED
                    item.level in 0 until item.threshold -> BAT_CORAL
                    item.isRetained -> if (isDark) TEXT_DARK_MUTED else TEXT_LIGHT_MUTED
                    else -> if (isDark) TEXT_DARK else TEXT_LIGHT
                }
                textSize = 42f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText(pctText, size / 2f, 178f, textPaint)

            return bitmap
        }

        private fun renderBatteryPillBitmap(
            item: WidgetDeviceItem?,
            isDark: Boolean,
        ): Bitmap {
            val w = 66
            val h = 36
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)

            val stroke = 2.6f
            val bodyRight = w - 9f
            val bodyRect = RectF(stroke, stroke + 2f, bodyRight, h - stroke - 2f)

            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                color = if (isDark) 0x88CBD5E1.toInt() else 0x8864748B.toInt()
            }
            canvas.drawRoundRect(bodyRect, 7f, 7f, borderPaint)

            // Terminal cap on the right
            val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = if (isDark) 0x88CBD5E1.toInt() else 0x8864748B.toInt()
            }
            val capRect = RectF(bodyRight + 2.5f, h / 2f - 6f, w - 1f, h / 2f + 6f)
            canvas.drawRoundRect(capRect, 3f, 3f, capPaint)

            if (item != null && item.level in 0..100) {
                val baseColor = when {
                    item.level < item.threshold -> BAT_CORAL
                    item.level < item.threshold + 15 -> BAT_AMBER
                    else -> BAT_HEALTHY
                }
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = if (item.isRetained) {
                        Color.argb(145, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                    } else {
                        baseColor
                    }
                }
                val innerPad = 4.2f
                val maxFillW = (bodyRect.right - innerPad) - (bodyRect.left + innerPad)
                val fillW = (maxFillW * (item.level / 100f)).coerceAtLeast(if (item.level > 0) 6f else 0f)
                val fillRect = RectF(
                    bodyRect.left + innerPad,
                    bodyRect.top + innerPad,
                    bodyRect.left + innerPad + fillW,
                    bodyRect.bottom - innerPad,
                )
                canvas.drawRoundRect(fillRect, 4f, 4f, fillPaint)
            }

            return bitmap
        }

        private fun iconResForCategory(category: DeviceCategory): Int {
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
    }

    private data class WidgetDeviceItem(
        val address: String?,
        val name: String,
        val category: DeviceCategory,
        val level: Int,
        val isRetained: Boolean,
        val threshold: Int,
    )

    private data class PillIds(
        val rowId: Int,
        val iconId: Int,
        val nameId: Int,
        val pctId: Int,
        val batId: Int,
    )
}

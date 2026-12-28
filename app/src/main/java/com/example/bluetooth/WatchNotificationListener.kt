package com.example.bluetooth

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.VoltLinkApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Opt-in NotificationListenerService that extracts battery percentages exclusively
 * from smartwatch/wearable companion app notifications (e.g., Titan Smart World,
 * Fastrack Reflex, NoiseFit, boAt Crest, Zepp/Amazfit, Fire-Boltt, Fitbit, Garmin).
 *
 * No message content, sender names, or non-wearable notifications are stored or read.
 */
class WatchNotificationListener : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        super.onListenerConnected()
        // Immediately parse any currently active companion app notifications on connect!
        try {
            activeNotifications?.forEach { processNotification(it) }
        } catch (_: Exception) {
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        processNotification(sbn)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun processNotification(sbn: StatusBarNotification) {
        val pkg = sbn.packageName?.lowercase() ?: return
        if (!isSupportedCompanionPackage(pkg)) return

        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        val combined = "$title $text $bigText $subText"

        val batteryLevel = extractBatteryPercentage(combined) ?: return

        val displayName = inferWatchName(pkg, title)
        val app = applicationContext as? VoltLinkApp ?: return
        scope.launch {
            app.container.repository.recordCompanionBatteryReading(
                companionPackage = pkg,
                watchName = displayName,
                batteryLevel = batteryLevel,
                sourceLabel = "Companion Sync (${friendlyAppName(pkg)})",
            )
        }
    }

    companion object {
        private val COMPANION_KEYWORDS = listOf(
            "titan",
            "fastrack",
            "reflex",
            "noisefit",
            "noise",
            "boat",
            "crest",
            "amazfit",
            "zepp",
            "huami",
            "fireboltt",
            "da.fit",
            "dafit",
            "fitpro",
            "veryfit",
            "jyou",
            "wearfit",
            "fitcloud",
            "hryfine",
            "gloryfit",
            "fittot",
            "realme.link",
            "oneplus.health",
            "heytap.health",
            "garmin",
            "fitbit",
            "samsung.accessory",
            "shealth",
            "watch",
            "smartwatch",
        )

        private val BATTERY_PATTERNS = listOf(
            Regex("""(?:battery|charge|power|batt|remaining|level)[^\d]{0,14}(\d{1,3})\s*%""", RegexOption.IGNORE_CASE),
            Regex("""(\d{1,3})\s*%\s*(?:battery|charge|left|remaining|power)""", RegexOption.IGNORE_CASE),
            Regex("""(?:🔋|⚡)\s*(\d{1,3})\s*%"""),
            Regex("""\b(\d{1,3})\s*%"""),
        )

        fun isSupportedCompanionPackage(pkg: String): Boolean {
            if (pkg == "com.android.systemui" || pkg.startsWith("com.aistudio.voltlink")) return false
            return COMPANION_KEYWORDS.any { pkg.contains(it) }
        }

        fun extractBatteryPercentage(text: String): Int? {
            if (text.isBlank()) return null
            // Avoid matching step goals or unrelated percentages unless battery keywords or standalone ongoing status exist
            val hasBatteryHint = text.contains("battery", ignoreCase = true) ||
                text.contains("charge", ignoreCase = true) ||
                text.contains("remaining", ignoreCase = true) ||
                text.contains("left", ignoreCase = true) ||
                text.contains("power", ignoreCase = true) ||
                text.contains("batt", ignoreCase = true) ||
                text.contains("🔋") ||
                text.contains("⚡") ||
                text.contains("connected", ignoreCase = true)

            if (!hasBatteryHint) return null

            for ((index, regex) in BATTERY_PATTERNS.withIndex()) {
                // Only fall back to bare `\d+%` when a battery/connected keyword is present
                if (index == BATTERY_PATTERNS.lastIndex && !hasBatteryHint) continue
                val match = regex.find(text) ?: continue
                val value = match.groupValues.getOrNull(1)?.toIntOrNull() ?: continue
                if (value in 0..100) return value
            }
            return null
        }

        private fun inferWatchName(pkg: String, title: String): String {
            val cleanTitle = title
                .replace(Regex("""\d{1,3}\s*%.*"""), "")
                .replace(Regex("""connected|disconnected|battery|status""", RegexOption.IGNORE_CASE), "")
                .trim(' ', '-', '·', ':', '|')
            if (cleanTitle.length in 3..28 && !cleanTitle.contains("app", ignoreCase = true)) {
                return cleanTitle
            }
            return when {
                pkg.contains("titan") -> "Titan Smartwatch"
                pkg.contains("fastrack") || pkg.contains("reflex") -> "Fastrack Watch"
                pkg.contains("noise") -> "Noise Smartwatch"
                pkg.contains("boat") || pkg.contains("crest") -> "boAt Watch"
                pkg.contains("zepp") || pkg.contains("amazfit") -> "Amazfit Watch"
                pkg.contains("garmin") -> "Garmin Watch"
                pkg.contains("fitbit") -> "Fitbit Watch"
                pkg.contains("fireboltt") -> "Fire-Boltt Watch"
                else -> "Smartwatch"
            }
        }

        private fun friendlyAppName(pkg: String): String {
            return when {
                pkg.contains("titan") -> "Titan App"
                pkg.contains("fastrack") || pkg.contains("reflex") -> "Fastrack App"
                pkg.contains("noise") -> "NoiseFit"
                pkg.contains("boat") -> "boAt Crest"
                pkg.contains("zepp") || pkg.contains("amazfit") -> "Zepp"
                pkg.contains("garmin") -> "Garmin"
                pkg.contains("fitbit") -> "Fitbit"
                else -> "Watch App"
            }
        }

        fun isNotificationAccessEnabled(context: Context): Boolean {
            return try {
                val flat = Settings.Secure.getString(
                    context.contentResolver,
                    "enabled_notification_listeners",
                ) ?: return false
                val target = ComponentName(context, WatchNotificationListener::class.java).flattenToString()
                flat.split(":").any { it.equals(target, ignoreCase = true) || it.contains(context.packageName) }
            } catch (_: Exception) {
                false
            }
        }

        fun openNotificationAccessSettings(context: Context) {
            try {
                val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(intent)
            } catch (_: Exception) {
            }
        }
    }
}

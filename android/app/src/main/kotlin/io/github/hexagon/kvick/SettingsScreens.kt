package io.github.hexagon.kvick

import android.content.Intent
import android.provider.Settings
import androidx.core.net.toUri

/**
 * Android's screens for the pages in core's SettingsPages. Each page lists intents to try in order: phones differ,
 * and some screens (hotspot, do not disturb) have no public action, so a broader page follows as a fallback.
 */
object SettingsScreens {
    private val actions: Map<String, List<String>> = mapOf(
        "wifi" to listOf(Settings.ACTION_WIFI_SETTINGS),
        "hotspot" to listOf("android.settings.TETHER_SETTINGS", Settings.ACTION_WIRELESS_SETTINGS),
        "bluetooth" to listOf(Settings.ACTION_BLUETOOTH_SETTINGS),
        "network" to listOf(Settings.ACTION_WIRELESS_SETTINGS),
        "airplane" to listOf(Settings.ACTION_AIRPLANE_MODE_SETTINGS),
        "nfc" to listOf(Settings.ACTION_NFC_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS),
        "display" to listOf(Settings.ACTION_DISPLAY_SETTINGS),
        "nightlight" to listOf(Settings.ACTION_NIGHT_DISPLAY_SETTINGS, Settings.ACTION_DISPLAY_SETTINGS),
        "sound" to listOf(Settings.ACTION_SOUND_SETTINGS),
        "dnd" to listOf("android.settings.ZEN_MODE_SETTINGS", Settings.ACTION_SOUND_SETTINGS),
        "notifications" to listOf("android.settings.NOTIFICATION_SETTINGS"),
        "battery" to listOf(Intent.ACTION_POWER_USAGE_SUMMARY, Settings.ACTION_BATTERY_SAVER_SETTINGS),
        "location" to listOf(Settings.ACTION_LOCATION_SOURCE_SETTINGS),
        "apps" to listOf(Settings.ACTION_APPLICATION_SETTINGS),
        "defaults" to listOf(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
        "storage" to listOf(Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
        "security" to listOf(Settings.ACTION_SECURITY_SETTINGS),
        "privacy" to listOf(Settings.ACTION_PRIVACY_SETTINGS),
        "accounts" to listOf(Settings.ACTION_SYNC_SETTINGS),
        "accessibility" to listOf(Settings.ACTION_ACCESSIBILITY_SETTINGS),
        "language" to listOf(Settings.ACTION_LOCALE_SETTINGS),
        "keyboard" to listOf(Settings.ACTION_INPUT_METHOD_SETTINGS),
        "date" to listOf(Settings.ACTION_DATE_SETTINGS),
        "vpn" to listOf(Settings.ACTION_VPN_SETTINGS),
        "cast" to listOf(Settings.ACTION_CAST_SETTINGS),
        "developer" to listOf(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
        "update" to listOf("android.settings.SYSTEM_UPDATE_SETTINGS", Settings.ACTION_DEVICE_INFO_SETTINGS),
        "about" to listOf(Settings.ACTION_DEVICE_INFO_SETTINGS),
    )

    /** The intents to try for [page], best first; the main settings last. */
    fun intents(page: String): List<Intent> {
        if (page.startsWith("app:")) {
            return listOf(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${page.removePrefix("app:")}".toUri()),
                Intent(Settings.ACTION_SETTINGS),
            )
        }
        return (actions[page].orEmpty() + Settings.ACTION_SETTINGS).distinct().map { Intent(it) }
    }
}

package io.github.hexagon.kvick.core

/**
 * The pages of the device's settings that `s` can open (`s hotspot`, `s bt`), by platform-neutral ids. Each app
 * maps an id to its platform's screen (Android: Settings.ACTION_…; later Windows: ms-settings:). `""` is the main
 * settings, and `app:<id>` an installed app's info page.
 */
object SettingsPages {
    data class Page(val id: String, val title: String, val names: List<String>)

    const val MAIN = ""
    const val APP = "app:"

    val all = listOf(
        Page("wifi", "Wi-Fi", listOf("wifi", "wi-fi", "wlan", "internet")),
        Page("hotspot", "Hotspot and tethering", listOf("hotspot", "tethering", "tether", "surfzon")),
        Page("bluetooth", "Bluetooth", listOf("bluetooth", "bt")),
        Page("network", "Network and mobile data", listOf("network", "mobile", "data", "sim", "nätverk", "mobildata")),
        Page("airplane", "Airplane mode", listOf("airplane", "flight", "flygplansläge")),
        Page("nfc", "NFC and payments", listOf("nfc", "contactless", "payments")),
        Page("display", "Display", listOf("display", "screen", "brightness", "dark mode", "skärm", "ljusstyrka")),
        Page("nightlight", "Night light", listOf("night light", "nightlight", "blue light", "nattljus")),
        Page("sound", "Sound and vibration", listOf("sound", "volume", "ringtone", "vibration", "ljud")),
        Page("dnd", "Do not disturb", listOf("dnd", "do not disturb", "focus", "stör ej")),
        Page("notifications", "Notifications", listOf("notifications", "aviseringar", "notiser")),
        Page("battery", "Battery", listOf("battery", "power", "batteri")),
        Page("location", "Location", listOf("location", "gps", "plats")),
        Page("apps", "Apps", listOf("apps", "applications", "appar")),
        Page("defaults", "Default apps", listOf("default apps", "defaults", "assistant", "browser", "standardappar")),
        Page("storage", "Storage", listOf("storage", "space", "lagring")),
        Page("security", "Security and screen lock", listOf("security", "lock", "screen lock", "fingerprint", "säkerhet")),
        Page("privacy", "Privacy and permissions", listOf("privacy", "permissions", "integritet", "behörigheter")),
        Page("accounts", "Accounts", listOf("accounts", "sync", "konton")),
        Page("accessibility", "Accessibility", listOf("accessibility", "tillgänglighet")),
        Page("language", "Languages", listOf("language", "languages", "locale", "språk")),
        Page("keyboard", "Keyboard", listOf("keyboard", "input", "tangentbord")),
        Page("date", "Date and time", listOf("date", "time", "timezone", "datum", "tid")),
        Page("vpn", "VPN", listOf("vpn")),
        Page("cast", "Cast", listOf("cast", "screen cast", "casta")),
        Page("developer", "Developer options", listOf("developer", "dev", "adb", "usb debugging", "utvecklaralternativ")),
        Page("update", "System update", listOf("update", "system update", "uppdatering")),
        Page("about", "About phone", listOf("about", "phone", "version", "om telefonen")),
    )

    /** Pages whose names start with the words, best first, with a score from 0 to 1. */
    fun match(words: List<String>): List<Pair<Page, Double>> = all
        .map { p -> p to p.names.maxOf { Fuzzy.score(words, it) } }
        .filter { it.second > 0 }
        .sortedByDescending { it.second }
}

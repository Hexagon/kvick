package io.github.hexagon.kvick.core

import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsTest {
    private val pack = RuleSet.parse(
        """
        [[rule]]
        trigger = "s"
        action = "settings"

        [[rule]]
        trigger = "s"
        args = "page..."
        action = "settings"
        """.trimIndent(),
    )
    private val apps = listOf(InstalledApp("JuiceSSH", "com.sonelli.juicessh"), InstalledApp("Hotspot Shield", "hss.x"))
    private val k = Kvick(RuleSet(listOf(pack)), apps = { apps })

    @Test fun pages() {
        assertEquals(Target.Settings(""), k.top("s", 0)?.target)
        assertEquals(Target.Settings("hotspot"), k.top("s hotspot", 0)?.target)
        assertEquals(Target.Settings("bluetooth"), k.top("s bt", 0)?.target)
        assertEquals(Target.Settings("dnd"), k.top("s do not", 0)?.target)
        assertEquals(Target.Settings("wifi"), k.top("s wlan", 0)?.target)
    }

    @Test fun appInfoAndUnknown() {
        assertEquals(Target.Settings("app:com.sonelli.juicessh"), k.top("s juicessh", 0)?.target)
        assertEquals(Target.Settings(""), k.top("s qqq", 0)?.target)
    }
}

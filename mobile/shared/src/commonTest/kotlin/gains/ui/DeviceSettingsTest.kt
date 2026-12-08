package gains.ui

import gains.core.KeyValueStore
import kotlin.test.*

class DeviceSettingsTest {
    private val files = mutableMapOf<String, String>()
    private val store = object : KeyValueStore {
        override fun read(key: String) = files[key]
        override fun write(key: String, value: String) { files[key] = value }
    }
    private val settings = DeviceSettings(store)

    @Test fun changingThePresetPreservesARunningDeadlineAcrossLaunch() {
        assertEquals(RestTimer(), settings.timer())
        val started = settings.updateTimer { it.startAt(10_000, 90) }
        assertEquals(100_000L, started.deadline)
        settings.updateTimer { it.copy(durationSeconds = 120) }
        val reopened = DeviceSettings(store)
        assertEquals(RestTimer(durationSeconds = 120, deadline = 100_000), reopened.timer())
        assertEquals("−0:01", formatTimer(reopened.timer().deadline!! - 100_001))
        assertEquals("0:00", formatTimer(0))
        assertEquals("1:30", formatTimer(90_000))
        assertEquals(220_000, reopened.timer().startAt(100_000).deadline)
    }

    @Test fun badOrUnverifiedSettingsNeverResetOtherFiles() {
        settings.updatePreferences("qty", 5.0)
        files["rest-timer-v1"] = "{}"
        assertFails { settings.updateTimer { it.startAt(123) } }
        assertEquals("{}", files["rest-timer-v1"])
        assertEquals("qty", settings.preferences().unit)
        settings.saveTimer(RestTimer())
        assertEquals(5.0, settings.preferences().weightStep)
        val ignoredWrite = DeviceSettings(object : KeyValueStore {
            override fun read(key: String): String? = null
            override fun write(key: String, value: String) = Unit
        })
        assertFails { ignoredWrite.updatePreferences("lb") }
    }
}

package gains.ui

import gains.core.KeyValueStore
import kotlin.time.Clock
import kotlinx.serialization.Required
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class Preferences(@Required val version: Int = 1, @Required val unit: String = "kg", @Required val weightStep: Double = 2.5)

@Serializable
internal data class RestTimer(@Required val version: Int = 1, @Required val durationSeconds: Int = 90, @Required val deadline: Long? = null)

internal class DeviceSettings(private val store: KeyValueStore) {
    private val format = Json { encodeDefaults = true }
    private val preferencesKey = "preferences-v1"
    private val timerKey = "rest-timer-v1"

    fun preferences(): Preferences = store.read(preferencesKey)?.let { raw ->
        val value = format.decodeFromString<Preferences>(raw)
        require(value.version == 1 && value.unit in listOf("kg", "lb", "qty") &&
            value.weightStep in listOf(1.0, 2.5, 5.0)) { "Saved preferences are unreadable." }
        value
    } ?: Preferences()

    fun updatePreferences(unit: String? = null, step: Double? = null): Preferences {
        val old = preferences()
        val next = old.copy(unit = unit ?: old.unit, weightStep = step ?: old.weightStep)
        require(next.unit in listOf("kg", "lb", "qty") && next.weightStep in listOf(1.0, 2.5, 5.0))
        write(preferencesKey, format.encodeToString(next))
        return next
    }

    fun timer(): RestTimer = store.read(timerKey)?.let { raw ->
        val value = format.decodeFromString<RestTimer>(raw)
        require(value.version == 1 && value.durationSeconds > 0 && (value.deadline ?: 0) >= 0) {
            "Saved timer is unreadable."
        }
        value
    } ?: RestTimer()

    fun updateTimer(change: (RestTimer) -> RestTimer): RestTimer = saveTimer(change(timer()))

    fun saveTimer(value: RestTimer): RestTimer {
        require(value.durationSeconds > 0 && (value.deadline ?: 0) >= 0)
        write(timerKey, format.encodeToString(value))
        return value
    }

    private fun write(key: String, raw: String) {
        store.write(key, raw)
        check(store.read(key) == raw) { "Could not verify this change. Reload to check what was saved." }
    }
}

internal fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()

internal fun formatTimer(ms: Long): String {
    val seconds = kotlin.math.abs(ms / 1000) + if (ms % 1000 == 0L) 0 else 1
    val sign = if (ms < 0) "−" else ""
    return sign + (seconds / 60) + ":" + (seconds % 60).toString().padStart(2, '0')
}

internal fun RestTimer.startAt(now: Long, duration: Int = durationSeconds): RestTimer {
    require(duration > 0 && now <= Long.MAX_VALUE - duration * 1000L) { "Choose a shorter duration." }
    return copy(durationSeconds = duration, deadline = now + duration * 1000L)
}

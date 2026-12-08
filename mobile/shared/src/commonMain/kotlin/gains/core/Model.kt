@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package gains.core

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonObject
import kotlin.time.Clock
import kotlin.uuid.Uuid

interface KeyValueStore {
    /** Return null only when the key is absent. Propagate read and write errors. */
    fun read(key: String): String?
    fun write(key: String, value: String)
}

fun newId(): String = Uuid.random().toString()
fun today(): String = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.toString()
internal fun now(): String = Clock.System.now().toString()

fun isTrainingDate(value: String): Boolean =
    value.length == 10 && value.take(4).all { it in '0'..'9' } &&
        value.take(4) != "0000" && runCatching { LocalDate.parse(value).toString() == value }.getOrDefault(false)

// Preserve optional metadata and any additional properties carried by an older device.
data class Exercise(
    val id: String, val name: String, val tags: List<String> = emptyList(),
    val metadata: JsonObject? = null, val extra: JsonObject = JsonObject(emptyMap()),
)

data class SetGroup(
    val id: String, val sets: Double, val reps: Double, val weight: Double, val unit: String,
    val metadata: JsonObject? = null, val extra: JsonObject = JsonObject(emptyMap()),
)

data class TrainingEntry(
    val id: String, val exerciseId: String, val trainingDate: String, val groups: List<SetGroup>,
    val notes: String, val recordedAt: String?, val performedAt: String? = null, val workoutId: String? = null,
    val metadata: JsonObject? = null, val extra: JsonObject = JsonObject(emptyMap()),
)

data class Workout(
    val id: String, val trainingDate: String, val recordedAt: String?, val notes: String,
    val attendanceConfirmed: Boolean, val metadata: JsonObject? = null, val extra: JsonObject = JsonObject(emptyMap()),
)

data class TrainingDocument(
    val version: Int = 2, val revision: Long = 0, val exercises: List<Exercise> = emptyList(),
    val entries: List<TrainingEntry> = emptyList(), val workouts: List<Workout> = emptyList(),
    val metadata: JsonObject? = null, val extra: JsonObject = JsonObject(emptyMap()),
)

data class SavedFilters(val term: String = "", val tags: List<String> = emptyList())
data class LogState(val training: TrainingDocument = TrainingDocument(), val filters: SavedFilters = SavedFilters())

data class EntryDraft(
    val id: String, val exerciseName: String, val trainingDate: String, val groups: List<SetGroup>,
    val notes: String = "", val exerciseId: String? = null, val tags: List<String>? = null,
)

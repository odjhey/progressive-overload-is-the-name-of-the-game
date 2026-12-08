package gains.core

import kotlinx.datetime.*
import kotlinx.datetime.format.DateTimeComponents
import kotlinx.serialization.json.*
import kotlin.time.Instant

private val writtenDay = Regex("""^(\d{4}-\d\d-\d\d)(?:$|[Tt\s])""")
private val plainDecimal = Regex("""\d+(?:\.\d+)?""")
private val offsetWithoutColon = Regex("""([+-]\d\d)(\d\d)$""")
private val minutePrecision = Regex("""^(\d{4}-\d\d-\d\dT\d\d:\d\d)(Z|[+-]\d\d:\d\d)?$""")

// Original HTML datetime-local fields have no offset. Date-only JavaScript strings
// denote UTC midnight; a local datetime denotes the wall time in the selected zone.
internal fun sourceInstant(text: String, zone: TimeZone): Instant? {
    val source = text.trim()
    if (isTrainingDate(source)) return LocalDate.parse(source).atStartOfDayIn(TimeZone.UTC)
    if (source.length > 10 && source[10] in " Tt" && isTrainingDate(source.take(10))) {
        var iso = source.take(10) + "T" + source.drop(11)
        iso = offsetWithoutColon.replace(iso, "$1:$2")
        minutePrecision.matchEntire(iso)?.let { iso = it.groupValues[1] + ":00" + it.groupValues[2] }
        return runCatching { Instant.parse(iso) }.getOrNull()
            ?: runCatching { LocalDateTime.parse(iso).toInstant(zone) }.getOrNull()
    }
    return runCatching { Instant.parse(source, DateTimeComponents.Formats.RFC_1123) }.getOrNull()
}

internal fun validateTimestamp(value: String?) {
    require(value == null || sourceInstant(value, TimeZone.UTC) != null) { "Unrecognized timestamp “${value?.take(80)}”." }
}

private fun JsonObject.legacyNumber(key: String, rowNumber: Int): Double {
    val value = required(key) as? JsonPrimitive ?: error("Workout $rowNumber has an invalid $key.")
    val parsed = if (value.isString) value.content.trim().takeIf { plainDecimal.matches(it) }?.toDoubleOrNull()
        else value.doubleOrNull
    return parsed?.takeIf { it.isFinite() } ?: error("Workout $rowNumber has an invalid $key.")
}

/** A null category means explicitly absent on the original phone. Conversion never writes storage. */
fun convertLegacy(
    workouts: String?, tags: String?, filters: String?, writtenDates: Boolean,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): String {
    require(workouts != null || tags != null || filters != null) { "Choose at least one original JSON file." }
    val oldWorkouts = workouts?.let { parseObject(it, "Original workouts") }
    val oldTags = tags?.let { parseObject(it, "Original tags") }
    val oldFilters = filters?.let { parseObject(it, "Original filters") }
    val savedFilters = oldFilters?.let(::filtersFrom) ?: SavedFilters()
    val byName = linkedMapOf<String, Exercise>()
    fun exercise(name: String) = byName.getOrPut(name) { Exercise(newId(), name) }
    val entries = oldWorkouts?.array("lifts").orEmpty().mapIndexed { i, raw ->
        val row = raw.obj("Workout ${i + 1}")
        val source = row.string("date")
        val instant = sourceInstant(source, timeZone) ?: error("Workout ${i + 1} has an invalid date “$source”.")
        val date = if (writtenDates) {
            writtenDay.find(source)?.groupValues?.get(1)?.takeIf(::isTrainingDate)
                ?: error("Workout ${i + 1} has no written YYYY-MM-DD date. Review the local-date option.")
        } else instant.toLocalDateTime(timeZone).date.toString()
        val group = SetGroup(newId(), row.legacyNumber("set", i + 1), row.legacyNumber("rep", i + 1),
            row.legacyNumber("weight", i + 1), row.string("uom"))
        TrainingEntry(newId(), exercise(row.string("name")).id, date, listOf(group),
            row["comment"]?.takeUnless { it == JsonNull }?.text("Workout comment") ?: "",
            recordedAt = null, performedAt = source, metadata = buildJsonObject {
                putJsonObject("legacy") {
                    put("index", i)
                    put("sourceDate", source)
                    put("row", row)
                }
            })
    }
    oldTags?.array("tags").orEmpty().forEachIndexed { i, raw ->
        val row = raw.obj("Tag ${i + 1}")
        val target = exercise(row.string("liftName"))
        val tag = row.string("name")
        if (tag !in target.tags) byName[target.name] = target.copy(tags = target.tags + tag)
    }
    val metadata = buildJsonObject {
        putJsonObject("legacy") {
            put("datePolicy", if (writtenDates) "written" else "local")
            putJsonObject("snapshot") {
                putJsonArray("keys") {
                    if (oldWorkouts != null) add("ZLDKSJF")
                    if (oldTags != null) add("TAGSlksajdf")
                    if (oldFilters != null) add("PersistendFilterakj")
                }
                put("workouts", oldWorkouts ?: JsonNull)
                put("tags", oldTags ?: JsonNull)
                put("filters", oldFilters ?: JsonNull)
            }
        }
    }
    val doc = TrainingDocument(exercises = byName.values.toList(), entries = entries, metadata = metadata)
    return backupJson(LogState(doc, savedFilters)).toString()
}

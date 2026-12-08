package gains.core

import kotlinx.serialization.json.*

private typealias ObjectWriter = JsonObjectBuilder

internal fun JsonElement.obj(label: String): JsonObject =
    this as? JsonObject ?: error("$label must be a JSON object.")

internal fun JsonObject.required(key: String): JsonElement = get(key) ?: error("Missing field “$key”.")
internal fun JsonElement.text(label: String): String =
    (this as? JsonPrimitive)?.takeIf { it.isString }?.content ?: error("$label must be text.")

internal fun JsonObject.string(key: String) = required(key).text(key)
internal fun JsonObject.array(key: String): JsonArray =
    required(key) as? JsonArray ?: error("$key must be a list.")

internal fun JsonObject.number(key: String): Double {
    val p = required(key) as? JsonPrimitive
    return p?.takeUnless { it.isString }?.doubleOrNull?.takeIf { it.isFinite() }
        ?: error("$key must be a finite number.")
}

private fun JsonObject.strings(key: String) = array(key).map { it.text(key) }
private fun JsonObject.optionalString(key: String) = get(key)?.text(key)
private fun JsonObject.recordedAt(): String? = required("recordedAt").takeUnless { it == JsonNull }?.text("recordedAt")
private fun JsonObject.metadata() = get("metadata")?.obj("metadata")
private fun JsonObject.other(vararg known: String): JsonObject = JsonObject(this - known.toSet() - "metadata")

internal fun filtersFrom(value: JsonElement): SavedFilters {
    val obj = value.obj("Saved filters")
    return SavedFilters(obj.string("term"), obj.strings("tags"))
}

private fun strings(values: List<String>) = JsonArray(values.map(::JsonPrimitive))
internal fun filtersJson(value: SavedFilters) = buildJsonObject {
    put("term", value.term)
    put("tags", strings(value.tags))
}

internal fun trainingFrom(value: JsonElement): TrainingDocument {
    val obj = value.obj("Training document")
    require(obj.number("version") == 2.0) { "Expected training document version 2." }
    val revision = obj.number("revision")
    require(revision >= 0 && revision <= MAX_REVISION.toDouble() && revision == revision.toLong().toDouble()) {
        "Training revision must be a nonnegative safe integer."
    }
    val exercises = obj.array("exercises").map { element ->
        val x = element.obj("Exercise")
        Exercise(x.string("id"), x.string("name"), x.strings("tags"), x.metadata(), x.other("id", "name", "tags"))
    }
    val workouts = obj.array("workouts").map { element ->
        val x = element.obj("Workout")
        val flag = (x.required("attendanceConfirmed") as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
            ?: error("Attendance confirmation must be a boolean.")
        Workout(x.string("id"), x.string("trainingDate"), x.recordedAt(), x.string("notes"), flag, x.metadata(),
            x.other("id", "trainingDate", "recordedAt", "notes", "attendanceConfirmed"))
    }
    val entries = obj.array("entries").map { element ->
        val x = element.obj("Entry")
        val groups = x.array("groups").map { raw ->
            val g = raw.obj("Set group")
            SetGroup(g.string("id"), g.number("sets"), g.number("reps"), g.number("weight"), g.string("unit"),
                g.metadata(), g.other("id", "sets", "reps", "weight", "unit"))
        }
        TrainingEntry(x.string("id"), x.string("exerciseId"), x.string("trainingDate"), groups, x.string("notes"),
            x.recordedAt(), x.optionalString("performedAt"), x.optionalString("workoutId"), x.metadata(),
            x.other("id", "exerciseId", "trainingDate", "groups", "notes", "recordedAt", "performedAt", "workoutId"))
    }
    return TrainingDocument(2, revision.toLong(), exercises, entries, workouts, obj.metadata(),
        obj.other("version", "revision", "exercises", "workouts", "entries")).validated()
}

private fun ObjectWriter.extensions(extra: JsonObject, metadata: JsonObject?) {
    extra.forEach { (key, value) -> put(key, value) }
    if (metadata != null) put("metadata", metadata)
}

internal fun trainingJson(doc: TrainingDocument) = buildJsonObject {
    extensions(doc.extra, doc.metadata)
    put("version", doc.version)
    put("revision", doc.revision)
    putJsonArray("exercises") {
        for (x in doc.exercises) addJsonObject {
            extensions(x.extra, x.metadata)
            put("id", x.id)
            put("name", x.name)
            put("tags", strings(x.tags))
        }
    }
    putJsonArray("workouts") {
        for (x in doc.workouts) addJsonObject {
            extensions(x.extra, x.metadata)
            put("id", x.id)
            put("trainingDate", x.trainingDate)
            put("recordedAt", JsonPrimitive(x.recordedAt))
            put("notes", x.notes)
            put("attendanceConfirmed", x.attendanceConfirmed)
        }
    }
    putJsonArray("entries") {
        for (x in doc.entries) addJsonObject {
            extensions(x.extra, x.metadata)
            put("id", x.id)
            put("exerciseId", x.exerciseId)
            put("trainingDate", x.trainingDate)
            put("recordedAt", JsonPrimitive(x.recordedAt))
            if (x.performedAt != null) put("performedAt", x.performedAt)
            if (x.workoutId != null) put("workoutId", x.workoutId)
            put("notes", x.notes)
            putJsonArray("groups") {
                for (g in x.groups) addJsonObject {
                    extensions(g.extra, g.metadata)
                    put("id", g.id)
                    put("sets", g.sets)
                    put("reps", g.reps)
                    put("weight", g.weight)
                    put("unit", g.unit)
                }
            }
        }
    }
}

internal const val MAX_REVISION = 9_007_199_254_740_991L

internal fun TrainingDocument.validated(): TrainingDocument {
    require(version == 2 && revision in 0..MAX_REVISION) { "Invalid training document version or revision." }
    val identities = mutableSetOf<String>()
    fun identity(id: String) = require(id.isNotEmpty() && identities.add(id)) { "A record ID is empty or duplicated." }
    val names = mutableSetOf<String>()
    exercises.forEach {
        identity(it.id)
        require(names.add(it.name)) { "Exercise names must be exact and unique." }
        require(it.tags.distinct().size == it.tags.size) { "Exercise tags must be unique." }
    }
    val exerciseIds = exercises.mapTo(mutableSetOf()) { it.id }
    val workoutDates = workouts.associate { it.id to it.trainingDate }
    workouts.forEach {
        identity(it.id)
        require(isTrainingDate(it.trainingDate)) { "A workout has an invalid calendar date." }
        validateTimestamp(it.recordedAt)
    }
    entries.forEach { entry ->
        identity(entry.id)
        require(entry.exerciseId in exerciseIds) { "An entry references a missing exercise." }
        require(isTrainingDate(entry.trainingDate)) { "An entry has an invalid calendar date." }
        require(entry.workoutId == null || workoutDates[entry.workoutId] == entry.trainingDate) {
            "An entry references a missing workout or one on a different date."
        }
        validateTimestamp(entry.recordedAt)
        validateTimestamp(entry.performedAt)
        require(entry.groups.isNotEmpty()) { "An entry needs at least one set group." }
        entry.groups.forEach {
            identity(it.id)
            require(it.sets.isFinite() && it.reps.isFinite() && it.weight.isFinite()) { "Set group values must be finite." }
        }
    }
    return this
}

internal fun backupJson(state: LogState) = buildJsonObject {
    put("format", "progressive-overload")
    put("version", 2)
    put("exportedAt", now())
    put("training", trainingJson(state.training.validated()))
    put("filters", filtersJson(state.filters))
}

internal fun readBackup(obj: JsonObject): LogState {
    require(obj.string("format") == "progressive-overload" && obj.number("version") == 2.0) {
        "Choose a complete Progressive Overload version 2 JSON backup."
    }
    validateTimestamp(obj.string("exportedAt"))
    return LogState(trainingFrom(obj.required("training")), filtersFrom(obj.required("filters")))
}

// The JSON tree parser accepts arbitrary unquoted tokens, including inside
// unknown metadata. Such a tree would serialize into a file the web app cannot read.
private val jsonNumber = Regex("""-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?""")
private fun JsonElement.validateLiterals() {
    when (this) {
        is JsonObject -> values.forEach { it.validateLiterals() }
        is JsonArray -> forEach { it.validateLiterals() }
        is JsonPrimitive -> require(isString || this == JsonNull || content == "true" ||
            content == "false" || jsonNumber.matches(content)) { "Invalid JSON literal." }
    }
}

// The tree also loses the distinction between escaped and literal controls in
// quoted text. Check the original bytes' decoded characters before parsing.
private fun validateControlCharacters(raw: String) {
    var quoted = false
    var escaped = false
    for (ch in raw) {
        require(ch >= ' ' || !quoted && (ch == '\t' || ch == '\r' || ch == '\n')) {
            "Control characters in JSON strings must be escaped."
        }
        if (escaped) escaped = false
        else if (quoted && ch == '\\') escaped = true
        else if (ch == '"') quoted = !quoted
    }
}

internal fun parseObject(raw: String, label: String): JsonObject = try {
    validateControlCharacters(raw)
    Json.parseToJsonElement(raw).obj(label).also { it.validateLiterals() }
} catch (e: IllegalArgumentException) {
    throw IllegalArgumentException("$label contains invalid or incomplete JSON.", e)
}

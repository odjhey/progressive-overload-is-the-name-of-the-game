package gains.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class RestorePreview internal constructor(val base: LogState, val training: TrainingDocument, val filters: SavedFilters)
class MergePreview internal constructor(val base: LogState, val training: TrainingDocument, val summary: MergeSummary)

/**
 * UI callers serialize operations on the main thread. The store replaces one file atomically
 * so a restore can commit training and filters together. Timer and preferences use separate keys.
 */
class TrainingRepository(private val store: KeyValueStore) {
    companion object {
        const val KEY = "training-v2"
    }

    fun raw(): String? = store.read(KEY)

    fun load(): LogState {
        val raw = raw() ?: return LogState()
        try {
            val obj = parseObject(raw, "Stored log")
            require(obj.number("storageVersion") == 1.0) { "Unknown on-device log version." }
            return LogState(trainingFrom(obj.required("training")), filtersFrom(obj.required("filters")))
        } catch (e: Exception) {
            throw IllegalStateException("The saved log could not be read. Keep a raw copy in Settings. ${e.message}", e)
        }
    }

    private fun write(current: LogState, next: LogState): LogState {
        if (current == next) return current
        val training = if (next.training == current.training) current.training else {
            require(current.training.revision < MAX_REVISION) { "Training revision is exhausted." }
            next.training.copy(revision = current.training.revision + 1).validated()
        }
        val result = next.copy(training = training)
        val text = buildJsonObject {
            put("storageVersion", 1)
            put("training", trainingJson(training))
            put("filters", filtersJson(next.filters))
        }.toString()
        try {
            store.write(KEY, text)
            check(load() == result) { "The stored content differs from the requested log." }
        } catch (e: Exception) {
            throw IllegalStateException("Save could not be verified. Keep your draft and retry or reload. ${e.message}", e)
        }
        return result
    }

    private fun checkView(matches: Boolean) {
        check(matches) { "The saved log changed. Reload and review it before saving." }
    }

    fun saveEntry(base: LogState, draft: EntryDraft, edit: Boolean = false): LogState {
        require(draft.exerciseName.isNotBlank()) { "Enter an exercise name." }
        val current = load()
        val doc = current.training
        val existing = doc.entries.find { it.id == draft.id }
        val selectedExercise = draft.exerciseId?.let { id ->
            doc.exercises.find { it.id == id } ?: error("The selected exercise no longer exists.")
        }
        // Historical names can differ only in whitespace or case. An explicitly
        // selected exercise keeps its stable ID even when the editor has trimmed the label.
        val target = selectedExercise?.takeIf { it.name.trim().equals(draft.exerciseName.trim(), ignoreCase = true) }
            ?: doc.exercises.find { it.name == draft.exerciseName }
            ?: run {
                val matches = doc.exercises.filter { it.name.trim().equals(draft.exerciseName.trim(), ignoreCase = true) }
                require(matches.size <= 1) { "Choose the exact exercise name. Several saved names match." }
                matches.firstOrNull() ?: Exercise(newId(), draft.exerciseName.trim())
            }
        val exercise = if (draft.tags == null) target else target.copy(tags = draft.tags)
        val requested = TrainingEntry(
            id = draft.id, exerciseId = exercise.id, trainingDate = draft.trainingDate, notes = draft.notes,
            // Imported entries may deliberately have an unknown creation time.
            recordedAt = if (existing != null) existing.recordedAt else now(),
            groups = draft.groups.map { group ->
                val old = if (edit) existing?.groups?.find { it.id == group.id } else null
                if (old == null) group else group.copy(metadata = group.metadata ?: old.metadata,
                    extra = JsonObject(old.extra + group.extra))
            },
            performedAt = if (edit) existing?.performedAt else null,
            workoutId = existing?.workoutId?.takeIf { edit && existing.trainingDate == draft.trainingDate },
            metadata = if (edit) existing?.metadata else null,
            extra = if (edit && existing != null) existing.extra else JsonObject(emptyMap()),
        )
        // An accepted write whose verification read failed can be acknowledged without writing again.
        if (existing == requested && target == exercise) return current
        checkView(doc == base.training)
        if (edit) require(existing != null) { "The entry being edited no longer exists." }
        else require(existing == null) { "This ID already belongs to different saved work. Keep your draft." }
        val exercises = if (doc.exercises.none { it.id == exercise.id }) doc.exercises + exercise
            else doc.exercises.map { if (it.id == exercise.id) exercise else it }
        val entries = if (existing == null) doc.entries + requested
            else doc.entries.map { if (it.id == draft.id) requested else it }
        return write(current, current.copy(training = doc.copy(exercises = exercises, entries = entries)))
    }

    fun deleteEntry(base: LogState, id: String): LogState {
        val current = load()
        checkView(current.training == base.training)
        require(current.training.entries.any { it.id == id }) { "The entry no longer exists." }
        return write(current, current.copy(training = current.training.copy(entries = current.training.entries.filter { it.id != id })))
    }

    fun organizeExercise(base: LogState, id: String, name: String, tags: List<String>): LogState {
        require(name.isNotBlank()) { "Enter an exercise name." }
        val current = load()
        val doc = current.training
        val old = doc.exercises.find { it.id == id } ?: error("The exercise no longer exists.")
        val replacement = old.copy(name = name, tags = tags)
        if (old == replacement) return current
        checkView(doc == base.training)
        if (name != old.name) require(doc.exercises.none { it.id != id && it.name.trim().equals(name.trim(), ignoreCase = true) }) {
            "An exercise with that name already exists."
        }
        return write(current, current.copy(training = doc.copy(exercises = doc.exercises.map { if (it.id == id) replacement else it })))
    }

    fun setAttendance(base: LogState, date: String, confirmed: Boolean): LogState {
        require(isTrainingDate(date)) { "Choose a real training date." }
        val current = load()
        val doc = current.training
        val onDate = doc.workouts.filter { it.trainingDate == date }
        if (onDate.any { it.attendanceConfirmed } == confirmed) return current
        checkView(doc == base.training)
        val workouts = if (confirmed) {
            val reuse = onDate.firstOrNull()
            if (reuse == null) doc.workouts + Workout(newId(), date, now(), "", true)
            else doc.workouts.map { if (it.id == reuse.id) it.copy(attendanceConfirmed = true) else it }
        } else {
            val referenced = doc.entries.mapNotNullTo(mutableSetOf()) { it.workoutId }
            doc.workouts.mapNotNull {
                when {
                    it.trainingDate != date || !it.attendanceConfirmed -> it
                    it.id in referenced || it.notes.isNotEmpty() || it.metadata != null || it.extra.isNotEmpty() ->
                        it.copy(attendanceConfirmed = false)
                    else -> null
                }
            }
        }
        return write(current, current.copy(training = doc.copy(workouts = workouts)))
    }

    fun setFilters(base: LogState, filters: SavedFilters): LogState {
        val current = load()
        if (current.filters == filters) return current
        checkView(current.filters == base.filters)
        return write(current, current.copy(filters = filters))
    }

    fun backup(base: LogState): String {
        checkView(load() == base)
        return backupJson(base).toString()
    }

    fun previewRestore(base: LogState, text: String): RestorePreview {
        val source = readBackup(parseObject(text, "Backup"))
        checkView(load() == base)
        return RestorePreview(base, source.training, source.filters)
    }

    fun restore(preview: RestorePreview): LogState {
        val current = load()
        checkView(current == preview.base)
        val training = preview.training.copy(revision = current.training.revision)
        return write(current, LogState(training, preview.filters))
    }

    fun transfer(base: LogState, ids: Set<String>): String {
        checkView(load().training == base.training)
        return transferJson(base.training, ids).toString()
    }

    fun previewMerge(base: LogState, text: String): MergePreview {
        val incoming = parseTransfer(text)
        checkView(load().training == base.training)
        val (doc, summary) = merged(base.training, incoming)
        return MergePreview(base, doc, summary)
    }

    fun merge(preview: MergePreview): LogState {
        val current = load()
        checkView(current.training == preview.base.training)
        return write(current, current.copy(training = preview.training))
    }
}

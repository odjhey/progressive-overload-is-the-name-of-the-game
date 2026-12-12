package gains.core

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class MergeSummary(
    val added: Int, val skipped: Int, val differing: Int,
    val newExercises: Int, val matchedExercises: Int, val workoutsAdded: Int,
)

internal fun transferJson(doc: TrainingDocument, ids: Set<String>) = buildJsonObject {
    val exercises = doc.exercises.filter { it.id in ids }
    require(exercises.isNotEmpty()) { "Choose at least one exercise." }
    val entries = doc.entries.filter { it.exerciseId in ids }
    val workoutIds = entries.mapNotNullTo(mutableSetOf()) { it.workoutId }
    val training = TrainingDocument(exercises = exercises, entries = entries, workouts = doc.workouts.filter { it.id in workoutIds })
    put("format", "progressive-overload-transfer")
    put("version", 1)
    put("exportedAt", now())
    put("training", trainingJson(training.validated()))
}

internal fun parseTransfer(text: String): TrainingDocument {
    val obj = parseObject(text, "Clipboard import")
    return when (obj.string("format")) {
        "progressive-overload" -> readBackup(obj).training
        "progressive-overload-transfer" -> {
            require(obj.number("version") == 1.0) { "Unsupported clipboard transfer version." }
            trainingFrom(obj.required("training"))
        }
        else -> error("Use a Progressive Overload transfer or a complete version 2 backup.")
    }
}

private fun TrainingEntry.work() = copy(
    id = "", exerciseId = "", workoutId = null, groups = groups.map { it.copy(id = "") },
)

internal fun merged(destination: TrainingDocument, source: TrainingDocument): Pair<TrainingDocument, MergeSummary> {
    val exercises = destination.exercises.toMutableList()
    val workouts = destination.workouts.toMutableList()
    val entries = destination.entries.toMutableList()
    val destinationEntries = entries.associateBy { it.id }
    val used = buildSet {
        exercises.forEach { add(it.id) }
        workouts.forEach { add(it.id) }
        entries.forEach { e -> add(e.id); e.groups.forEach { add(it.id) } }
    }.toMutableSet()

    // Reserve entry identities before remapping exercise/workout/group collisions.
    // A stable fallback makes re-pasting safe even when a different record type owns an entry's ID.
    val entryIds = mutableMapOf<String, String>()
    val sourceEntryIds = source.entries.mapTo(mutableSetOf()) { it.id }
    val pending = mutableListOf<TrainingEntry>()
    var differing = 0
    for (entry in source.entries) {
        var id = entry.id
        while (id in used && id !in destinationEntries || id != entry.id && id in sourceEntryIds) {
            id = "transfer-entry:$id"
        }
        val existing = destinationEntries[id]
        if (existing != null) {
            if (existing.work() != entry.work()) {
                // A fallback ID could belong to an unrelated real entry. There is no
                // provenance linking it to this source, so a silent skip would lose work.
                require(id == entry.id) {
                    "An incoming entry ID and its replacement ID both conflict with saved records. Keep both backups."
                }
                differing++
            }
        } else {
            used.add(id)
            entryIds[entry.id] = id
            pending.add(entry)
        }
    }
    fun claim(proposed: String): String {
        var id = proposed
        while (!used.add(id)) id = newId()
        return id
    }

    val exerciseIds = mutableMapOf<String, String>()
    val neededExercises = pending.mapTo(mutableSetOf()) { it.exerciseId }
    val sourceExercisesWithEntries = source.entries.mapTo(mutableSetOf()) { it.exerciseId }
    // Match against the exercises that were on this device before the import.
    // Newly added records may have deliberately distinct names such as "Press" and "PRESS".
    val existingById = destination.exercises.indices.associateBy { exercises[it].id }
    val existingByName = destination.exercises.indices.associateBy { exercises[it].name }
    val existingByNormalizedName = destination.exercises.indices.groupBy { exercises[it].name.trim().lowercase() }
    val incomingByNormalizedName = source.exercises.groupBy { it.name.trim().lowercase() }
    var matched = 0
    for (exercise in source.exercises) {
        val key = exercise.name.trim().lowercase()
        val index = existingById[exercise.id] ?: existingByName[exercise.name] ?:
            existingByNormalizedName[key]?.singleOrNull()?.takeIf { incomingByNormalizedName[key]?.size == 1 }
        if (index != null) {
            val target = exercises[index]
            exerciseIds[exercise.id] = target.id
            exercises[index] = target.copy(tags = (target.tags + exercise.tags).distinct())
            matched++
        } else if (exercise.id in neededExercises || exercise.id !in sourceExercisesWithEntries) {
            val id = claim(exercise.id)
            exerciseIds[exercise.id] = id
            exercises.add(exercise.copy(id = id))
        }
    }

    val workoutIds = mutableMapOf<String, String>()
    val neededWorkouts = pending.mapNotNullTo(mutableSetOf()) { it.workoutId }
    for (workout in source.workouts) {
        if (workout.id !in neededWorkouts) continue
        val existing = workouts.find { it.id == workout.id && it.trainingDate == workout.trainingDate }
        if (existing != null) workoutIds[workout.id] = existing.id
        else {
            val id = claim(workout.id)
            workoutIds[workout.id] = id
            workouts.add(workout.copy(id = id))
        }
    }
    for (entry in pending) {
        entries.add(entry.copy(
            id = entryIds.getValue(entry.id), exerciseId = exerciseIds.getValue(entry.exerciseId),
            workoutId = entry.workoutId?.let { workoutIds.getValue(it) },
            groups = entry.groups.map { it.copy(id = claim(it.id)) },
        ))
    }
    val document = destination.copy(exercises = exercises, workouts = workouts, entries = entries).validated()
    val summary = MergeSummary(pending.size, source.entries.size - pending.size, differing,
        exercises.size - destination.exercises.size, matched, workouts.size - destination.workouts.size)
    return document to summary
}

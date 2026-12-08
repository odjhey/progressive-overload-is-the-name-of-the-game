package gains.core

import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.*
import kotlin.test.*

class TrainingRepositoryTest {
    private class Memory : KeyValueStore {
        val values = mutableMapOf<String, String>()
        var failVerification = false
        var writes = 0
        private var failNextRead = false
        override fun read(key: String): String? {
            if (failNextRead) {
                failNextRead = false
                error("Read interrupted")
            }
            return values[key]
        }
        override fun write(key: String, value: String) {
            values[key] = value
            writes++
            failNextRead = failVerification
            failVerification = false
        }
    }

    private val memory = Memory()
    private val repo = TrainingRepository(memory)
    private val initial = LogState()
    private val day = "2024-02-29"
    private val draft = EntryDraft("e1", "Front squat", day,
        listOf(SetGroup("g1", 3.0, 8.0, 62.125, "kg")), notes = "pause", tags = listOf("legs"))

    // The TS validator accepts historical decimals in all three numeric fields, arbitrary units,
    // null creation time, explicit workout linkage, metadata, and unknown record extensions.
    private val webBackup = """
        {"format":"progressive-overload","version":2,"exportedAt":"2024-03-01T18:10:00Z",
        "filters":{"term":"sled","tags":["legs"]},"training":{
        "version":2,"revision":42,"metadata":{"legacy":{"source":[null,1,"a"]}},"custom":2,
        "exercises":[{"id":"ex","name":"Sled","tags":["legs"],"metadata":{"focus":"heavy"},"colour":"blue"}],
        "workouts":[{"id":"w","trainingDate":"2024-02-29","recordedAt":null,"notes":"gym","attendanceConfirmed":true}],
        "entries":[{"id":"e","exerciseId":"ex","trainingDate":"2024-02-29","workoutId":"w","recordedAt":null,
        "performedAt":"2024-02-29T07:42","notes":"100 ft","equipment":"Sled A","groups":[
        {"id":"g","sets":1.5,"reps":12,"weight":8.0001,"unit":"lengths","extraFlag":true,"metadata":{"legacy":7}}]}]}}
    """.trimIndent()

    @Test fun createsRetriesAndEditsOneDurableEntry() {
        assertEquals(initial, repo.load())
        memory.failVerification = true
        assertFailsWith<IllegalStateException> { repo.saveEntry(initial, draft) }
        val saved = repo.saveEntry(initial, draft)
        assertEquals(1, memory.writes)
        assertEquals(1, saved.training.entries.size)
        val exercise = saved.training.exercises.single()
        assertEquals(listOf("legs"), exercise.tags)
        assertFails { repo.saveEntry(saved, draft.copy(notes = "different work")) }
        val edit = draft.copy(exerciseId = exercise.id, notes = "amended", tags = listOf("warmup"))
        memory.failVerification = true
        assertFails { repo.saveEntry(saved, edit, edit = true) }
        val updated = repo.saveEntry(saved, edit, edit = true)
        assertEquals(updated, TrainingRepository(memory).load())
        assertEquals(2, memory.writes)
        assertEquals(saved.training.entries.single().recordedAt, updated.training.entries.single().recordedAt)
        assertEquals(listOf("warmup"), updated.training.exercises.single().tags)
        assertFails { repo.saveEntry(saved, edit.copy(notes = "old stale editor"), edit = true) }
        val repeat = repo.saveEntry(updated, draft.copy(id = "repeat", exerciseName = " front SQUAT ",
            groups = listOf(draft.groups.single().copy(id = "repeat-group")), notes = "", tags = null))
        assertEquals(1, repeat.training.exercises.size)
        assertEquals(2, repeat.training.entries.size)
        val afterDelete = repo.deleteEntry(repeat, "repeat")
        assertEquals(updated.training.entries, afterDelete.training.entries)
    }

    @Test fun completeWebRoundTripPreservesExtensionsDatesAndReferences() {
        val preview = repo.previewRestore(initial, webBackup)
        assertEquals(initial, repo.load())
        memory.values["timer"] = "untouched"
        val restored = repo.restore(preview)
        val exported = repo.previewRestore(restored, repo.backup(restored))
        assertEquals(preview.training.copy(revision = restored.training.revision), exported.training)
        assertEquals(preview.filters, exported.filters)
        assertEquals("untouched", memory.values["timer"])
        val e = restored.training.entries.single()
        val x = restored.training.exercises.single()
        assertNull(e.recordedAt)
        val edited = repo.saveEntry(restored, EntryDraft(e.id, x.name, "2024-03-01", e.groups, "new", x.id), edit = true)
        val corrected = edited.training.entries.single()
        assertNull(corrected.workoutId)
        assertNull(corrected.recordedAt)
        assertEquals(e.performedAt, corrected.performedAt)
        assertEquals(e.extra, corrected.extra)
        assertEquals(e.groups, corrected.groups)
        val detachedAttendance = repo.setAttendance(edited, day, false)
        val annotated = detachedAttendance.training.workouts.single()
        assertFalse(annotated.attendanceConfirmed)
        assertEquals("gym", annotated.notes)
        val marked = repo.setAttendance(detachedAttendance, "2024-03-02", true)
        val unmarked = repo.setAttendance(marked, "2024-03-02", false)
        assertEquals(listOf(annotated), unmarked.training.workouts)
        assertEquals(1, detachedAttendance.training.entries.size)
        val removed = repo.setAttendance(repo.restore(repo.previewRestore(unmarked, webBackup)), day, false)
        assertFalse(removed.training.workouts.single().attendanceConfirmed)
        assertEquals("w", removed.training.entries.single().workoutId)
    }

    @Test fun selectedExerciseKeepsIdentityWhenHistoricalNamesDifferOnlyInWhitespace() {
        val docs = TrainingDocument(exercises = listOf(
            Exercise("spaced", " Press ", listOf("strict")), Exercise("plain", "Press"),
        ))
        val base = repo.restore(repo.previewRestore(initial, backupJson(LogState(docs)).toString()))
        val saved = repo.saveEntry(base, draft.copy(exerciseId = "spaced", exerciseName = "Press", tags = null))
        assertEquals("spaced", saved.training.entries.single().exerciseId)
        assertEquals(docs.exercises, saved.training.exercises)
        assertFails { repo.transfer(base, setOf("spaced")) }
    }

    @Test fun refusesInvalidCorruptAndStaleDestinations() {
        val invalid = listOf(
            webBackup.replace("2024-02-29", "2023-02-29"),
            webBackup.replace("\"id\":\"g\"", "\"id\":\"ex\""),
            webBackup.replace("\"exerciseId\":\"ex\"", "\"exerciseId\":\"unknown\""),
            webBackup.replace("\"recordedAt\":null", "\"recordedAt\":17"),
            webBackup.replace("\"recordedAt\":null,", ""),
            webBackup.replace("\"weight\":8.0001", "\"weight\":\"8.0001\""),
            webBackup.replace("\"workoutId\":\"w\"", "\"workoutId\":\"missing\""),
            webBackup.replace("\"custom\":2", "\"custom\":unsupported"),
            webBackup.replace("\"custom\":2", "\"custom\":01"),
            webBackup.replace("\"custom\":2", "\"custom\":[{\"weight\":NaN}]"),
        )
        invalid.forEach { assertFails { repo.previewRestore(initial, it) } }
        assertEquals(0, memory.writes)
        val preview = repo.previewRestore(initial, webBackup)
        val filtered = repo.setFilters(initial, SavedFilters("press", listOf("push")))
        assertFails { repo.restore(preview) }
        assertFails { repo.backup(initial) }
        assertEquals(filtered, repo.load())
        val merge = repo.previewMerge(filtered, webBackup)
        val addedDay = repo.setAttendance(filtered, day, true)
        assertFails { repo.merge(merge) }
        assertEquals(addedDay, repo.load())
        memory.values[TrainingRepository.KEY] = "null"
        assertFails { repo.load() }
        assertFails { repo.restore(preview) }
        assertFails { repo.saveEntry(filtered, draft) }
        assertEquals("null", repo.raw())
    }

    @Test fun malformedControlCharactersArePreservedOnlyInTheRawRecoveryFile() {
        val legal = webBackup.replace("100 ft", "100\\nft\\tlong\\\" sled\\\\trail")
        val valid = repo.restore(repo.previewRestore(initial, legal))
        assertEquals("100\nft\tlong\" sled\\trail", valid.training.entries.single().notes)
        val durable = memory.values.getValue(TrainingRepository.KEY)
        val broken = durable.replace("100\\nft", "100\nft")
        memory.values[TrainingRepository.KEY] = broken
        assertFails { repo.load() }
        assertFails { repo.setFilters(valid, SavedFilters("new query")) }
        assertEquals(broken, repo.raw())
        assertFails { repo.previewRestore(valid, webBackup.replace("100 ft", "100\tft")) }
    }

    @Test fun copiesSelectedExercisesAndMergesWithoutDuplicateOrOverwrite() {
        val restored = repo.restore(repo.previewRestore(initial, webBackup))
        val other = repo.saveEntry(restored, draft)
        val transfer = repo.transfer(other, setOf("ex"))
        val payload = Json.parseToJsonElement(transfer).jsonObject
        val transferred = payload.getValue("training").jsonObject
        assertFalse("metadata" in transferred)
        assertFalse("custom" in transferred)
        assertEquals(1, transferred.getValue("entries").jsonArray.size)
        assertEquals(1, transferred.getValue("workouts").jsonArray.size)
        val destination = TrainingRepository(Memory())
        val entered = destination.saveEntry(initial, draft.copy(exerciseName = "sled", tags = listOf("local")))
        val preview = destination.previewMerge(entered, transfer)
        assertEquals(MergeSummary(1, 0, 0, 0, 1, 1), preview.summary)
        assertEquals(1, entered.training.entries.size)
        val merged = destination.merge(preview)
        assertEquals(listOf("local", "legs"), merged.training.exercises.single().tags)
        val second = destination.previewMerge(merged, transfer)
        assertEquals(1, second.summary.skipped)
        assertEquals(0, second.summary.added)
        assertEquals(merged, destination.merge(second))
        val differing = destination.previewMerge(merged, transfer.replace("100 ft", "100 m"))
        assertEquals(1, differing.summary.differing)
        assertEquals(merged, destination.merge(differing))
    }

    @Test fun mergeRetainsDistinctCaseVariantsFromTheSamePhone() {
        val exercises = listOf(Exercise("strict", "Press"), Exercise("old", "PRESS"))
        val incoming = TrainingDocument(exercises = exercises, entries = exercises.map { ex ->
            TrainingEntry("entry-" + ex.id, ex.id, day,
                listOf(SetGroup("group-" + ex.id, 3.0, 8.0, 15.0, "kg")), "", null)
        })
        val text = transferJson(incoming, setOf("strict", "old")).toString()
        val pasted = repo.merge(repo.previewMerge(initial, text))
        assertEquals(exercises, pasted.training.exercises)
        assertEquals(incoming.entries, pasted.training.entries)
        assertEquals(pasted, repo.merge(repo.previewMerge(pasted, text)))

        val other = TrainingRepository(Memory())
        val existing = other.saveEntry(initial, draft.copy(exerciseName = "Press"))
        val combined = other.merge(other.previewMerge(existing, text))
        assertEquals(listOf("Press", "PRESS"), combined.training.exercises.map { it.name })
        assertEquals("old", combined.training.entries.single { it.id == "entry-old" }.exerciseId)
    }

    @Test fun crossTypeEntryIdCollisionCanBePastedTwice() {
        val destination = repo.saveEntry(initial, draft.copy(groups = listOf(draft.groups.single().copy(id = "e"))))
        val merged = repo.merge(repo.previewMerge(destination, webBackup))
        val second = repo.previewMerge(merged, webBackup)
        assertEquals(1, second.summary.skipped)
        assertEquals(0, second.summary.differing)
        assertEquals(merged, repo.merge(second))
    }

    @Test fun ambiguousRemappedTransferIdCannotSilentlyDropDifferentWork() {
        val destination = repo.saveEntry(initial, draft.copy(
            id = "transfer-entry:e", groups = listOf(draft.groups.single().copy(id = "e"))))
        val original = repo.raw()
        assertFailsWith<IllegalArgumentException> { repo.previewMerge(destination, webBackup) }
        assertEquals(original, repo.raw())
        assertEquals(destination, repo.load())
    }

    @Test fun legacyConversionRetainsDuplicateRowsTagOnlyExercisesAndRawSource() {
        val row = """{"name":"Press","date":"2024-03-01T01:15:00Z","set":"2","rep":"8","weight":"42.50","uom":"lbs","comment":null,"future":7}"""
        val workouts = """{"lifts":[$row,$row],"unknown":true}"""
        val tags = """{"tags":[{"name":"push","liftName":"Press"},{"name":"push","liftName":"Press"},{"name":"legs","liftName":"Squat"}]}"""
        val filters = """{"term":"press","tags":["push"]}"""
        val zone = TimeZone.of("America/Los_Angeles")
        fun convert(written: Boolean) = repo.previewRestore(initial, convertLegacy(workouts, tags, filters, written, zone))
        val local = convert(false)
        val written = convert(true)
        assertEquals(setOf("2024-02-29"), local.training.entries.map { it.trainingDate }.toSet())
        assertEquals(setOf("2024-03-01"), written.training.entries.map { it.trainingDate }.toSet())
        assertEquals(2, local.training.entries.map { it.id }.toSet().size)
        assertEquals(2, local.training.exercises.size)
        assertEquals(listOf("push"), local.training.exercises.first().tags)
        val first = local.training.entries.first()
        assertNull(first.recordedAt)
        assertEquals("", first.notes)
        assertEquals(42.5, first.groups.single().weight)
        assertEquals(Json.parseToJsonElement(row), first.metadata!!.getValue("legacy").jsonObject.getValue("row"))
        val snapshot = local.training.metadata!!.getValue("legacy").jsonObject.getValue("snapshot").jsonObject
        assertEquals(Json.parseToJsonElement(workouts), snapshot.getValue("workouts"))
        assertEquals(Json.parseToJsonElement(tags), snapshot.getValue("tags"))
        assertEquals(SavedFilters("press", listOf("push")), local.filters)
        assertFails { convertLegacy(workouts.replace("42.50", "42 reps"), tags, filters, true) }
        val workoutsOnly = repo.previewRestore(initial, convertLegacy(workouts, null, null, true, zone))
        val partial = workoutsOnly.training.metadata!!.getValue("legacy").jsonObject.getValue("snapshot").jsonObject
        assertEquals(JsonArray(listOf(JsonPrimitive("ZLDKSJF"))), partial["keys"])
        assertEquals(JsonNull, partial["tags"])
        assertEquals(JsonNull, partial["filters"])
        assertFails { convertLegacy(null, null, null, true) }
        assertEquals(0, memory.writes)
    }
}

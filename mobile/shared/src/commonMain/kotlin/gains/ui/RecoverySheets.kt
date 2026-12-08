package gains.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import gains.core.*
import gains.platform.AppPlatform
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DataSheet(title: String, close: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = close, containerColor = Color.White,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { PageTitle(title) }
                FlatAction("Close", onClick = close)
            }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp), content = body)
        }
    }
}

@Composable
private fun CheckLine(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = change)
        .heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = Ink))
        Spacer(Modifier.width(9.dp))
        Text(label)
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun CopySheet(platform: AppPlatform, repo: TrainingRepository, state: LogState, close: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var error by remember { mutableStateOf("") }
    var copied by remember { mutableStateOf(false) }
    var fallback by remember { mutableStateOf("") }
    val stats = remember(state) { state.training.entries.groupBy { it.exerciseId } }
    val ordered = remember(state) { state.training.exercises.sortedWith(
        compareByDescending<Exercise> { ex -> stats[ex.id]?.maxOfOrNull { it.trainingDate } ?: "" }.thenBy { it.name.lowercase() }) }
    val visible = ordered.filter { it.name.contains(query.trim(), ignoreCase = true) }
    fun toggle(ids: Set<String>, on: Boolean) {
        selected = if (on) selected + ids else selected - ids
        copied = false; fallback = ""; error = ""
    }
    DataSheet("Copy exercises", close) {
        OutlinedTextField(query, { query = it }, label = { Text("Filter exercises") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        val visibleIds = visible.map { it.id }.toSet()
        FlatAction(if (query.isBlank()) "Select all" else "Select all shown", visibleIds.isNotEmpty()) {
            toggle(visibleIds, !selected.containsAll(visibleIds))
        }
        val tags = ordered.flatMap { it.tags }.distinct().sorted()
        if (tags.isNotEmpty()) {
            Text("Select by tag", fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                tags.forEach { tag ->
                    FilterChip(selected = ordered.filter { tag in it.tags }.all { it.id in selected },
                        onClick = {
                            val ids = ordered.filter { tag in it.tags }.map { it.id }.toSet()
                            toggle(ids, !selected.containsAll(ids))
                        }, label = { Text(tag) })
                }
            }
        }
        visible.forEach { ex -> CheckLine(ex.name, ex.id in selected) { toggle(setOf(ex.id), it) } }
        val entries = selected.sumOf { stats[it].orEmpty().size }
        Text(exerciseCount(selected.size) + " · " + entryCount(entries), color = Muted)
        Action("Copy to clipboard", selected.isNotEmpty()) {
            runCatching { repo.transfer(state, selected) }.onSuccess { raw ->
                runCatching { platform.copyText(raw) }.onSuccess { copied = true }
                    .onFailure { error = "Select and copy the transfer below."; fallback = raw }
            }.onFailure { error = it.message.orEmpty() }
        }
        if (copied) Text("Copied. Use Paste import on the other phone.")
        if (error.isNotBlank()) Text(error)
        if (fallback.isNotEmpty()) SelectionContainer { Text(fallback) }
    }
}

@Composable
internal fun PasteSheet(platform: AppPlatform, repo: TrainingRepository, state: LogState, done: (LogState) -> Unit, reload: () -> Unit, close: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<MergePreview?>(null) }
    var mustReload by remember { mutableStateOf(false) }
    DataSheet("Paste import", { if (mustReload) reload() else close() }) {
        FlatAction("Paste from clipboard") {
            runCatching { platform.pasteText() ?: throw IllegalStateException("The clipboard contains no text.") }
                .onSuccess { text = it; preview = null; error = "" }.onFailure { error = it.message.orEmpty() }
        }
        OutlinedTextField(text, { text = it; preview = null; error = "" }, label = { Text("Transfer or backup JSON") },
            modifier = Modifier.fillMaxWidth(), maxLines = 5)
        val incoming = preview
        if (incoming == null) {
            Action("Preview merge", !mustReload && text.isNotBlank()) {
                runCatching { repo.previewMerge(state, text) }.onSuccess { preview = it; error = "" }
                    .onFailure { error = it.message.orEmpty() }
            }
        } else {
            val s = incoming.summary
            Text("Add " + entryCount(s.added) + " and " + exerciseCount(s.newExercises) + ".", fontWeight = FontWeight.Bold)
            Text("Matched exercises: " + s.matchedExercises + ". Referenced workouts to add: " + s.workoutsAdded + ".")
            Text("Already here: " + s.skipped + ". Different entries kept from this phone: " + s.differing + ".")
            Action("Merge into log") {
                runCatching { repo.merge(incoming) }.onSuccess(done).onFailure { error = it.message.orEmpty(); preview = null; mustReload = true }
            }
        }
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        if (mustReload) Action("Reload saved log", onClick = reload)
    }
}

@Composable
internal fun RestoreSheet(platform: AppPlatform, repo: TrainingRepository, preview: RestorePreview,
    done: (LogState) -> Unit, reload: () -> Unit, close: () -> Unit) {
    val base = preview.base
    val old = base.training
    val next = preview.training
    val hasDestination = old.entries.isNotEmpty() || old.exercises.isNotEmpty() || old.workouts.isNotEmpty() ||
        old.revision > 0 || old.metadata != null || base.filters.term.isNotEmpty() || base.filters.tags.isNotEmpty()
    var safetySaved by remember(preview) { mutableStateOf(false) }
    var consent by remember(preview) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val legacy = next.metadata?.get("legacy") as? JsonObject
    val datePolicy = (legacy?.get("datePolicy") as? JsonPrimitive)?.content
    var details by remember { mutableStateOf(datePolicy != null) }
    var mustReload by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    DataSheet("Review replacement", {
        if (!busy) {
            if (mustReload) reload() else close()
        }
    }) {
        Text("From the file", fontWeight = FontWeight.Bold)
        Text(counts(next))
        Text("On this device", fontWeight = FontWeight.Bold)
        Text(counts(old))
        FlatAction(if (details) "Hide records" else "Review records and dates") { details = !details }
        if (details) {
            val names = remember(next) { next.exercises.associate { it.id to it.name } }
            if (datePolicy != null) Text("Original date interpretation: " + datePolicy, fontWeight = FontWeight.Bold)
            Text("Saved search: " + preview.filters.term.ifBlank { "(empty)" } + " · Tags: " + preview.filters.tags.joinToString().ifBlank { "(none)" })
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 240.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(next.entries, key = { it.id }) { entry ->
                    Column {
                        Text(entry.trainingDate + " · " + names[entry.exerciseId], fontWeight = FontWeight.SemiBold)
                        entry.performedAt?.let { Text("Original time: " + it, color = Muted) }
                        entry.groups.forEach { Text(groupLabel(it)) }
                        if (entry.notes.isNotBlank()) Text(entry.notes)
                    }
                }
                items(next.workouts, key = { it.id }) {
                    Text(it.trainingDate + if (it.attendanceConfirmed) " · Trained" else " · Workout")
                }
            }
        }
        Text("Replacement uses the file’s training and saved filters. Your timer and unit preferences stay on this phone.")
        if (hasDestination) {
            Action(if (safetySaved) "Save another safety backup" else "Save current backup to Files", !busy) {
                runCatching { repo.backup(base) }.onFailure { error = it.message.orEmpty() }.onSuccess { raw ->
                    busy = true
                    platform.exportJson("progressive-overload-before-restore-" + today() + ".json", raw) { result ->
                        busy = false
                        result.onSuccess { if (it) { safetySaved = true; error = "" } }
                            .onFailure { error = it.message.orEmpty() }
                    }
                }
            }
        }
        CheckLine("Replace the training and filters on this device", consent) { consent = it }
        Action("Confirm replacement", !busy && !mustReload && consent && (!hasDestination || safetySaved)) {
            runCatching { repo.restore(preview) }.onSuccess(done).onFailure { error = it.message.orEmpty(); mustReload = true }
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        if (mustReload) Action("Reload saved log", onClick = reload)
    }
}

private fun exerciseCount(n: Int) = if (n == 1) "1 exercise" else "$n exercises"
private fun entryCount(n: Int) = if (n == 1) "1 entry" else "$n entries"

private fun counts(doc: TrainingDocument): String {
    val groups = doc.entries.sumOf { it.groups.size }
    val groupCount = if (groups == 1) "1 group" else "$groups groups"
    val workouts = if (doc.workouts.size == 1) "1 workout" else "${doc.workouts.size} workouts"
    return listOf(exerciseCount(doc.exercises.size), entryCount(doc.entries.size), groupCount, workouts).joinToString(" · ")
}

@Composable
internal fun LegacySheet(platform: AppPlatform, repo: TrainingRepository, state: LogState, review: (RestorePreview) -> Unit, close: () -> Unit) {
    val titles = listOf("Workouts", "Tags", "Saved filters")
    val source = remember { mutableStateListOf<String?>(null, null, null) }
    val absent = remember { mutableStateListOf(false, false, false) }
    var policy by remember { mutableIntStateOf(-1) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var inspecting by remember { mutableIntStateOf(-1) }
    DataSheet("Original app files", { if (!busy) close() }) {
        Text("Use your three original JSON exports. Mark a category absent only if the original app never stored it.")
        titles.forEachIndexed { index, title ->
            HorizontalDivider(color = Rule)
            Text(title, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                FlatAction(if (source[index] == null) "Choose file" else "Change file", !busy) {
                    busy = true
                    platform.importJson { result ->
                        busy = false
                        result.onFailure { error = it.message.orEmpty() }.onSuccess {
                            if (it != null) { source[index] = it; absent[index] = false; error = "" }
                        }
                    }
                }
                if (source[index] != null) FlatAction(if (inspecting == index) "Hide" else "Inspect JSON") {
                    inspecting = if (inspecting == index) -1 else index
                }
            }
            if (inspecting == index) SelectionContainer { Text(source[index].orEmpty()) }
            CheckLine("Not stored in original app", absent[index]) {
                absent[index] = it
                if (it) { source[index] = null; inspecting = -1 }
            }
        }
        Text("Interpret old dates", fontWeight = FontWeight.Bold)
        ChoiceRow(listOf("Written date", "Local date"), policy) { policy = it }
        Text(if (policy == 1) "Use this phone’s time zone for the original timestamps."
            else "Written date keeps the calendar date in each original timestamp.", color = Muted)
        Action("Preview conversion", !busy && policy >= 0 && source.any { it != null } &&
            titles.indices.all { source[it] != null || absent[it] }) {
            runCatching { repo.previewRestore(state, convertLegacy(source[0], source[1], source[2], policy == 0)) }
                .onSuccess(review).onFailure { error = it.message.orEmpty() }
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
    }
}

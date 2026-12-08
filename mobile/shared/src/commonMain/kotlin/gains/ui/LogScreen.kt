package gains.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gains.core.*
import kotlinx.coroutines.delay

@Composable
fun LogScreen(
    repo: TrainingRepository,
    state: LogState,
    onState: (LogState) -> Unit,
    onOpenEntry: (EntryRequest) -> Unit,
    requestedExercise: String? = null,
    onExerciseHandled: () -> Unit = {},
    systemBack: SystemBackHandler = { _, _ -> },
) {
    var exerciseId by rememberSaveable { mutableStateOf<String?>(null) }
    var month by rememberSaveable { mutableStateOf<String?>(null) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var term by remember(state.filters.term) { mutableStateOf(state.filters.term) }
    val focus = LocalFocusManager.current
    val today = today()
    LaunchedEffect(requestedExercise) {
        if (requestedExercise != null) {
            exerciseId = requestedExercise
            onExerciseHandled()
        }
    }
    val document = state.training
    val exercises = remember(document.exercises) { document.exercises.associateBy { it.id } }
    val grouped = remember(document.entries) { document.entries.sortedWith(recentEntries).groupBy { it.exerciseId } }
    val exercise = exercises[exerciseId]
    systemBack(exercise != null || showFilters) {
        if (exercise != null) exerciseId = null else showFilters = false
    }
    val saveFilters = { filters: SavedFilters ->
        try {
            onState(repo.setFilters(state, filters))
            error = ""
        } catch (cause: Exception) {
            error = "Could not save filters. ${cause.message.orEmpty()}"
        }
    }
    // Searching is immediate. Several keystrokes share one durable log write.
    val persistSearch by rememberUpdatedState {
        if (term != state.filters.term) saveFilters(state.filters.copy(term = term))
    }
    LaunchedEffect(term) {
        if (term != state.filters.term) {
            delay(300)
            persistSearch()
        }
    }
    DisposableEffect(repo) { onDispose { persistSearch() } }
    if (exercise != null) {
        ExerciseHistory(repo, state, exercise, grouped[exercise.id].orEmpty(), today,
            onState = onState, onBack = { exerciseId = null }, onOpenEntry = onOpenEntry)
        return
    }
    val tags = state.filters.tags
    val search = term.trim()
    val latest = remember(grouped, exercises, tags, month, search) {
        grouped.mapNotNull { (id, entries) ->
            val named = exercises[id] ?: return@mapNotNull null
            if (tags.isNotEmpty() && named.tags.none { it in tags }) return@mapNotNull null
            if (!named.name.contains(search, true) && entries.none { it.notes.contains(search, true) }) return@mapNotNull null
            entries.firstOrNull { month == null || it.trainingDate.startsWith(month!!) }
        }.sortedWith(compareByDescending<TrainingEntry> { it.trainingDate }.thenBy { exercises[it.exerciseId]?.name?.lowercase() })
    }
    val exact = exercises.values.any { it.name.trim().equals(search, ignoreCase = true) }
    val unused = if (search.isEmpty() || month != null) emptyList() else exercises.values.filter {
        grouped[it.id].isNullOrEmpty() && it.name.contains(search, true) && (tags.isEmpty() || it.tags.any(tags::contains))
    }
    val open: (EntryRequest) -> Unit = { persistSearch(); focus.clearFocus(); onOpenEntry(it) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(logYellow).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            LogField(term, { term = it }, "Search or add exercise", Modifier.weight(1f),
                onDone = { persistSearch(); focus.clearFocus() },
                leading = { LogIcon(LogGlyph.Search) }, trailing = if (term.isEmpty()) null else {
                    { LogIconButton(LogGlyph.Close, "Clear search") {
                        term = ""
                        saveFilters(state.filters.copy(term = ""))
                    } }
                })
            val selected = showFilters || tags.isNotEmpty() || month != null
            LogIconButton(LogGlyph.Filter, "Filters", if (selected) logInk else Color.White, outlined = true,
                tint = if (selected) Color.White else logInk) { focus.clearFocus(); showFilters = !showFilters }
        }
        if (showFilters || tags.isNotEmpty() || month != null) {
            LogFilters(document, state.filters, month, onTags = { saveFilters(SavedFilters(term, it)) },
                onMonth = { month = it })
        }
        if (error.isNotEmpty()) Box(Modifier.padding(12.dp)) { LogProblem(error) }
        LazyColumn(Modifier.fillMaxSize()) {
            if (search.isNotEmpty() && !exact) item(key = "create") {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { open(EntryRequest(name = search)) }
                    .padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(36.dp).background(logYellow, logShape), contentAlignment = Alignment.Center) {
                        LogIcon(LogGlyph.Plus)
                    }
                    Text("Create “$search”", fontWeight = FontWeight.SemiBold)
                }
                HorizontalDivider(color = logLine)
            }
            items(latest, key = { "entry/${it.id}" }) { entry ->
                val named = exercises.getValue(entry.exerciseId)
                LogEntryRow(entry, named.name, today, false,
                    onMain = { persistSearch(); focus.clearFocus(); exerciseId = named.id }, onOpen = open)
            }
            items(unused, key = { "exercise/${it.id}" }) { named ->
                Row(Modifier.fillMaxWidth().clickable { persistSearch(); exerciseId = named.id }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(named.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    LogButton("Add entry") { open(EntryRequest(name = named.name)) }
                }
                HorizontalDivider(color = logLine)
            }
            if (latest.isEmpty() && unused.isEmpty() && (search.isEmpty() || exact)) item {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (document.entries.isEmpty() && search.isEmpty() && month == null && tags.isEmpty()) {
                        Text("Your log is empty", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("Add an exercise to record your first effort.", color = logMuted)
                        LogButton("New exercise", fill = logYellow) { open(EntryRequest()) }
                    } else Text("No matching exercises", color = logMuted)
                }
            }
        }
    }
}

@Composable
private fun LogFilters(
    doc: TrainingDocument, filters: SavedFilters, month: String?,
    onTags: (List<String>) -> Unit, onMonth: (String?) -> Unit,
) {
    var chooseMonth by remember { mutableStateOf(false) }
    val allTags = (doc.exercises.flatMap { it.tags } + filters.tags).distinct().sortedBy { it.lowercase() }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        val all = filters.tags.isEmpty() && month == null
        LogButton("All", fill = if (all) logYellow else Color.White, selected = all) { onTags(emptyList()); onMonth(null) }
        LogButton(month ?: "Month", fill = if (month != null) logYellow else Color.White, description = "Filter training month") {
            chooseMonth = true
        }
        allTags.forEach { tag ->
            val active = tag in filters.tags
            LogButton(tag, fill = if (active) logYellow else Color.White, selected = active) {
                onTags(if (active) filters.tags - tag else filters.tags + tag)
            }
        }
    }
    HorizontalDivider(color = logLine)
    if (chooseMonth) {
        val months = remember(doc.entries, month) {
            (doc.entries.map { it.trainingDate.take(7) } + listOfNotNull(month, today().take(7))).distinct().sortedDescending()
        }
        AlertDialog(onDismissRequest = { chooseMonth = false }, title = { Text("Training month") },
            text = {
                LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    item { TextButton(onClick = { onMonth(null); chooseMonth = false }) { Text("All months", color = logInk) } }
                    items(months) { value ->
                        TextButton(onClick = { onMonth(value); chooseMonth = false }) {
                            Text(value, color = logInk, fontWeight = if (value == month) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            }, confirmButton = { TextButton(onClick = { chooseMonth = false }) { Text("Close", color = logInk) } })
    }
}

@Composable
internal fun LogEntryRow(
    entry: TrainingEntry, name: String, current: String, history: Boolean,
    onMain: () -> Unit, onOpen: (EntryRequest) -> Unit, calendar: Boolean = false,
) {
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Column(Modifier.weight(1f).clickable(role = Role.Button, onClick = onMain).heightIn(min = 48.dp)
            .padding(vertical = 4.dp), verticalArrangement = Arrangement.Center) {
            Text(if (history) prettyDate(entry.trainingDate, current, true) else name,
                fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 20.sp)
            val summary = if (history || calendar) entry.groups.joinToString("\n", transform = ::groupLabel)
                else compactGroups(entry.groups)
            Text(summary, fontSize = 14.sp, lineHeight = 19.sp)
            if (!history && !calendar) Text(prettyDate(entry.trainingDate, current), fontSize = 12.sp, color = logMuted)
            if (history && entry.notes.isNotBlank()) Text(entry.notes, color = logMuted, fontSize = 13.sp,
                lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        LogIconButton(LogGlyph.Edit, "Edit $name from ${entry.trainingDate}") { onOpen(EntryRequest(editId = entry.id)) }
        LogIconButton(LogGlyph.Repeat, "Repeat $name from ${entry.trainingDate}", logYellow, true) {
            onOpen(EntryRequest(repeatId = entry.id))
        }
    }
    HorizontalDivider(color = logLine.copy(alpha = 0.65f))
}

@Composable
private fun ExerciseHistory(
    repo: TrainingRepository, state: LogState, exercise: Exercise, entries: List<TrainingEntry>, current: String,
    onState: (LogState) -> Unit, onBack: () -> Unit, onOpenEntry: (EntryRequest) -> Unit,
) {
    var organize by remember(exercise.id) { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(logYellow).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            LogIconButton(LogGlyph.Back, "Back to log", onClick = onBack)
            Text(exercise.name, Modifier.weight(1f).semantics { heading() }, fontSize = 19.sp,
                fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            LogIconButton(LogGlyph.Edit, "Rename exercise") { organize = "Rename" }
            LogIconButton(LogGlyph.Tags, "Exercise tags") { organize = "Tags" }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${entries.size} ${if (entries.size == 1) "entry" else "entries"}",
                color = logMuted, fontSize = 13.sp)
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                exercise.tags.forEach { tag ->
                    Text("#$tag", fontSize = 13.sp, color = logMuted)
                }
            }
            LogIconButton(LogGlyph.Plus, "Add entry for ${exercise.name}") {
                val recent = entries.firstOrNull()
                onOpenEntry(if (recent != null) EntryRequest(repeatId = recent.id) else EntryRequest(name = exercise.name))
            }
        }
        HorizontalDivider(color = logLine)
        LazyColumn(Modifier.fillMaxSize()) {
            items(entries, key = { it.id }) { entry ->
                LogEntryRow(entry, exercise.name, current, true, onMain = { onOpenEntry(EntryRequest(editId = entry.id)) },
                    onOpen = onOpenEntry)
            }
            if (entries.isEmpty()) item { Text("No saved entries", Modifier.padding(16.dp), color = logMuted) }
        }
    }
    organize?.let { mode ->
        key(exercise.id, mode) {
            OrganizeDialog(repo, state, exercise, mode, onState) { organize = null }
        }
    }
}

@Composable
private fun OrganizeDialog(
    repo: TrainingRepository, state: LogState, exercise: Exercise, mode: String,
    onState: (LogState) -> Unit, onClose: () -> Unit,
) {
    val base = remember { state }
    var name by remember { mutableStateOf(exercise.name) }
    var tags by remember { mutableStateOf(exercise.tags) }
    var typed by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var discard by remember { mutableStateOf(false) }
    val known = base.training.exercises.flatMap { it.tags }
    val close = { if (name != exercise.name || tags != exercise.tags || typed.isNotBlank()) discard = true else onClose() }
    AlertDialog(onDismissRequest = close, title = { Text(if (mode == "Tags") "Exercise tags" else "Rename exercise") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode == "Tags") {
                    Text(exercise.name, fontWeight = FontWeight.SemiBold)
                    LogTags(tags, known, typed, onType = { typed = it }, onSelect = { tags = it })
                } else LogField(name, { name = it }, "Exercise name", Modifier.fillMaxWidth())
                LogProblem(error)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                try {
                    val saved = repo.organizeExercise(base, exercise.id, name, addTypedTag(tags, known, typed))
                    onState(saved)
                    onClose()
                } catch (cause: Exception) { error = cause.message ?: "Could not confirm these changes." }
            }) { Text("Save", fontWeight = FontWeight.Bold, color = logInk) }
        }, dismissButton = { TextButton(onClick = close) { Text("Cancel", color = logInk) } })
    if (discard) DiscardDialog(onKeep = { discard = false }, onDiscard = onClose)
}

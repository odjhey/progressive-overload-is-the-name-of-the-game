package gains.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gains.core.*
import kotlinx.datetime.LocalDate

data class EntryRequest(
    val date: String? = null,
    val name: String = "",
    val repeatId: String? = null,
    val editId: String? = null,
)

private data class EntryForm(
    val name: String, val exerciseId: String?, val date: String, val groups: List<EditableGroup>,
    val notes: String, val tags: List<String>,
)

private fun matchingExercise(exercises: List<Exercise>, name: String): Exercise? =
    exercises.firstOrNull { it.name == name }
        ?: exercises.filter { it.name.trim().equals(name.trim(), ignoreCase = true) }.singleOrNull()

private fun copyGroups(entry: TrainingEntry, editing: Boolean): List<EditableGroup> =
    entry.groups.map { EditableGroup(if (editing) it else it.copy(id = newId())) }

@Composable
fun EntrySheet(
    request: EntryRequest,
    repo: TrainingRepository,
    state: LogState,
    defaultUnit: String,
    weightStep: Double,
    onSaved: (LogState, TrainingEntry) -> Unit,
    onDeleted: (LogState) -> Unit,
    onClose: () -> Unit,
    preferencesWarning: String? = null,
) {
    var active by remember(request) { mutableStateOf(request) }
    key(active) {
        val base = remember { state }
        val document = base.training
        val editing = active.editId != null
        val entryId = active.editId ?: active.repeatId
        val directSource = document.entries.find { entryId != null && it.id == entryId }
        val invalidDate = active.date?.let { !isTrainingDate(it) } == true
        if (invalidDate || (entryId != null && directSource == null) || (editing && active.repeatId != null)) {
            AlertDialog(onDismissRequest = onClose, title = { Text("Entry unavailable") },
                text = { Text(if (invalidDate) "Choose a valid training date." else "The selected entry is unavailable.") },
                confirmButton = { TextButton(onClick = onClose) { Text("Close", color = logInk) } })
        } else {
            val exercise = if (directSource == null) matchingExercise(document.exercises, active.name)
                else document.exercises.find { it.id == directSource.exerciseId }
            val source = remember { directSource ?: document.entries.filter { it.exerciseId == exercise?.id }.minWithOrNull(recentEntries) }
            val initial = remember {
                val groups = source?.let { copyGroups(it, editing) }
                    ?: listOf(EditableGroup(SetGroup(newId(), 3.0, 8.0, 0.0, if (defaultUnit == "lb") "lbs" else defaultUnit)))
                EntryForm(
                    exercise?.name ?: active.name.trim(), exercise?.id,
                    if (editing) source!!.trainingDate else active.date ?: today(), groups,
                    if (editing) source!!.notes else "", exercise?.tags.orEmpty(),
                )
            }
            EntryFormSheet(base, repo, initial, source, editing, weightStep, onSaved, onDeleted, onClose,
                preferencesWarning = preferencesWarning, editSource = { id -> active = EntryRequest(editId = id, date = active.date) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntryFormSheet(
    base: LogState, repo: TrainingRepository, initial: EntryForm, source: TrainingEntry?, editing: Boolean,
    weightStep: Double, onSaved: (LogState, TrainingEntry) -> Unit, onDeleted: (LogState) -> Unit,
    onClose: () -> Unit, preferencesWarning: String?, editSource: (String) -> Unit,
) {
    val draftId = remember { if (editing) source!!.id else newId() }
    var form by remember { mutableStateOf(initial) }
    var reference by remember { mutableStateOf(source) }
    var activeId by remember { mutableStateOf(initial.groups.first().group.id) }
    var showDate by remember { mutableStateOf(false) }
    var showNotes by remember { mutableStateOf(initial.notes.isNotBlank()) }
    var showTags by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var discardAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var tagDraft by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val knownTags = remember(base.training) { base.training.exercises.flatMap { it.tags }.distinct() }
    val focus = LocalFocusManager.current
    val dirty = form != initial || tagDraft.isNotBlank()
    val currentDirty by rememberUpdatedState(dirty)
    fun leave(action: () -> Unit) {
        if (dirty) discardAction = action else action()
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { next ->
        if (next == SheetValue.Hidden && currentDirty) { discardAction = onClose; false } else true
    })

    fun recognize(exercise: Exercise) {
        if (form.exerciseId == exercise.id) return
        val last = base.training.entries.filter { it.exerciseId == exercise.id }.minWithOrNull(recentEntries)
        // Recognizing an existing name may race the first tap on Save when the
        // keyboard is open. Keep any measurements the person already entered.
        val groups = if (form.groups == initial.groups && last != null) copyGroups(last, false) else form.groups
        reference = last
        activeId = groups.first().group.id
        form = form.copy(name = exercise.name, exerciseId = exercise.id, groups = groups, tags = (exercise.tags + form.tags).distinct())
    }

    ModalBottomSheet(onDismissRequest = { leave(onClose) }, sheetState = sheetState, dragHandle = null,
        containerColor = Color.White, contentColor = logInk) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (form.exerciseId != null) {
                    Text(form.name, Modifier.weight(1f).semantics { heading() }, fontWeight = FontWeight.Bold,
                        fontSize = 20.sp, lineHeight = 24.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                } else {
                    var hadFocus by remember { mutableStateOf(false) }
                    LogField(form.name, { form = form.copy(name = it) }, "Exercise name",
                        Modifier.weight(1f).onFocusChanged {
                            if (hadFocus && !it.isFocused) matchingExercise(base.training.exercises, form.name)?.let(::recognize)
                            hadFocus = it.isFocused
                        }, onDone = { matchingExercise(base.training.exercises, form.name)?.let(::recognize); focus.clearFocus() })
                }
                if (editing) LogIconButton(LogGlyph.Trash, "Delete entry", tint = MaterialTheme.colorScheme.error) {
                    focus.clearFocus(); showDelete = true
                }
                LogIconButton(LogGlyph.Close, "Close entry") { leave(onClose) }
            }
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (editing) "Edit entry" else if (form.exerciseId == null) "New exercise" else "New entry",
                    color = logMuted, fontSize = 14.sp)
                Spacer(Modifier.weight(1f))
                LogButton(prettyDate(form.date, today()), description = "Training date, ${form.date}") {
                    focus.clearFocus(); showDate = true
                }
            }
            HorizontalDivider(color = logLine)
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!editing && preferencesWarning != null) LogProblem(preferencesWarning)
                val previous = reference
                if (!editing && previous != null) {
                    Row(Modifier.fillMaxWidth().background(logPaper, logShape).border(1.dp, logLine, logShape)
                        .padding(start = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                            Text("Last · ${prettyDate(previous.trainingDate, today(), true)}",
                                color = logMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(compactGroups(previous.groups), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        }
                        if (previous.notes.isNotBlank()) {
                            Box(Modifier.semantics { contentDescription = "Previous entry has notes; new notes start blank" }) {
                                LogIcon(LogGlyph.Notes, logMuted)
                            }
                        }
                        LogIconButton(LogGlyph.Edit, "Edit previous entry") { leave { editSource(previous.id) } }
                    }
                }
                form.groups.forEachIndexed { index, editable ->
                    val id = editable.group.id
                    key(id) {
                        if (id != activeId) {
                            val group = editable.resolved()
                            LogButton(if (group == null) "Group ${index + 1} · Check load" else
                                "Group ${index + 1} · ${groupLabel(group)}", Modifier.fillMaxWidth(), fill = logPaper,
                                description = "Open group ${index + 1}") { activeId = id }
                        } else {
                            EntryGroupControls(editable, index, form.groups.size, weightStep,
                                update = { change ->
                                    form = form.copy(groups = form.groups.map { if (it.group.id == id) change(it) else it })
                                    error = ""
                                },
                                remove = {
                                    if (form.groups.size > 1) {
                                        form = form.copy(groups = form.groups.filter { it.group.id != id })
                                        activeId = form.groups[(index - 1).coerceAtLeast(0)].group.id
                                    }
                                })
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    LogButton("+ Group", description = "Add group") {
                        val from = form.groups.first { it.group.id == activeId }
                        val group = from.resolved()
                        if (group == null) error = "Enter a valid load before adding a group."
                        else {
                            val next = EditableGroup(group.copy(id = newId()))
                            form = form.copy(groups = form.groups + next)
                            activeId = next.group.id
                        }
                    }
                    LogIconButton(LogGlyph.Notes, "Notes", if (showNotes) logYellow else Color.White, true) {
                        showNotes = !showNotes
                    }
                    LogIconButton(LogGlyph.Tags, "Tags", if (showTags) logYellow else Color.White, true) {
                        showTags = !showTags
                    }
                }
                if (showNotes) LogField(form.notes, { form = form.copy(notes = it) }, "Entry notes",
                    Modifier.fillMaxWidth(), singleLine = false)
                if (showTags) {
                    LogTags(form.tags, knownTags, tagDraft, onType = { tagDraft = it },
                        onSelect = { form = form.copy(tags = it) })
                }
            }
            HorizontalDivider(color = logLine)
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LogProblem(error)
                if (showDelete && source != null) {
                    Text("Delete this entry?", fontWeight = FontWeight.Bold)
                    Text("${initial.name} · ${source.trainingDate}\n${compactGroups(source.groups)}\nThe entry and its notes will be removed.",
                        fontSize = 14.sp, lineHeight = 18.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LogButton("Keep", Modifier.weight(1f)) { showDelete = false }
                        LogButton("Delete", Modifier.weight(1f), fill = MaterialTheme.colorScheme.error, ink = Color.White) {
                            try {
                                val result = repo.deleteEntry(base, source.id)
                                onDeleted(result)
                            } catch (cause: Exception) { error = cause.message ?: "Could not confirm deletion." }
                        }
                    }
                } else {
                    LogButton(if (editing) "Save changes" else "Save", Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        fill = logYellow, enabled = form.name.isNotBlank()) {
                        try {
                            if (form.exerciseId == null) matchingExercise(base.training.exercises, form.name)?.let(::recognize)
                            val groups = form.groups.mapIndexed { i, item ->
                                item.resolved() ?: throw IllegalArgumentException("Check the load in group ${i + 1}.")
                            }
                            val draft = EntryDraft(draftId, if (form.exerciseId == null) form.name.trim() else form.name, form.date, groups, form.notes,
                                form.exerciseId, addTypedTag(form.tags, knownTags, tagDraft))
                            val result = repo.saveEntry(base, draft, editing)
                            val saved = result.training.entries.single { it.id == draftId }
                            focus.clearFocus()
                            onSaved(result, saved)
                        } catch (cause: Exception) { error = cause.message ?: "Could not confirm this save. Your draft is still here." }
                    }
                }
            }
        }
    }
    if (showDate) EntryDatePicker(form.date, onDismiss = { showDate = false }) {
        form = form.copy(date = it)
        showDate = false
    }
    discardAction?.let { action ->
        DiscardDialog(onKeep = { discardAction = null }, onDiscard = { discardAction = null; action() })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntryDatePicker(value: String, onDismiss: () -> Unit, onDate: (String) -> Unit) {
    // The picker encodes civil dates at UTC midnight. Keep local time zones out of the conversion.
    val dayMillis = 86_400_000L
    val date = LocalDate.parse(value)
    val picker = rememberDatePickerState(
        initialSelectedDateMillis = date.toEpochDays() * dayMillis,
        yearRange = minOf(1900, date.year)..maxOf(2100, date.year),
    )
    DatePickerDialog(onDismissRequest = onDismiss, confirmButton = {
        TextButton(enabled = picker.selectedDateMillis != null, onClick = {
            picker.selectedDateMillis?.let { onDate(LocalDate.fromEpochDays((it / dayMillis).toInt()).toString()) }
        }) { Text("Set date", color = logInk) }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = logInk) } }) {
        DatePicker(state = picker, title = null, headline = null, showModeToggle = true)
    }
}

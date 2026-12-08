package gains.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gains.core.*
import kotlinx.datetime.*

internal fun calendarLabel(date: LocalDate): String =
    date.month.name.lowercase().replaceFirstChar { it.uppercase() }

@Composable
internal fun CalendarScreen(
    repo: TrainingRepository, state: LogState, selected: String, choose: (String) -> Unit,
    onState: (LogState) -> Unit, open: (EntryRequest) -> Unit, history: (String) -> Unit,
) {
    val date = LocalDate.parse(selected)
    val first = LocalDate(date.year, date.month, 1)
    val next = first.plus(1, DateTimeUnit.MONTH)
    val days = first.daysUntil(next)
    val offset = first.dayOfWeek.ordinal.let { (it + 1) % 7 }
    val entriesOnDay = remember(state.training) { state.training.entries.groupBy { it.trainingDate } }
    val workoutsOnDay = remember(state.training) { state.training.workouts.groupBy { it.trainingDate } }
    val exercises = remember(state.training) { state.training.exercises.associateBy { it.id } }
    val entries = remember(entriesOnDay, selected) {
        val zone = TimeZone.currentSystemDefault()
        entriesOnDay[selected].orEmpty().sortedWith(compareBy<TrainingEntry> { entry ->
            (entry.recordedAt ?: entry.performedAt)?.let { sourceInstant(it, zone) }
        }.thenBy { it.id })
    }
    val workouts = workoutsOnDay[selected].orEmpty()
    val trained = workouts.any { it.attendanceConfirmed }
    var warning by remember(selected) { mutableStateOf<String?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        stickyHeader {
            Row(Modifier.fillMaxWidth().background(Yellow).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MonthButton("Previous month", "‹", first.year > 1 || first.month != Month.JANUARY) {
                    choose(first.minus(1, DateTimeUnit.MONTH).toString())
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(calendarLabel(first) + " " + date.year, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                MonthButton("Next month", enabled = next.year <= 9999) { choose(next.toString()) }
                LogIconButton(LogGlyph.Date, "Go to today", Color.White, outlined = true) { choose(today()) }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                listOf("Su", "Mo", "Tu", "We", "Th", "Fr", "Sa").forEach {
                    Box(Modifier.weight(1f).height(30.dp), contentAlignment = Alignment.Center) {
                        Text(it, color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            repeat((days + offset + 6) / 7) { week ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    repeat(7) { weekday ->
                        val day = week * 7 + weekday - offset + 1
                        if (day !in 1..days) Spacer(Modifier.weight(1f).height(42.dp))
                        else {
                            val dayDate = LocalDate(date.year, date.month, day).toString()
                            val hasEntries = !entriesOnDay[dayDate].isNullOrEmpty()
                            val hasAttendance = workoutsOnDay[dayDate].orEmpty().any { it.attendanceConfirmed }
                            val active = selected == dayDate
                            val label = buildString {
                                append(dayDate)
                                if (hasEntries) append(", entries recorded")
                                if (hasAttendance) append(", trained")
                            }
                            var cell = Modifier.weight(1f).height(42.dp).padding(1.dp)
                                .background(if (hasEntries) Yellow else Color.White)
                            cell = cell.border(if (active) 2.dp else 1.dp, if (active) Ink else Rule, logShape)
                            Box(cell.selectable(active, role = Role.Button) { choose(dayDate) }
                                .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                                Text(day.toString(), fontWeight = if (hasEntries || active) FontWeight.Bold else FontWeight.Normal)
                                if (hasAttendance) Text("✓", Modifier.align(Alignment.BottomEnd).padding(end = 2.dp),
                                    color = Ink, fontSize = 10.sp, lineHeight = 12.sp)
                            }
                        }
                    }
                }
            }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).background(Yellow).border(1.dp, Rule))
                    Text("  Entries", color = Muted, fontSize = 13.sp)
                }
                Text("✓  Trained", color = Muted, fontSize = 13.sp)
            }
            HorizontalDivider(color = Rule)
            Column(Modifier.fillMaxWidth().background(Wash).padding(horizontal = 16.dp, vertical = 9.dp)) {
                val weekday = date.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }
                Text(weekday + ", " + calendarLabel(date) + " " + date.day, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (entries.size == 1) "1 entry" else entries.size.toString() + " entries", Modifier.weight(1f), color = Muted)
                    Action("+ Entry") { open(EntryRequest(date = selected)) }
                    LogButton(if (trained) "✓ Trained" else "Trained", modifier = Modifier.testTag("calendar-attendance"),
                        fill = if (trained) Ink else Color.White, ink = if (trained) Color.White else Ink, selected = trained) {
                        runCatching { repo.setAttendance(state, selected, !trained) }
                            .onSuccess { onState(it); warning = null }
                            .onFailure { warning = it.message ?: "Could not verify attendance." }
                    }
                }
                if (warning != null) {
                    Text(warning.orEmpty(), color = MaterialTheme.colorScheme.error)
                    FlatAction("Reload training") {
                        runCatching { repo.load() }.onSuccess { onState(it); warning = null }
                            .onFailure { warning = it.message }
                    }
                }
            }
            workouts.filter { it.attendanceConfirmed && it.notes.isNotBlank() }.forEach { Text(it.notes, Modifier.padding(16.dp)) }
            if (entries.isEmpty()) Text(if (trained) "Trained · no entries" else "Nothing recorded",
                Modifier.padding(16.dp), color = Muted)
        }
        items(entries, key = { it.id }) { entry ->
            val exercise = exercises.getValue(entry.exerciseId)
            LogEntryRow(entry, exercise.name, today(), history = false, calendar = true,
                onMain = { history(exercise.id) },
                onOpen = { request -> open(if (request.repeatId != null) request.copy(date = selected) else request) })
            if (entry.notes.isNotBlank()) Text(entry.notes, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp), color = Muted)
            HorizontalDivider(color = Rule)
        }
    }
}

@Composable
private fun MonthButton(label: String, glyph: String = "›", enabled: Boolean = true, action: () -> Unit) {
    Box(Modifier.size(42.dp).background(Color.White, logShape).border(1.dp, Ink, logShape).clickable(enabled = enabled, role = Role.Button, onClick = action)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Text(glyph, Modifier.clearAndSetSemantics {}, fontSize = 28.sp, color = if (enabled) Ink else Rule)
    }
}

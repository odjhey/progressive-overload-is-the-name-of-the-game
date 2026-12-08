package gains.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gains.core.SetGroup
import gains.core.TrainingEntry
import kotlinx.datetime.LocalDate
import gains.core.sourceInstant
import kotlinx.datetime.TimeZone

internal val logShape = RoundedCornerShape(3.dp)
internal val logInk = Color(0xff242424)
internal val logMuted = Color(0xff5a5a5a)
internal val logLine = Color(0xffc8c8c8)
internal val logPaper = Color(0xfff5f5f3)
internal val logYellow = Color(0xfff9d72f)

internal enum class LogGlyph(val outline: String) {
    Search("M15.5,15.5 L21,21 M18,10.5 A7.5,7.5 0 1,1 3,10.5 A7.5,7.5 0 1,1 18,10.5 Z"),
    Filter("M3,5 H21 L14,13 V19 L10,21 V13 Z"),
    Edit("M4,16 L15.5,4.5 Q17,3 18.5,4.5 L19.5,5.5 Q21,7 19.5,8.5 L8,20 L3,21 Z M14,6 L18,10"),
    Repeat("M4,11 V9 Q4,6 7,6 H18 M15,3 L18,6 L15,9 M20,13 V15 Q20,18 17,18 H6 M9,15 L6,18 L9,21"),
    Close("M6,6 L18,18 M18,6 L6,18"),
    Back("M20,12 H4 M10,6 L4,12 L10,18"),
    Plus("M12,5 V19 M5,12 H19"),
    Tags("M10,3 L7,21 M17,3 L14,21 M4,9 H21 M3,15 H20"),
    Trash("M4,6 H20 M9,6 V3 H15 V6 M6,6 L7,21 H17 L18,6 M10,10 V17 M14,10 V17"),
    Date("M4,6 H20 V21 H4 Z M8,3 V8 M16,3 V8 M4,11 H20"),
    Notes("M4,3 H20 V16 L15,21 H4 Z M15,21 V16 H20 M8,8 H16 M8,12 H14")
}

@Composable
internal fun LogIcon(icon: LogGlyph, tint: Color = logInk) {
    val path = remember(icon) { PathParser().parsePathString(icon.outline).toPath() }
    Canvas(Modifier.size(20.dp)) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            drawPath(path, tint, style = Stroke(1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
internal fun LogIconButton(
    icon: LogGlyph,
    label: String,
    fill: Color = Color.Transparent,
    outlined: Boolean = false,
    tint: Color = logInk,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(44.dp).clip(logShape).background(fill)
            .then(if (outlined) Modifier.border(1.dp, logInk, logShape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { LogIcon(icon, tint) }
}

@Composable
internal fun LogButton(
    label: String,
    modifier: Modifier = Modifier,
    fill: Color = Color.White,
    ink: Color = logInk,
    enabled: Boolean = true,
    selected: Boolean? = null,
    description: String? = null,
    onClick: () -> Unit,
) {
    val foreground = if (enabled) ink else logMuted
    Box(
        modifier.heightIn(min = 40.dp).clip(logShape).background(if (enabled) fill else logPaper)
            .border(1.dp, if (enabled) ink.copy(alpha = 0.65f) else logLine, logShape)
            .clickable(enabled, role = Role.Button, onClick = onClick)
            .semantics {
                if (selected != null) this.selected = selected
                if (description != null) contentDescription = description
            }
            .padding(horizontal = 8.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, modifier = if (description == null) Modifier else Modifier.clearAndSetSemantics {},
        fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp,
        color = foreground, textAlign = TextAlign.Center) }
}

@Composable
internal fun LogField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    onDone: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    BasicTextField(
        value, onChange, modifier.heightIn(min = 44.dp).semantics { contentDescription = label },
        singleLine = singleLine,
        textStyle = TextStyle(color = logInk, fontSize = 16.sp, lineHeight = 21.sp),
        cursorBrush = SolidColor(logInk),
        keyboardOptions = KeyboardOptions(imeAction = if (singleLine) ImeAction.Done else ImeAction.Default),
        keyboardActions = if (onDone == null) KeyboardActions.Default else KeyboardActions(onDone = { onDone() }),
        decorationBox = { field ->
            Row(Modifier.background(Color.White, logShape).border(1.dp, logInk, logShape)
                .padding(start = 10.dp, end = if (trailing != null) 0.dp else 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                leading?.invoke()
                Box(Modifier.weight(1f).padding(vertical = 9.dp)) {
                    if (value.isEmpty()) Text(label, Modifier.clearAndSetSemantics {}, fontSize = 16.sp, lineHeight = 21.sp, color = logMuted)
                    field()
                }
                trailing?.invoke()
            }
        },
    )
}

@Composable
internal fun LogProblem(message: String) {
    if (message.isNotBlank()) Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error, fontSize = 14.sp)
}

@Composable
internal fun DiscardDialog(onKeep: () -> Unit, onDiscard: () -> Unit) {
    AlertDialog(onDismissRequest = onKeep, title = { Text("Discard changes?") },
        text = { Text("Your unsaved changes will be lost.") },
        confirmButton = { TextButton(onClick = onDiscard) { Text("Discard", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onKeep) { Text("Keep editing", color = logInk) } })
}

internal fun logNumber(value: Double): String = value.toString().removeSuffix(".0")
internal fun unitLabel(unit: String): String = if (unit == "lbs") "lb" else unit
internal fun groupLabel(group: SetGroup): String =
    "${logNumber(group.weight)} ${unitLabel(group.unit)}  ·  ${logNumber(group.sets)} × ${logNumber(group.reps)}"

internal fun compactGroups(groups: List<SetGroup>): String =
    groupLabel(groups.first()) + if (groups.size > 1) "  +${groups.size - 1}" else ""

private fun entryTime(entry: TrainingEntry): Long =
    (entry.recordedAt ?: entry.performedAt)?.let { sourceInstant(it, TimeZone.currentSystemDefault())?.toEpochMilliseconds() } ?: 0L

internal val recentEntries = compareByDescending<TrainingEntry> { it.trainingDate }
    .thenByDescending { entryTime(it) }.thenBy { it.id }

internal fun prettyDate(date: String, current: String, weekday: Boolean = false): String {
    if (date == current && !weekday) return "Today"
    val parsed = runCatching { LocalDate.parse(date) }.getOrNull() ?: return date
    val month = parsed.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }
    val day = parsed.dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() }
    return buildString {
        if (weekday) append("$day, ")
        append("${parsed.day} $month")
        if (date.take(4) != current.take(4)) append(" ${parsed.year}")
    }
}

internal fun addTypedTag(selected: List<String>, known: List<String>, typed: String): List<String> {
    val input = typed.trim()
    if (input.isEmpty()) return selected
    val tag = (selected + known).firstOrNull { it.equals(input, ignoreCase = true) } ?: input.lowercase()
    return if (tag in selected) selected else selected + tag
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LogTags(
    selected: List<String>, known: List<String>, typed: String,
    onType: (String) -> Unit, onSelect: (List<String>) -> Unit,
) {
    val all = (selected + known).distinct().sortedWith(compareBy<String> { it !in selected }.thenBy { it.lowercase() })
    if (all.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        all.forEach { tag ->
            val active = tag in selected
            LogButton(tag, fill = if (active) logYellow else Color.White, selected = active) {
                onSelect(if (active) selected - tag else selected + tag)
            }
        }
    }
    val add = { onSelect(addTypedTag(selected, known, typed)); onType("") }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        LogField(typed, onType, "New tag", Modifier.weight(1f), onDone = add)
        LogIconButton(LogGlyph.Plus, "Add tag", outlined = true, onClick = add)
    }
}

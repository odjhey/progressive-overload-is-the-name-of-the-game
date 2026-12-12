package gains.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
internal fun TimerValue(deadline: Long, compact: Boolean = false) {
    var now by remember(deadline) { mutableLongStateOf(nowMs()) }
    LaunchedEffect(deadline) {
        while (true) {
            now = nowMs()
            delay(250)
        }
    }
    Text(formatTimer(deadline - now), color = Ink,
        fontSize = if (compact) 12.sp else 38.sp, lineHeight = if (compact) 18.sp else 46.sp,
        fontWeight = FontWeight.Bold)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RestSheet(
    result: Result<RestTimer>, close: () -> Unit, change: ((RestTimer) -> RestTimer) -> Unit,
    reload: () -> Unit, reset: () -> Unit,
) {
    val timer = result.getOrNull()
    var custom by remember { mutableStateOf(false) }
    var seconds by remember { mutableStateOf(timer?.durationSeconds?.toString().orEmpty()) }
    var invalid by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = close, containerColor = Color.White,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { PageTitle("Rest timer") }
                FlatAction("Close", onClick = close)
            }
            if (timer == null) {
                Text(result.exceptionOrNull()?.message ?: "Could not read the timer.", color = MaterialTheme.colorScheme.error)
                FlatAction("Reload saved timer", onClick = reload)
                if (confirmReset) {
                    Text("Replace the saved timer with a stopped 1:30 preset?")
                    Row { FlatAction("Keep") { confirmReset = false }; Action("Reset timer", onClick = reset) }
                } else FlatAction("Reset timer…") { confirmReset = true }
            } else {
                val end = timer.deadline
                if (end != null) TimerValue(end)
                else Text(formatTimer(timer.durationSeconds * 1000L), fontWeight = FontWeight.Bold, fontSize = 38.sp)
                ChoiceRow(listOf(60, 90, 120, 180).map { formatTimer(it * 1000L) },
                    listOf(60, 90, 120, 180).indexOf(timer.durationSeconds), choiceLabel = { "Start " + it + " rest timer" }) { index ->
                    change { it.startAt(nowMs(), listOf(60, 90, 120, 180)[index]) }
                }
                FlatAction(if (custom) "Hide custom duration" else "Custom duration") { custom = !custom }
                if (custom) {
                    OutlinedTextField(seconds, { seconds = it; invalid = false }, singleLine = true,
                        label = { Text("Custom seconds") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = invalid, modifier = Modifier.fillMaxWidth())
                    if (invalid) Text("Enter a positive whole number of seconds.", color = MaterialTheme.colorScheme.error)
                    Action("Start custom rest") {
                        val value = seconds.toIntOrNull()
                        if (value == null || value <= 0) invalid = true
                        else { change { it.startAt(nowMs(), value) }; custom = false }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Action(if (end == null) "Start" else "Restart") { change { it.startAt(nowMs()) } }
                    FlatAction("+30 s", end != null) {
                        change {
                            val current = it.deadline ?: return@change it
                            require(current <= Long.MAX_VALUE - 30_000) { "Cannot extend this timer further." }
                            it.copy(deadline = current + 30_000)
                        }
                    }
                    FlatAction("Stop", end != null) { change { it.copy(deadline = null) } }
                }
            }
        }
    }
}

@Composable
internal fun ChoiceRow(labels: List<String>, chosen: Int, choiceLabel: ((String) -> String)? = null, onChoice: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.forEachIndexed { index, label ->
            Surface(color = if (index == chosen) Yellow else Wash, shape = MaterialTheme.shapes.small) {
                Box(Modifier.semantics {
                    choiceLabel?.let { contentDescription = it(label) }
                }.selectable(index == chosen, role = Role.RadioButton) { onChoice(index) }
                    .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp).padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center) {
                    Text(label, modifier = if (choiceLabel == null) Modifier else Modifier.clearAndSetSemantics {},
                        fontWeight = if (index == chosen) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}

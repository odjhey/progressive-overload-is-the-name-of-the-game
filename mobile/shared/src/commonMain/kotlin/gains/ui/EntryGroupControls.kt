package gains.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gains.core.SetGroup
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor

private val quantityPattern = Regex("[0-9]+")
private val loadPattern = Regex("(?:[0-9]+(?:[.,][0-9]*)?|[.,][0-9]+)")

internal data class EditableGroup(val group: SetGroup, val input: String? = null) {
    fun resolved(): SetGroup? {
        // Untouched historical values keep their original precision and units.
        val typed = input?.trim() ?: return group
        val pattern = if (group.unit == "qty") quantityPattern else loadPattern
        if (!pattern.matches(typed)) return null
        val value = typed.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
        return group.copy(weight = value)
    }

    fun changeUnit(unit: String): EditableGroup {
        val current = resolved() ?: group
        val weight = if (unit == "qty") floor(current.weight.coerceAtLeast(0.0) + 0.5) else current.weight
        return EditableGroup(current.copy(unit = unit, weight = weight))
    }
}

@Composable
internal fun EntryGroupControls(
    editable: EditableGroup, index: Int, total: Int, weightStep: Double,
    update: ((EditableGroup) -> EditableGroup) -> Unit, remove: () -> Unit,
) {
    val group = editable.group
    val unit = group.unit
    val quantity = unit == "qty"
    val units = listOf("kg", "lbs", "qty")
    val unitChoices = if (unit == "lb" || unit in units) units else listOf(unit) + units
    val focus = LocalFocusManager.current
    val loadLabel = "Group ${index + 1} load"
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (total > 1) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Group ${index + 1}", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                if (index > 0) LogIconButton(LogGlyph.Close, "Remove group ${index + 1}", onClick = remove)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (quantity) "Quantity" else "Weight", Modifier.weight(1f), color = logMuted, fontSize = 14.sp)
            unitChoices.forEach { choice ->
                val selected = choice == unit || (choice == "lbs" && unit == "lb")
                LogButton(unitLabel(choice), fill = if (selected) logYellow else Color.White,
                    selected = selected, description = "Group ${index + 1} unit ${unitLabel(choice)}") {
                    if (!selected) update { it.changeUnit(choice) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val shown = editable.input ?: logNumber(group.weight)
            var field by remember(group.id) { mutableStateOf(TextFieldValue(shown)) }
            val display = if (field.text == shown) field else TextFieldValue(shown, TextRange(shown.length))
            BasicTextField(
                value = display,
                onValueChange = { value ->
                    field = value
                    if (value.text != shown) update { it.copy(input = value.text) }
                },
                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                    .onFocusChanged { if (it.isFocused) field = display.copy(selection = TextRange(0, shown.length)) }
                    .semantics { contentDescription = loadLabel },
                singleLine = true,
                textStyle = TextStyle(color = logInk, fontSize = 32.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold),
                cursorBrush = SolidColor(logInk),
                keyboardOptions = KeyboardOptions(keyboardType = if (quantity) KeyboardType.Number else KeyboardType.Decimal,
                    imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                decorationBox = { inner -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) { inner() } },
            )
            Text(unitLabel(unit), color = logMuted, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }
        if (editable.resolved() == null) LogProblem(
            if (quantity) "Enter a whole quantity." else "Enter a number of zero or more."
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            listOf(-4, -2, -1, 1, 2, 4).forEach { multiplier ->
                val delta = multiplier * (if (quantity) 1.0 else weightStep)
                val amount = logNumber(abs(delta))
                val label = (if (delta < 0) "Minus " else "Plus ") + amount + (if (quantity) " quantity" else " weight")
                RepeatStep((if (delta < 0) "−" else "+") + amount, label,
                    Modifier.weight(1f), positive = delta > 0) {
                    update { current ->
                        val prior = current.resolved() ?: current.group
                        val value = (prior.weight + delta).coerceAtLeast(0.0)
                        if (value.isFinite()) EditableGroup(prior.copy(weight = value)) else current
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(true, false).forEach { sets ->
                val noun = if (sets) "set" else "rep"
                Column(Modifier.weight(1f)) {
                    Text(if (sets) "Sets" else "Reps", color = logMuted, fontSize = 14.sp)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val step: (Int) -> Unit = { delta ->
                            update { current ->
                                val previous = if (sets) current.group.sets else current.group.reps
                                val next = (previous + delta).coerceAtLeast(1.0)
                                current.copy(group = if (sets) current.group.copy(sets = next) else current.group.copy(reps = next))
                            }
                        }
                        RepeatStep("−", "One $noun fewer", Modifier.width(39.dp)) { step(-1) }
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            Text(logNumber(if (sets) group.sets else group.reps), fontWeight = FontWeight.Bold)
                        }
                        RepeatStep("+", "One $noun more", Modifier.width(39.dp), positive = true) { step(1) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RepeatStep(text: String, description: String, modifier: Modifier, positive: Boolean = false, step: () -> Unit) {
    val currentStep by rememberUpdatedState(step)
    Box(modifier.heightIn(min = 44.dp).clip(logShape)
        .background(if (positive) logYellow else Color.White).border(1.dp, logLine, logShape)
        .pointerInput(description) {
            detectTapGestures(onPress = {
                coroutineScope {
                    var held = false
                    val repeat = launch {
                        delay(400)
                        while (isActive) { held = true; currentStep(); delay(120) }
                    }
                    try {
                        if (tryAwaitRelease() && !held) currentStep()
                    } finally { repeat.cancel() }
                }
            })
        }
        .onKeyEvent { key ->
            if (key.type == KeyEventType.KeyUp && key.key in listOf(Key.Enter, Key.Spacebar)) { currentStep(); true }
            else false
        }.focusable()
        .clearAndSetSemantics {
            role = Role.Button
            contentDescription = description
            onClick { currentStep(); true }
        }, contentAlignment = Alignment.Center) {
        Text(text, color = logInk, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

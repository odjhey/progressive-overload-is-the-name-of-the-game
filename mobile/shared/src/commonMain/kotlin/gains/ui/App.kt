package gains.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gains.core.*
import gains.platform.AppPlatform
import kotlinx.coroutines.delay

internal val Yellow = Color(0xFFF9D72F)
internal val Ink = Color(0xFF191916)
internal val Muted = Color(0xFF56564F)
internal val Rule = Color(0xFFE2E2DB)
internal val Wash = Color(0xFFF7F7F2)
private val appColors = lightColorScheme(
    primary = Yellow, onPrimary = Ink, primaryContainer = Color(0xFFFFF3B5), onPrimaryContainer = Ink,
    secondary = Ink, onSecondary = Color.White, background = Color.White, onBackground = Ink,
    surface = Color.White, onSurface = Ink, surfaceVariant = Wash, onSurfaceVariant = Muted,
    outline = Color(0xFF888881), outlineVariant = Rule, surfaceTint = Color.Transparent,
    error = Color(0xFFAB2923),
)

private enum class Slot { Log, Calendar, Timer, Settings }

typealias SystemBackHandler = @Composable (enabled: Boolean, onBack: () -> Unit) -> Unit

@Composable
fun App(platform: AppPlatform, systemBack: SystemBackHandler = { _, _ -> }) {
    val corner = RoundedCornerShape(5.dp)
    MaterialTheme(colorScheme = appColors, shapes = Shapes(corner, corner, corner, corner, corner)) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                AppBody(platform, systemBack)
            }
        }
    }
}

@Composable
private fun AppBody(platform: AppPlatform, systemBack: SystemBackHandler) {
    val repo = remember(platform) { TrainingRepository(platform) }
    val settings = remember(platform) { DeviceSettings(platform) }
    var loaded by remember(repo) { mutableStateOf(runCatching { repo.load() }) }
    var prefs by remember(settings) { mutableStateOf(runCatching { settings.preferences() }) }
    var clock by remember(settings) { mutableStateOf(runCatching { settings.timer() }) }
    var section by rememberSaveable { mutableStateOf(Slot.Log.name) }
    var showTimer by remember { mutableStateOf(false) }
    var request by remember { mutableStateOf<EntryRequest?>(null) }
    var requestedExercise by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf<TrainingEntry?>(null) }
    var selectedDay by rememberSaveable { mutableStateOf(today()) }
    var feedback by remember { mutableStateOf<String?>(null) }
    val state = loaded.getOrNull()
    val timer = clock.getOrNull()
    val deadline = timer?.deadline
    // Keep the ticker in the clock display so a running rest never redraws the entry form.
    val publish: (LogState) -> Unit = { loaded = Result.success(it) }
    val changeTimer: ((RestTimer) -> RestTimer) -> Unit = { change ->
        clock = runCatching { settings.updateTimer(change) }
        if (clock.isFailure) showTimer = true
    }
    LaunchedEffect(saved, feedback) {
        if (saved != null || feedback != null) {
            delay(6000)
            saved = null
            feedback = null
        }
    }
    systemBack(section != Slot.Log.name && request == null && !showTimer) {
        section = Slot.Log.name
        saved = null
        feedback = null
    }
    Column(Modifier.fillMaxHeight().widthIn(max = 768.dp).fillMaxWidth().safeDrawingPadding()) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                section == Slot.Settings.name -> SettingsScreen(
                    platform, repo, state, prefs, clock,
                    onState = publish,
                    changePrefs = { unit, step -> prefs = runCatching { settings.updatePreferences(unit, step) } },
                    reloadPrefs = { prefs = runCatching { settings.preferences() } },
                    chooseDuration = { seconds -> changeTimer { it.copy(durationSeconds = seconds) } },
                    reload = { loaded = runCatching { repo.load() } },
                    historyError = loaded.exceptionOrNull()?.message,
                    openTimer = { showTimer = true },
                )
                state == null -> Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PageTitle("History unavailable")
                    Text(loaded.exceptionOrNull()?.message ?: "Could not read the saved log.")
                    Action("Reload") { loaded = runCatching { repo.load() } }
                    Action("Open recovery in Settings") { section = Slot.Settings.name }
                }
                section == Slot.Calendar.name -> CalendarScreen(
                    repo, state, selectedDay, { selectedDay = it }, publish, { request = it },
                    { id -> requestedExercise = id; section = Slot.Log.name },
                )
                else -> LogScreen(repo = repo, state = state, onState = publish, onOpenEntry = { request = it },
                    requestedExercise = requestedExercise, onExerciseHandled = { requestedExercise = null },
                    systemBack = systemBack)
            }
        }
        val justSaved = saved
        if (justSaved != null || feedback != null) {
            Row(Modifier.fillMaxWidth().background(Wash).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(if (justSaved != null) "Saved" else feedback.orEmpty(), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                if (justSaved != null) {
                    FlatAction("Edit") { request = EntryRequest(editId = justSaved.id); saved = null }
                    FlatAction("Start rest") { changeTimer { it.startAt(nowMs()) }; saved = null }
                }
                FlatAction("Dismiss") { saved = null; feedback = null }
            }
        }
        HorizontalDivider(color = Rule)
        Row(Modifier.fillMaxWidth()) {
            Slot.entries.forEach { slot ->
                val active = if (slot == Slot.Timer) showTimer else slot.name == section
                Column(
                    Modifier.weight(1f).testTag("nav-" + slot.name).semantics {
                        if (slot == Slot.Timer) contentDescription = "Rest timer"
                    }.selectable(active, role = Role.Tab) {
                        if (slot == Slot.Timer) showTimer = true
                        else { section = slot.name; requestedExercise = null; saved = null; feedback = null }
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.fillMaxWidth().height(3.dp).background(if (active) Yellow else Color.Transparent))
                    Spacer(Modifier.height(7.dp))
                    NavIcon(slot)
                    if (slot == Slot.Timer && deadline != null) TimerValue(deadline, compact = true)
                    else Text(slot.name, fontSize = 12.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                    Spacer(Modifier.height(5.dp))
                }
            }
        }
    }
    if (request != null && state != null) key(request) {
        val defaults = prefs.getOrNull() ?: Preferences()
        EntrySheet(request!!, repo, state, defaults.unit, defaults.weightStep,
            onSaved = { next, entry ->
                publish(next); request = null; saved = entry
                if (section == Slot.Log.name) requestedExercise = entry.exerciseId
                if (section == Slot.Calendar.name) selectedDay = entry.trainingDate
            },
            onDeleted = { next -> publish(next); request = null; feedback = "Entry deleted" },
            onClose = { request = null },
            preferencesWarning = prefs.exceptionOrNull()?.let { "Device preferences could not be read. Check the unit and step before saving. The fallback is kg with a 2.5 step." })
    }
    if (showTimer) RestSheet(clock, { showTimer = false }, changeTimer,
        reload = { clock = runCatching { settings.timer() } },
        reset = { clock = runCatching { settings.saveTimer(RestTimer()) } })
}

@Composable
internal fun Action(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, enabled = enabled, shape = MaterialTheme.shapes.small, contentPadding = PaddingValues(horizontal = 13.dp, vertical = 8.dp)) { Text(label) }
}

@Composable
internal fun FlatAction(label: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    TextButton(onClick, modifier = modifier, enabled = enabled, colors = ButtonDefaults.textButtonColors(contentColor = Ink),
        contentPadding = PaddingValues(horizontal = 8.dp)) { Text(label) }
}

@Composable
internal fun PageTitle(title: String) {
    Text(title, modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold)
}

@Composable
private fun NavIcon(slot: Slot) {
    Canvas(Modifier.size(21.dp)) {
        val u = size.minDimension / 24
        val stroke = Stroke(1.8f * u)
        fun line(x: Int, y: Int, x2: Int, y2: Int) =
            drawLine(Ink, Offset(x * u, y * u), Offset(x2 * u, y2 * u), stroke.width)
        when (slot) {
            Slot.Log -> {
                drawRect(Ink, Offset(4*u, 3*u), Size(16*u,18*u), style = stroke)
                line(7, 8, 17, 8); line(7, 12, 17, 12); line(7, 16, 14, 16)
            }
            Slot.Calendar -> {
                drawRect(Ink, Offset(3*u, 5*u), Size(18*u,16*u), style = stroke)
                line(3, 10, 21, 10); line(8, 2, 8, 7); line(16, 2, 16, 7)
            }
            Slot.Timer -> {
                drawCircle(Ink, 8*u, Offset(12*u, 14*u), style = stroke)
                line(9, 2, 15, 2); line(12, 2, 12, 6); line(12, 14, 15, 10)
            }
            Slot.Settings -> {
                for ((y, x) in listOf(5 to 8, 12 to 16, 19 to 10)) {
                    line(3, y, 21, y); drawCircle(Color.White, 2.6f*u, Offset(x*u,y*u))
                    drawCircle(Ink, 2.6f*u, Offset(x*u,y*u), style = stroke)
                }
            }
        }
    }
}

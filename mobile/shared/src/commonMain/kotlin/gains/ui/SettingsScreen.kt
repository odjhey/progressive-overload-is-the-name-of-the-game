package gains.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gains.core.*
import gains.platform.AppPlatform

private enum class DataFlow { Copy, Paste, Restore, Legacy }

@Composable
internal fun SettingsScreen(
    platform: AppPlatform, repo: TrainingRepository, state: LogState?,
    preferences: Result<Preferences>, timer: Result<RestTimer>, onState: (LogState) -> Unit,
    changePrefs: (String?, Double?) -> Unit, reloadPrefs: () -> Unit, chooseDuration: (Int) -> Unit,
    reload: () -> Unit, historyError: String?, openTimer: () -> Unit,
) {
    var flow by remember { mutableStateOf<DataFlow?>(null) }
    var review by remember { mutableStateOf<RestorePreview?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var unopenedUrl by remember { mutableStateOf<String?>(null) }
    val uriHandler = LocalUriHandler.current
    fun openWebsite(url: String) {
        runCatching { uriHandler.openUri(url) }.onFailure { unopenedUrl = url }
    }
    val fail: (Throwable) -> Unit = { message = it.message ?: "Could not complete the operation." }
    fun export(name: String, make: () -> String) {
        runCatching(make).onFailure(fail).onSuccess { raw ->
            busy = true
            platform.exportJson(name, raw) { result ->
                busy = false
                result.onSuccess { if (it) message = "File exported." }.onFailure(fail)
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().background(Yellow).padding(horizontal = 16.dp, vertical = 10.dp)) { PageTitle("Settings") }
        val pref = preferences.getOrNull()
        if (pref != null) {
            SettingOption("New exercise unit") {
                val units = listOf("kg", "lb", "qty")
                ChoiceRow(units, units.indexOf(pref.unit)) { changePrefs(units[it], null) }
            }
            SettingOption("Weight step") {
                val steps = listOf(1.0, 2.5, 5.0)
                ChoiceRow(listOf("1", "2.5", "5"), steps.indexOf(pref.weightStep)) { changePrefs(null, steps[it]) }
            }
        } else Column(Modifier.padding(horizontal = 16.dp)) {
            Text(preferences.exceptionOrNull()?.message ?: "Preferences unreadable.")
            FlatAction("Reload preferences", onClick = reloadPrefs)
        }
        timer.getOrNull()?.let { rest ->
            val presets = (listOf(60, 90, 120) + rest.durationSeconds).distinct()
            SettingOption("Rest length") {
                ChoiceRow(presets.map { formatTimer(it * 1000L) }, presets.indexOf(rest.durationSeconds)) {
                    chooseDuration(presets[it])
                }
            }
        }
        if (timer.isFailure) {
            SettingLink("Rest timer unavailable", "Open the timer to reload or reset it", true, openTimer)
        }
        SectionTitle("Transfer")
        SettingLink("Copy exercises", "Transfer selected exercises and their history", !busy && !state?.training?.exercises.isNullOrEmpty()) {
            message = null; flow = DataFlow.Copy
        }
        SettingLink("Paste import", "Review and add exercises from the clipboard", !busy && state != null) {
            message = null; flow = DataFlow.Paste
        }
        SectionTitle("Backup and recovery")
        if (state == null) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(historyError ?: "History could not be read. Keep its raw file for recovery.", color = MaterialTheme.colorScheme.error)
                FlatAction("Retry reading history", onClick = reload)
            }
        }
        SettingLink("Export backup", "Save all training and filters to Files", !busy && state != null) {
            state?.let { export("progressive-overload-" + today() + ".json") { repo.backup(it) } }
        }
        SettingLink("Restore backup", "Preview a complete version 2 JSON file", !busy && state != null) {
            state?.let { base ->
                message = null
                busy = true
                platform.importJson { result ->
                    busy = false
                    result.onFailure(fail).onSuccess { raw ->
                        if (raw != null) runCatching { repo.previewRestore(base, raw) }.onFailure(fail)
                            .onSuccess { review = it; flow = DataFlow.Restore }
                    }
                }
            }
        }
        SettingLink("Import original app files", "Review original workouts, tags and filters", !busy && state != null) {
            message = null; flow = DataFlow.Legacy
        }
        SettingLink("Export raw history", "Save the stored data exactly as read", !busy) {
            busy = true
            platform.exportRawHistory("progressive-overload-raw.json") { result ->
                busy = false
                result.onFailure(fail).onSuccess { if (it) message = "Raw history exported." }
            }
        }
        if (message != null) Text(message.orEmpty(), Modifier.padding(16.dp))
        SectionTitle("Offline Progressive Overload")
        Text("Works offline. Your log stays on this device. Keep a backup outside the app.",
            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 20.dp), color = Muted)
        SettingLink("Privacy policy", "How the app handles your data", true) {
            openWebsite("https://overload.odjhey.com/privacy/")
        }
        SettingLink("Support", "Get help or contact the developer", true) {
            openWebsite("https://overload.odjhey.com/support/")
        }
    }
    unopenedUrl?.let { url ->
        AlertDialog(
            onDismissRequest = { unopenedUrl = null },
            title = { Text("Could not open a browser") },
            text = { SelectionContainer { Text(url) } },
            confirmButton = { TextButton(onClick = { unopenedUrl = null }) { Text("Close") } },
        )
    }
    if (state != null) {
        val inspectSaved = {
            flow = null
            review = null
            reload()
            message = "Check the current log before importing again."
        }
        val done: (LogState) -> Unit = {
            onState(it); flow = null; review = null; message = "Saved and verified."
        }
        when (flow) {
            DataFlow.Copy -> CopySheet(platform, repo, state) { flow = null }
            DataFlow.Paste -> PasteSheet(platform, repo, state, done, inspectSaved) { flow = null }
            DataFlow.Legacy -> LegacySheet(platform, repo, state, { review = it; flow = DataFlow.Restore }) { flow = null }
            DataFlow.Restore -> review?.let { RestoreSheet(platform, repo, it, done, inspectSaved) { flow = null; review = null } }
            null -> Unit
        }
    }
}

@Composable
private fun SettingOption(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp)) {
        Text(title, fontSize = 14.sp, color = Muted, modifier = Modifier.padding(bottom = 5.dp))
        content()
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, Modifier.semantics { heading() }.padding(start = 16.dp, top = 19.dp, bottom = 8.dp),
        fontSize = 17.sp, fontWeight = FontWeight.Bold)
    HorizontalDivider(color = Rule)
}

@Composable
private fun SettingLink(label: String, description: String, enabled: Boolean, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = click)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.SemiBold, color = if (enabled) Ink else Muted)
            Text(description, color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        Text("›", Modifier.clearAndSetSemantics {}, color = Muted, fontSize = 20.sp)
    }
    HorizontalDivider(color = Rule)
}

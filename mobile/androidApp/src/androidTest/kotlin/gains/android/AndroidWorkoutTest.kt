package gains.android

import android.app.Activity
import android.content.Intent
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.util.UUID
import java.util.regex.Pattern

@RunWith(AndroidJUnit4::class)
class AndroidWorkoutTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private lateinit var activity: Activity

    @Before
    fun launch() {
        val context = instrumentation.targetContext
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        activity = instrumentation.startActivitySync(intent)
        waitFor(By.desc("Search or add exercise"))
    }

    @After
    fun close() {
        instrumentation.runOnMainSync { activity.finish() }
    }

    private fun waitFor(selector: BySelector): UiObject2 {
        device.wait(Until.findObject(selector), 10_000)?.let { return it }
        val cache = instrumentation.targetContext.cacheDir
        device.dumpWindowHierarchy(File(cache, "failed-screen.xml"))
        device.takeScreenshot(File(cache, "failed-screen.png"))
        throw AssertionError("Missing Android control $selector")
    }

    private fun editable(label: String): UiObject2 {
        val description = waitFor(By.desc(label))
        return generateSequence(description) { it.parent }
            .first { it.className == "android.widget.EditText" }
    }

    private fun tapText(text: String) {
        waitFor(By.text(text)).click()
    }

    private fun leaveDraft(load: String) {
        device.pressBack()
        val dialog = By.text("Discard changes?")
        if (!device.wait(Until.hasObject(dialog), 1_500)) {
            // The IME consumes Back first when rotation restores field focus.
            assertEquals(load, editable("Group 1 load").text)
            device.pressBack()
        }
        waitFor(dialog)
    }

    @Test
    fun changedDraftSurvivesBackAndRepeatSavesAnotherEntry() {
        val name = "Front squat " + UUID.randomUUID().toString().take(5)
        editable("Search or add exercise").text = name
        tapText("Create “$name”")
        waitFor(By.descStartsWith("Plus ")).click()
        val load = editable("Group 1 load").text
        try {
            device.setOrientationLeft()
            assertTrue(device.displayWidth > device.displayHeight)
            device.setOrientationNatural()
            assertEquals(load, editable("Group 1 load").text)
        } finally {
            device.unfreezeRotation()
        }
        leaveDraft(load)
        tapText("Keep editing")
        assertEquals(load, editable("Group 1 load").text)
        tapText("Save")

        val repeats = By.descStartsWith("Repeat $name from ")
        waitFor(repeats).click()
        waitFor(By.descStartsWith("Plus ")).click()
        tapText("Save")
        assertTrue(device.wait(Until.hasObject(By.text("2 entries")), 10_000))
        assertEquals(2, device.findObjects(repeats).size)
        waitFor(repeats).click()
        waitFor(By.descStartsWith("Plus ")).click()
        leaveDraft(editable("Group 1 load").text)
        tapText("Discard")
        waitFor(By.text("2 entries"))

        close()
        launch()
        waitFor(By.clazz("android.widget.TextView").text(name)).click()
        assertEquals(2, device.wait(Until.findObjects(repeats), 10_000).size)
        device.pressBack()
        waitFor(By.desc("Search or add exercise"))
    }

    private fun storedAttendance(date: String): Boolean {
        val file = File(instrumentation.targetContext.filesDir, "training-v2.json")
        if (!file.exists()) return false
        val workouts = JSONObject(file.readText()).getJSONObject("training").getJSONArray("workouts")
        return (0 until workouts.length()).any { index ->
            val workout = workouts.getJSONObject(index)
            workout.getString("trainingDate") == date && workout.optBoolean("attendanceConfirmed")
        }
    }

    @Test
    fun calendarAndRestReturnThroughSystemBack() {
        tapText("Calendar")
        waitFor(By.desc("Go to today")).click()
        val date = LocalDate.now().toString()
        val original = storedAttendance(date)
        for (expected in listOf(!original, original)) {
            val before = if (expected) "Trained" else "✓ Trained"
            val after = if (expected) "✓ Trained" else "Trained"
            val label = waitFor(By.clazz("android.widget.TextView").text(before))
            device.click(label.visibleCenter.x, label.visibleCenter.y)
            val deadline = SystemClock.uptimeMillis() + 10_000
            while (storedAttendance(date) != expected && SystemClock.uptimeMillis() < deadline) {
                SystemClock.sleep(50)
            }
            assertEquals(expected, storedAttendance(date))

            // Revisit the day so the check also covers the persisted UI state.
            tapText("Log")
            waitFor(By.desc("Search or add exercise"))
            tapText("Calendar")
            waitFor(By.clazz("android.widget.TextView").text(after))
        }

        waitFor(By.desc("Rest timer")).click()
        waitFor(By.desc("Start 1:00 rest timer")).click()
        tapText("+30 s")
        device.pressBack()
        waitFor(By.desc("Rest timer")).click()
        waitFor(By.text("Restart"))
        tapText("Stop")
        waitFor(By.text("Start"))
    }

    @Test
    fun copiedExercisePreviewsExistingEntryWithoutDuplicatingIt() {
        val name = "Carry " + UUID.randomUUID().toString().take(5)
        editable("Search or add exercise").text = name
        tapText("Create “$name”")
        tapText("Save")
        waitFor(By.descStartsWith("Repeat $name from "))
        tapText("Settings")
        tapText("Copy exercises")
        tapText(name)
        tapText("Copy to clipboard")
        waitFor(By.textStartsWith("Copied."))
        tapText("Close")
        tapText("Paste import")
        tapText("Paste from clipboard")
        tapText("Preview merge")
        waitFor(By.textStartsWith("Already here: 1."))
        tapText("Merge into log")
        tapText("Log")
        waitFor(By.clazz("android.widget.TextView").text(name)).click()
        waitFor(By.text("1 entry"))
    }

    @Test
    fun cancelBothDocumentPickersAndContinueLogging() {
        tapText("Settings")
        for (label in listOf("Export backup", "Restore backup")) {
            val row = By.text(label)
            if (!device.hasObject(row)) {
                device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4,
                    device.displayWidth / 2, device.displayHeight / 3, 25)
            }
            waitFor(row).click()
            assertTrue(device.wait(Until.hasObject(By.pkg(Pattern.compile(".+\\.documentsui"))), 10_000))
            device.pressBack()
            waitFor(By.text("Log"))
        }
        tapText("Log")
        waitFor(By.desc("Search or add exercise"))
    }
}

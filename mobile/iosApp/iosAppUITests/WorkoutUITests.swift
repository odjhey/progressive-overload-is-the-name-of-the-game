import XCTest
import UIKit

final class WorkoutUITests: XCTestCase {
    private var app: XCUIApplication!

    override func setUpWithError() throws {
        continueAfterFailure = false
        app = XCUIApplication()
        app.launch()
    }

    override func tearDown() {
        if testRun?.failureCount ?? 0 > 0 {
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = "App accessibility hierarchy"
            tree.lifetime = .keepAlways
            add(tree)
        }
        super.tearDown()
    }

    private func named(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(
            NSPredicate(format: "label == %@ OR identifier == %@", label, label)
        ).firstMatch
    }

    private func beginning(_ prefix: String) -> XCUIElement {
        app.descendants(matching: .any).matching(
            NSPredicate(format: "label BEGINSWITH %@", prefix)
        ).firstMatch
    }

    private func tap(_ element: XCUIElement, file: StaticString = #filePath, line: UInt = #line) {
        XCTAssertTrue(element.waitForExistence(timeout: 12), "Missing element: \(element)", file: file, line: line)
        element.tap()
    }

    private func screenshot(_ name: String) {
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    func testRecordRepeatAndRelaunch() throws {
        let name = "Front squat " + String(UUID().uuidString.prefix(5))
        let search = named("Search or add exercise")
        tap(search)
        if named("Clear search").exists { tap(named("Clear search")); tap(search) }
        search.typeText(name)
        tap(beginning("Create “" + name))
        tap(named("Plus 2.5 weight"))
        screenshot("Entry editor")
        tap(named("Save"))
        tap(beginning("Repeat " + name + " from "))
        tap(named("Plus 2.5 weight"))
        tap(named("Save"))
        app.terminate()
        app.launch()
        tap(beginning(name))
        XCTAssertTrue(beginning("Repeat " + name + " from ").waitForExistence(timeout: 10))
        let rows = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Repeat " + name + " from "))
        XCTAssertEqual(rows.count, 2)
        screenshot("Saved exercise history")
    }

    func testCalendarAttendanceAndRestControls() throws {
        tap(named("nav-Calendar"))
        tap(named("Previous month"))
        let mark = named("calendar-attendance")
        XCTAssertTrue(mark.waitForExistence(timeout: 12))
        if mark.isSelected || mark.label.contains("✓") { tap(mark) }
        tap(mark)
        XCTAssertTrue(mark.isSelected || mark.label.contains("✓"))
        screenshot("Calendar attendance")
        tap(mark)
        tap(named("nav-Timer"))
        tap(named("Start 1:00 rest timer"))
        XCTAssertTrue(named("Restart").waitForExistence(timeout: 10))
        tap(named("+30 s"))
        tap(named("Close"))
        app.terminate()
        app.launch()
        tap(named("nav-Timer"))
        XCTAssertTrue(named("Restart").waitForExistence(timeout: 10))
        screenshot("Rest timer")
        tap(named("Stop"))
        XCTAssertTrue(named("Start").waitForExistence(timeout: 10))
    }

    func testClipboardMergeKeepsExistingEntries() throws {
        let prefix = "clipboard-" + UUID().uuidString
        let name = "Kettlebell " + String(prefix.suffix(5))
        let group: [String: Any] = ["id": prefix + "-g", "sets": 2, "reps": 8, "weight": 16, "unit": "kg"]
        let entry: [String: Any] = ["id": prefix + "-entry", "exerciseId": prefix, "groups": [group],
                                    "trainingDate": "2024-02-29", "recordedAt": NSNull(), "notes": "Paused"]
        let training: [String: Any] = ["version": 2, "revision": 0, "workouts": [],
                                       "exercises": [["id": prefix, "name": name, "tags": ["Pull"]]], "entries": [entry]]
        let transfer: [String: Any] = ["format": "progressive-overload-transfer", "version": 1,
                                       "exportedAt": "2024-03-01T00:00:00Z", "training": training]
        let json = try JSONSerialization.data(withJSONObject: transfer)
        UIPasteboard.general.string = String(decoding: json, as: UTF8.self)
        tap(named("nav-Settings"))
        tap(beginning("Paste import"))
        tap(named("Paste from clipboard"))
        let allow = app.buttons["Allow Paste"]
        if allow.waitForExistence(timeout: 2) { allow.tap() }
        tap(named("Preview merge"))
        XCTAssertTrue(beginning("Add 1 entry").waitForExistence(timeout: 5))
        tap(named("Merge into log"))
        tap(beginning("Paste import"))
        tap(named("Paste from clipboard"))
        if allow.waitForExistence(timeout: 2) { allow.tap() }
        tap(named("Preview merge"))
        XCTAssertTrue(beginning("Already here: 1").waitForExistence(timeout: 5))
        screenshot("Clipboard merge preview")
        tap(named("Close"))
    }
}

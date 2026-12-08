import UIKit
import XCTest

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
        let attachment = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    private func createEntry(_ name: String, captureEditor: Bool = false) {
        let search = app.textViews.matching(NSPredicate(format: "label BEGINSWITH %@", "Search or add exercise")).firstMatch
        if named("Clear search").exists { tap(named("Clear search")) }
        tap(search)
        app.typeText(name)
        tap(beginning("Create “" + name))
        tap(beginning("Plus "))
        if captureEditor { screenshot("Entry editor") }
        tap(named("Save"))
    }

    func testRecordRepeatAndRelaunch() throws {
        let name = "Front squat " + String(UUID().uuidString.prefix(5))
        createEntry(name, captureEditor: true)
        tap(beginning("Repeat " + name + " from "))
        tap(beginning("Plus "))
        tap(named("Save"))
        app.terminate()
        app.launch()
        tap(beginning(name))
        XCTAssertTrue(beginning("Repeat " + name + " from ").waitForExistence(timeout: 10))
        let rows = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Repeat " + name + " from "))
        XCTAssertEqual(rows.count, 2)
        screenshot("Saved exercise history")

        if UIDevice.current.userInterfaceIdiom == .pad {
            XCUIDevice.shared.orientation = .landscapeLeft
            defer { XCUIDevice.shared.orientation = .portrait }
            let landscape = XCTNSPredicateExpectation(
                predicate: NSPredicate { _, _ in self.app.frame.width > self.app.frame.height },
                object: nil
            )
            XCTAssertEqual(XCTWaiter.wait(for: [landscape], timeout: 10), .completed)
            XCTAssertTrue(named("nav-Settings").isHittable)
            let log = named("nav-Log").frame
            let settings = named("nav-Settings").frame
            XCTAssertLessThanOrEqual(settings.maxX - log.minX, 769)
            XCTAssertEqual(log.minX - app.frame.minX, app.frame.maxX - settings.maxX, accuracy: 2)
            XCTAssertEqual(rows.count, 2)
            screenshot("Landscape iPad history")
        }
    }

    func testCalendarAttendanceAndRestControls() throws {
        tap(named("nav-Calendar"))
        tap(beginning("Previous month"))
        let mark = named("calendar-attendance")
        XCTAssertTrue(mark.waitForExistence(timeout: 12))
        if mark.isSelected || mark.label.contains("✓") { tap(mark) }
        tap(mark)
        XCTAssertTrue(mark.isSelected || mark.label.contains("✓"))
        screenshot("Calendar attendance")
        tap(mark)
        tap(named("nav-Timer"))
        tap(beginning("Start 1:00 rest timer"))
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
        let name = "A transfer " + String(UUID().uuidString.prefix(8))
        createEntry(name)
        tap(named("nav-Settings"))
        tap(beginning("Copy exercises"))
        let choice = app.descendants(matching: .any).matching(
            NSPredicate(format: "label == %@ AND elementType != %d", name, XCUIElement.ElementType.staticText.rawValue)
        ).firstMatch
        tap(choice)
        let copy = named("Copy to clipboard")
        if !copy.isHittable { app.swipeUp() }
        tap(copy)
        XCTAssertTrue(beginning("Copied.").waitForExistence(timeout: 5))
        tap(named("Close"))

        // Remove only this test's entry. Its exported copy stays on the app's
        // own pasteboard, exercising import without a cross-app consent sheet.
        tap(named("nav-Log"))
        tap(beginning("Edit " + name + " from "))
        tap(named("Delete entry"))
        tap(named("Delete"))
        tap(named("nav-Settings"))
        tap(beginning("Paste import"))
        tap(named("Paste from clipboard"))
        tap(named("Preview merge"))
        XCTAssertTrue(beginning("Add 1 entry").waitForExistence(timeout: 5))
        tap(named("Merge into log"))
        tap(beginning("Paste import"))
        tap(named("Paste from clipboard"))
        tap(named("Preview merge"))
        XCTAssertTrue(beginning("Already here: 1").waitForExistence(timeout: 5))
        screenshot("Clipboard merge preview")
        tap(named("Close"))
    }
}

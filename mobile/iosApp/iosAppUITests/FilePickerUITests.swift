import XCTest

final class FilePickerUITests: XCTestCase {
    private let app = XCUIApplication()

    override func setUp() {
        super.setUp()
        continueAfterFailure = false
        app.launch()
    }

    override func tearDown() {
        if testRun?.failureCount ?? 0 > 0 {
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = "Files accessibility hierarchy"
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

    private func startsWith(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH %@", label)).firstMatch
    }

    private func tap(_ element: XCUIElement, file: StaticString = #filePath, line: UInt = #line) {
        XCTAssertTrue(element.waitForExistence(timeout: 12), "Could not find \(element)", file: file, line: line)
        element.tap()
    }

    private func saveInFiles() {
        let header = app.navigationBars.firstMatch
        let save = app.buttons["Save"]
        XCTAssertTrue(save.waitForExistence(timeout: 30))
        save.tap()
        let replace = app.buttons["Replace"]
        // The file provider can still be writing after the Save or Replace tap returns.
        let decision = XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in
            !header.exists || (replace.exists && replace.isHittable)
        }, object: nil)
        XCTAssertEqual(XCTWaiter.wait(for: [decision], timeout: 60), .completed)
        if replace.exists { replace.tap() }
        XCTAssertTrue(header.waitForNonExistence(timeout: 60))
    }

    private func cancelInFiles() {
        let header = app.navigationBars.firstMatch
        XCTAssertTrue(header.waitForExistence(timeout: 20))
        // Both native pickers support dragging the sheet down from any remembered folder.
        let top = header.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0))
        let bottom = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.9))
        top.press(forDuration: 0.05, thenDragTo: bottom)
        XCTAssertTrue(header.waitForNonExistence(timeout: 12))
    }

    private func openSetting(_ title: String) {
        let row = startsWith(title)
        // Compose can expose a partially clipped row behind the fixed tab bar.
        if !row.exists || !row.isHittable || row.frame.maxY > app.frame.maxY - 80 {
            app.swipeUp()
        }
        tap(row)
    }

    func testCancelFilePickersReturnsToSettings() {
        tap(named("nav-Settings"))
        openSetting("Export backup")
        cancelInFiles()
        openSetting("Restore backup")
        cancelInFiles()
        XCTAssertTrue(startsWith("Export backup").waitForExistence(timeout: 5))
    }

    func testRestoreExportedBackupAfterSavingDestination() {
        tap(named("nav-Calendar"))
        tap(named("Go to today"))
        let attendance = named("calendar-attendance")
        XCTAssertTrue(attendance.waitForExistence(timeout: 12))
        if attendance.isSelected || attendance.label.contains("✓") { tap(attendance) }
        tap(attendance)
        tap(named("nav-Settings"))
        openSetting("Export backup")
        saveInFiles()

        tap(named("nav-Calendar"))
        tap(attendance)
        tap(named("nav-Settings"))
        openSetting("Restore backup")
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = "yyyy-MM-dd"
        let filename = "progressive-overload-" + formatter.string(from: Date())
        let backup = startsWith(filename)
        if !backup.waitForExistence(timeout: 3) {
            let browse = named("Browse")
            if browse.exists { browse.tap() }
            if !backup.waitForExistence(timeout: 2) {
                let local = named("On My iPhone")
                if local.exists { local.tap() }
            }
        }
        tap(backup)
        let confirm = named("Confirm replacement")
        XCTAssertTrue(confirm.waitForExistence(timeout: 12))
        tap(startsWith("Replace the training and filters"))
        XCTAssertFalse(confirm.isEnabled)
        tap(startsWith("Save current backup to Files"))
        saveInFiles()
        tap(confirm)
        tap(named("nav-Calendar"))
        XCTAssertTrue(attendance.waitForExistence(timeout: 12))
        XCTAssertTrue(attendance.isSelected || attendance.label.contains("✓"))
        tap(attendance)
    }
}

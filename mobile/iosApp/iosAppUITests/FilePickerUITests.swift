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

    private func setSearch(_ value: String) {
        let clear = named("Clear search")
        if clear.exists { tap(clear) }
        let search = named("Search or add exercise")
        tap(search)
        search.typeText(value)
        XCTAssertTrue(startsWith("Create “" + value).waitForExistence(timeout: 5))
        tap(named("nav-Settings"))
    }

    private func saveInFiles() {
        tap(app.buttons["Save"])
        let replace = app.buttons["Replace"]
        if replace.waitForExistence(timeout: 1) { replace.tap() }
    }

    func testCancelFilePickersReturnsToSettings() {
        tap(named("nav-Settings"))
        tap(startsWith("Export backup"))
        tap(app.buttons["Cancel"])
        tap(startsWith("Restore backup"))
        tap(app.buttons["Cancel"])
        XCTAssertTrue(startsWith("Export backup").waitForExistence(timeout: 5))
    }

    func testRestoreExportedBackupAfterSavingDestination() {
        let id = String(UUID().uuidString.prefix(8))
        let original = "Backup " + id
        let newer = "Newer " + id
        setSearch(original)
        tap(startsWith("Export backup"))
        saveInFiles()
        XCTAssertTrue(startsWith("File exported.").waitForExistence(timeout: 12))

        tap(named("nav-Log"))
        setSearch(newer)
        tap(startsWith("Restore backup"))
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
        tap(named("nav-Log"))
        XCTAssertTrue(startsWith("Create “" + original).waitForExistence(timeout: 12))
    }
}

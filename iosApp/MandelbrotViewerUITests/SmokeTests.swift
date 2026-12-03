import XCTest

/// Walks the app's main screens once and photographs each one.
///
/// There is no Mac and no interactive Simulator: this test and its artifacts are how the iOS app is
/// looked at. Every step leaves a numbered screenshot - in the result bundle, and as a PNG in
/// $SCREENSHOT_DIR when the workflow sets it (TEST_RUNNER_SCREENSHOT_DIR) - and a step that cannot
/// find its control also leaves the accessibility tree it searched, so the next run can be fixed
/// from the artifacts alone. The walk carries on past a failure to photograph as much as it can.
///
/// Each screenshot is taken only once something that exists on that screen alone is visible
/// (`expect`): a tap returns before the new screen has been drawn, and a photograph taken then
/// shows the screen being left.
///
/// The labels are the English strings (the app is launched in English). Compose maps a Text or a
/// Button's content description to the accessibility label, so the strings file is the reference.
final class SmokeTests: XCTestCase {
    private var app: XCUIApplication!
    private var step = 0

    override func setUpWithError() throws {
        continueAfterFailure = true

        app = XCUIApplication()
        app.launchArguments += ["-AppleLanguages", "(en)", "-AppleLocale", "en_US"]
        app.launch()
    }

    /// The screens in the order a first-time user meets them, and the two exports end to end: a
    /// picture through the PNG writer and a short zoom through AVAssetWriter, each watched in the
    /// queue until it is done and then found under Exports.
    func testWalkThroughTheMainScreens() {
        // The viewer, once the first frame is drawn.
        expect("Colours", timeout: 30)
        sleep(3)
        shot("viewer")
        dumpTree("viewer")

        tap("Colours")
        expect("Colour density")
        shot("colours")
        dismissSheet()

        tap("Julia sets")
        expect("Classic parameters")
        shot("julia-sets")
        dismissSheet()

        tap("Places")
        expect("Landmarks")
        shot("places")
        tap("Back")

        tap("More")
        expect("Create image")
        shot("more-menu")
        dumpTree("more-menu")

        // A picture, the smallest size, through the queue.
        tap("Create image")
        expect("Add to queue")
        shot("create-image")
        tap("HD")
        tap("Add to queue")
        openQueue()
        waitForDone("picture")
        shot("queue-picture-done")
        dumpTree("queue")
        // Cleared, so the zoom's "Done" below is the zoom's and not the picture's.
        tap("Clear finished")
        tap("Back")

        // A zoom: five seconds at 24 fps at 1280 x 720, through the queue.
        tap("More")
        tap("Create animation")
        expect("Zoom animation")
        shot("animation")
        dumpTree("animation")
        tap("5 s")
        tap("24 fps")
        // The animation screen names its sizes by their pixels.
        tap("1280 × 720")
        shot("animation-chosen")
        tap("Add to queue")
        openQueue()
        waitForDone("zoom", timeout: 600)
        shot("queue-zoom-done")
        tap("Back")
        tapIfPresent("Back")

        tap("More")
        tap("Exports")
        expect("Exports")
        sleep(2)
        shot("exports")
        dumpTree("exports")
        tap("Back")

        tap("More")
        tap("Theory")
        expect("In brief")
        shot("theory")
        tap("In brief")
        sleep(2)
        shot("theory-in-brief")
        tap("Back")
        tap("Back")

        tap("More")
        tap("About")
        expect("Legal")
        shot("about")
        // The App Store set, bundled with the iPhone app.
        tap("Privacy policy")
        sleep(2)
        shot("privacy-policy")
        tap("Back")
        tap("Permissions")
        // The Permissions entry is the bundled Permissions document.
        expect("Asked from you")
        shot("permissions")
        tap("Back")
        tap("Back")
        shot("back-at-viewer")
    }

    // MARK: - App-specific steps

    /// A modal bottom sheet closes on a tap on the dimmed area above it.
    private func dismissSheet() {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.08)).tap()
        sleep(1)
    }

    /// The queue, through the snackbar's "Show" if it is still up, through the menu if not.
    private func openQueue() {
        if expectContaining("Added to the queue", timeout: 5) {
            tap("Show")
        } else {
            tap("More")
            tap("Export queue")
        }
        expect("Hold the queue")
    }

    /// Waits for a job in the queue to say Done; a failure is photographed with its message.
    private func waitForDone(_ what: String, timeout: TimeInterval = 180, file: StaticString = #filePath, line: UInt = #line) {
        let done = app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", "Done")).firstMatch
        if !done.waitForExistence(timeout: timeout) {
            XCTFail("The \(what) export did not finish within \(Int(timeout)) s", file: file, line: line)
            shot("not-done-\(what)")
            dumpTree("not-done-\(what)")
        }
    }

    private func tapIfPresent(_ label: String) {
        let element = find(label, last: false)
        if element.waitForExistence(timeout: 2), element.isHittable { element.tap() }
    }

    // MARK: - Helpers

    /// Taps the element labelled [label] - a button if there is one, any element otherwise -
    /// scrolling down to find it if it is off screen.
    private func tap(_ label: String, last: Bool = false, file: StaticString = #filePath, line: UInt = #line) {
        for _ in 0..<5 {
            let element = find(label, last: last)
            if element.waitForExistence(timeout: 5), element.isHittable {
                element.tap()
                return
            }
            app.swipeUp()
        }
        XCTFail("No tappable element labelled \"\(label)\"", file: file, line: line)
        shot("missing-\(label)")
        dumpTree("missing-\(label)")
    }

    /// Waits until an element labelled [label] exists - the sign that a screen has been drawn.
    /// Scrolling is not tried: what is waited for is near the top of its screen.
    private func expect(_ label: String, timeout: TimeInterval = 10, file: StaticString = #filePath, line: UInt = #line) {
        let element = app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label)).firstMatch
        if !element.waitForExistence(timeout: timeout) {
            XCTFail("Nothing labelled \"\(label)\" appeared", file: file, line: line)
            dumpTree("missing-\(label)")
        }
    }

    private func expectContaining(_ text: String, timeout: TimeInterval) -> Bool {
        app.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS %@", text))
            .firstMatch
            .waitForExistence(timeout: timeout)
    }

    private func find(_ label: String, last: Bool) -> XCUIElement {
        let predicate = NSPredicate(format: "label == %@", label)
        let buttons = app.buttons.matching(predicate)
        let query = buttons.count > 0 ? buttons : app.descendants(matching: .any).matching(predicate)
        if last, query.count > 1 {
            return query.element(boundBy: query.count - 1)
        }
        return query.firstMatch
    }

    private func shot(_ name: String) {
        step += 1
        let title = String(format: "%02ld-", step) + name
        let screenshot = XCUIScreen.main.screenshot()
        let attachment = XCTAttachment(screenshot: screenshot)
        attachment.name = title
        attachment.lifetime = .keepAlways
        add(attachment)
        save(screenshot.pngRepresentation, as: title + ".png")
    }

    /// The accessibility hierarchy as XCUITest sees it - what to read when a label is not found.
    private func dumpTree(_ name: String) {
        let tree = app.debugDescription
        let attachment = XCTAttachment(string: tree)
        attachment.name = "tree-" + name
        attachment.lifetime = .keepAlways
        add(attachment)
        save(Data(tree.utf8), as: "tree-" + name + ".txt")
    }

    private func save(_ data: Data, as fileName: String) {
        guard let dir = ProcessInfo.processInfo.environment["SCREENSHOT_DIR"], !dir.isEmpty else { return }
        let directory = URL(fileURLWithPath: dir, isDirectory: true)
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        try? data.write(to: directory.appendingPathComponent(fileName))
    }
}

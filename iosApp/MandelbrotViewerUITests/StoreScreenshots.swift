import XCTest

/// The App Store screenshots: the same five screens in every language, photographed on whichever
/// Simulator the workflow boots (the 6.9" and 6.3" iPhones and the 13" iPad).
///
/// Runs only when the "screenshots" job of ios-simulator.yml sets SHOTS_LANG (through
/// TEST_RUNNER_SHOTS_LANG); in the ordinary test run it skips itself. The app is installed fresh
/// for every language, so each walk starts from the default view with nothing saved, and saves
/// two places of its own on the way - the Places screen then shows the app in use.
///
/// A fractal is photographed only once it has finished rendering: no reference orbit being
/// computed, no progress bar, and the screen unchanged across several looks. The labels are the
/// app's own strings (composeResources values, values-de, values-ru), copied below.
final class StoreScreenshots: XCTestCase {
    private var app: XCUIApplication!
    private var language = ""
    private var labels: [String: String] = [:]

    private static let strings: [String: [String: String]] = [
        "en": [
            "colours": "Colours",
            "places": "Places",
            "julia": "Julia sets",
            "more": "More",
            "theory": "Theory",
            "back": "Back",
            "landmarks": "Landmarks",
            "deep": "Deep dive (10^100)",
            "tripleSpiral": "Triple Spiral Valley",
            "seahorse": "Seahorse Valley",
            "elephant": "Elephant Valley",
            "saveThisView": "Save this view",
            "save": "Save",
            "colourDensity": "Colour density",
            "classicParameters": "Classic parameters",
            "douadyRabbit": "Douady rabbit",
            "dragon": "Dragon",
            "galaxy": "Galaxy",
            "backToMandelbrot": "Back to the Mandelbrot set",
            "createAnimation": "Create animation",
            "zoomAnimation": "Zoom animation",
            "inBrief": "In brief",
            "twilight": "Twilight",
            "ember": "Ember",
            "ice": "Ice",
            "rainbow": "Rainbow",
            "classic": "Classic",
            "hideInfo": "Hide info box",
            "savedByYou": "Saved by you",
            "exportQueue": "Export queue",
            "createImage": "Create image",
        ],
        "de": [
            "colours": "Farben",
            "places": "Orte",
            "julia": "Julia-Mengen",
            "more": "Mehr",
            "theory": "Theorie",
            "back": "Zurück",
            "landmarks": "Bekannte Orte",
            "deep": "Tiefer Tauchgang (10^100)",
            "tripleSpiral": "Dreifachspirale",
            "seahorse": "Seepferdchental",
            "elephant": "Elefantental",
            "saveThisView": "Diese Ansicht speichern",
            "save": "Speichern",
            "colourDensity": "Farbdichte",
            "classicParameters": "Klassische Parameter",
            "douadyRabbit": "Douady-Hase",
            "dragon": "Drache",
            "galaxy": "Galaxie",
            "backToMandelbrot": "Zurück zur Mandelbrot-Menge",
            "createAnimation": "Animation erstellen",
            "zoomAnimation": "Zoom-Animation",
            "inBrief": "Kurz gefasst",
            "twilight": "Dämmerung",
            "ember": "Glut",
            "ice": "Eis",
            "rainbow": "Regenbogen",
            "classic": "Klassisch",
            "hideInfo": "Infofeld ausblenden",
            "savedByYou": "Selbst gespeichert",
            "exportQueue": "Export-Warteschlange",
            "createImage": "Bild erstellen",
        ],
        "ru": [
            "colours": "Цвета",
            "places": "Места",
            "julia": "Множества Жюлиа",
            "more": "Ещё",
            "theory": "Теория",
            "back": "Назад",
            "landmarks": "Известные места",
            "deep": "Глубокое погружение (10^100)",
            "tripleSpiral": "Тройная спираль",
            "seahorse": "Долина морских коньков",
            "elephant": "Долина слонов",
            "saveThisView": "Сохранить этот вид",
            "save": "Сохранить",
            "colourDensity": "Плотность цвета",
            "classicParameters": "Классические параметры",
            "douadyRabbit": "Кролик Дуади",
            "dragon": "Дракон",
            "galaxy": "Галактика",
            "backToMandelbrot": "Назад к множеству Мандельброта",
            "createAnimation": "Создать анимацию",
            "zoomAnimation": "Анимация приближения",
            "inBrief": "Кратко",
            "twilight": "Сумерки",
            "ember": "Угли",
            "ice": "Лёд",
            "rainbow": "Радуга",
            "classic": "Классика",
            "hideInfo": "Скрыть информационную панель",
            "savedByYou": "Сохранённые вами",
            "exportQueue": "Очередь экспорта",
            "createImage": "Создать изображение",
        ],
    ]
    private static let locales = ["en": "en_US", "de": "de_DE", "ru": "ru_RU"]
    private static let computingOrbit = [
        "en": "Computing reference orbit…",
        "de": "Referenzbahn wird berechnet…",
        "ru": "Вычисление опорной орбиты…",
    ]

    override func setUpWithError() throws {
        let env = ProcessInfo.processInfo.environment
        guard let lang = env["SHOTS_LANG"], !lang.isEmpty else {
            throw XCTSkip("store screenshots are taken by the screenshots job only (SHOTS_LANG unset)")
        }
        guard let strings = Self.strings[lang] else {
            XCTFail("no labels for language \(lang)")
            return
        }
        continueAfterFailure = true
        language = lang
        labels = strings
        app = XCUIApplication()
        app.launchArguments += ["-AppleLanguages", "(\(lang))", "-AppleLocale", Self.locales[lang] ?? "en_US"]
        app.launch()
    }

    func testStoreScreenshots() {
        expect(l("colours"), timeout: 120)
        waitForRender("start")

        // Two saved places of the user's own, for the Places screen: Triple Spiral Valley and
        // the deep dive, each saved under the name the app suggests (its magnification). A
        // landmark opens in the viewer at once, so every save is made from the Places screen.
        openPlaces()
        tapRow(l("tripleSpiral"))
        waitForRender("triple-spiral")
        openPlaces()
        savePlace()
        tapRow(l("deep"))
        waitForRender("deep", timeout: 1200)
        shot("01-deep")

        // The zoom animation from the whole set down to the deep dive: the one zoom whose depth
        // warning is true (before the speed benchmark has run, the screen shows it for any zoom).
        tap(l("more"))
        tap(l("createAnimation"))
        expect(l("zoomAnimation"))
        waitForStable("animation", timeout: 300)
        shot("04-animation")
        tap(l("back"))
        sleep(2)

        openPlaces()
        savePlace()
        // The thumbnails are drawn by the same engine; the deep one needs its own orbit.
        waitForStable("places", timeout: 600)
        shot("05-places")

        // Seahorse Valley, recoloured live in the Colours sheet.
        tapRow(l("seahorse"))
        waitForRender("seahorse")
        tap(l("colours"))
        expect(l("colourDensity"))
        tapRow(l("twilight"))
        sleep(3)
        shot("03-colours")

        // The Julia set of the Douady rabbit, in Ember.
        tapRow(l("ember"))
        sleep(1)
        dismissSheet()
        tap(l("julia"))
        expect(l("classicParameters"))
        tapRow(l("douadyRabbit"))
        waitForRender("julia")
        shot("02-julia")
    }

    // MARK: - Steps

    private func l(_ key: String) -> String { labels[key] ?? key }

    private func openPlaces() {
        tap(l("places"))
        expect(l("landmarks"))
    }

    /// "Save this view" on the Places screen, under the suggested name.
    private func savePlace() {
        tap(l("saveThisView"))
        sleep(1)
        tap(l("save"), last: true)
        sleep(2)
    }

    /// A modal bottom sheet closes on a tap on the dimmed area above it - well below the status
    /// bar, where a tap at 6 % of the height on the 6.3-inch iPhone left the sheet open.
    private func dismissSheet() {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.2)).tap()
        sleep(1)
    }

    /// Waits for the viewer to finish: no "Computing reference orbit", no progress bar, and the
    /// screen the same across three looks 1.5 s apart (the progress bar animates while it shows).
    ///
    /// The screen is watched first, by screenshots alone: asking the accessibility tree while a
    /// deep frame renders timed out on the 13-inch iPad ("Timed out while evaluating UI query").
    /// Only once the screen has held still for 12 s is the tree asked whether an orbit is still
    /// being computed - the one phase whose progress bar can sit still that long.
    private func waitForRender(_ what: String, timeout: TimeInterval = 600) {
        sleep(3)
        let orbit = Self.computingOrbit[language] ?? ""
        let deadline = Date().addingTimeInterval(timeout)
        var last = Data()
        var same = 0
        while Date() < deadline {
            let now = XCUIScreen.main.screenshot().pngRepresentation
            same = (now == last) ? same + 1 : 0
            last = now
            if same >= 4 {
                let busy = app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", orbit)).firstMatch.exists
                    || app.descendants(matching: .any).matching(identifier: "render-progress").firstMatch.exists
                if !busy { return }
                same = 0
            }
            sleep(3)
        }
        XCTFail("\(what): still rendering after \(Int(timeout)) s")
    }

    /// The screen unchanged across three looks 2 s apart.
    private func waitForStable(_ what: String, timeout: TimeInterval) {
        let deadline = Date().addingTimeInterval(timeout)
        var last = Data()
        var same = 0
        while Date() < deadline {
            let now = XCUIScreen.main.screenshot().pngRepresentation
            same = (now == last) ? same + 1 : 0
            last = now
            if same >= 3 { return }
            sleep(2)
        }
        XCTFail("\(what): the screen kept changing for \(Int(timeout)) s")
    }

    // MARK: - Helpers

    /// Taps a button labelled exactly [label]; no scrolling - on the viewer a swipe would pan.
    private func tap(_ label: String, last: Bool = false, file: StaticString = #filePath, line: UInt = #line) {
        let predicate = NSPredicate(format: "label == %@", label)
        let buttons = app.buttons.matching(predicate)
        let query = buttons.count > 0 ? buttons : app.descendants(matching: .any).matching(predicate)
        let element = (last && query.count > 1) ? query.element(boundBy: query.count - 1) : query.firstMatch
        if element.waitForExistence(timeout: 10), element.isHittable {
            element.tap()
            return
        }
        XCTFail("No tappable element labelled \"\(label)\"", file: file, line: line)
        dumpTree("missing-\(label)")
    }

    /// Taps a list row or chip whose (merged) label contains [text]. Never swipes: a row that is
    /// not there means the walk is on the wrong screen, and a swipe on the viewer pans the fractal
    /// (the first run's "deep dive" swiped Triple Spiral Valley into the set's interior).
    private func tapRow(_ text: String, file: StaticString = #filePath, line: UInt = #line) {
        let query = app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", text))
        if query.firstMatch.waitForExistence(timeout: 10) {
            for i in 0..<query.count {
                let element = query.element(boundBy: i)
                if element.isHittable {
                    element.tap()
                    return
                }
            }
        }
        XCTFail("No tappable row containing \"\(text)\"", file: file, line: line)
        dumpTree("missing-row-\(text)")
    }

    private func tapIfPresent(_ label: String) {
        let element = app.buttons.matching(NSPredicate(format: "label == %@", label)).firstMatch
        if element.waitForExistence(timeout: 3), element.isHittable { element.tap() }
    }

    private func expect(_ label: String, timeout: TimeInterval = 15, file: StaticString = #filePath, line: UInt = #line) {
        let element = app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label)).firstMatch
        if !element.waitForExistence(timeout: timeout) {
            XCTFail("Nothing labelled \"\(label)\" appeared", file: file, line: line)
            dumpTree("missing-\(label)")
        }
    }

    private func shot(_ name: String) {
        let screenshot = XCUIScreen.main.screenshot()
        let attachment = XCTAttachment(screenshot: screenshot)
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
        save(screenshot.pngRepresentation, as: name + ".png")
    }

    private func dumpTree(_ name: String) {
        save(Data(app.debugDescription.utf8), as: "tree-" + name + ".txt")
    }

    private func save(_ data: Data, as fileName: String) {
        guard let dir = ProcessInfo.processInfo.environment["SHOTS_DIR"], !dir.isEmpty else { return }
        let directory = URL(fileURLWithPath: dir, isDirectory: true)
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        try? data.write(to: directory.appendingPathComponent(fileName))
    }
}

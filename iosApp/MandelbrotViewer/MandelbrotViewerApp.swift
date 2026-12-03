import Shared
import SwiftUI

/// The iOS shell around the shared Kotlin/Compose app, as MainActivity is on Android.
@main
struct MandelbrotViewerApp: App {
    init() {
        // Whatever has to run before the first Kotlin call goes here - a crash-reporting SDK above
        // all: Kotlin/Native installs its terminate handler when its runtime starts, and only an
        // SDK started before that gets to see a Kotlin exception.

        // iOS 26 and later: exports go on in the background under the system's progress UI.
        if #available(iOS 26.0, *) {
            IosHosts.shared.continuedProcessing = ContinuedExportHost()
        }
    }

    var body: some Scene {
        WindowGroup {
            // Compose draws edge to edge and applies the safe-area insets itself
            // (safeDrawingPadding), exactly as it does on Android.
            ContentView()
                .ignoresSafeArea()
        }
    }
}

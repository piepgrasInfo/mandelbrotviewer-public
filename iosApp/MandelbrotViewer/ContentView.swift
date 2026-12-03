import Shared
import SwiftUI
import UIKit

/// Hosts the shared Compose UI. Everything the user sees is drawn by Kotlin's App(); this file
/// only hands it what exists in Swift alone (StoreKit 2, WidgetKit, an SDK's bridge) - as
/// arguments of MainViewController, each behind an interface declared in iosMain.
struct ContentView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

import SwiftUI
import UIKit
import VibeSyncShared

@main
struct VibeSyncApp: App {
    var body: some Scene {
        WindowGroup {
            SharedVibeSyncView().ignoresSafeArea()
        }
    }
}

private struct SharedVibeSyncView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ viewController: UIViewController, context: Context) {
        // Shared Compose state owns the current screen.
    }
}

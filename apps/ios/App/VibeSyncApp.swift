import SwiftUI
import UIKit
import VibeSyncShared

@main
struct VibeSyncApp: App {
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            SharedVibeSyncView().ignoresSafeArea()
        }
        .onChange(of: scenePhase) { phase in
            if phase == .background || phase == .inactive {
                AutoSaveLifecycleKt.flushAutosavesFromNativeLifecycle()
            }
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

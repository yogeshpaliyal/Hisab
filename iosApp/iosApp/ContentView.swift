import SwiftUI
import UIKit
import ComposeApp

/// Hosts the shared Compose UI and hands it the iOS implementations of the platform pieces.
struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let deps = PlatformDeps(
            dataDir: dir.path,
            defaultName: UIDevice.current.name,
            crypto: CryptoKitProvider(),
            discovery: BonjourDiscovery(),
            // Google Nearby Connections has an iOS SDK too; wiring it up is a later step.
            nearby: nil,
            // iOS doesn't let apps keep connections open in the background: sync runs while Hisab is open.
            background: nil,
            notifier: nil,
            radios: nil
        )
        return MainViewControllerKt.MainViewController(deps: deps)
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

struct ContentView: View {
    var body: some View {
        ComposeView().ignoresSafeArea()
    }
}

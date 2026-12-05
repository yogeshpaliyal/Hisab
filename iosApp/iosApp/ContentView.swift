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
            // iOS doesn't let apps keep connections open in the background: sync runs while Hisab is open,
            // plus short background passes (IosBackgroundSync.swift).
            background: nil,
            notifier: IosChangeNotifier.shared,
            radios: IosRadios(),
            qrScanner: IosQrScanner()
        )
        let controller = MainViewControllerKt.MainViewController(deps: deps)
        Self.keepInstallIdOutOfBackups(dataDir: dir)
        return controller
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}

    /// hisab/install.json is this install's id (the author of its events). It must not come
    /// back from an iCloud backup: a restored phone gets a new one, so it can't reuse event
    /// numbers the old phone gave out after the backup (same rule as Android's backup rules).
    private static func keepInstallIdOutOfBackups(dataDir: URL) {
        var url = dataDir.appendingPathComponent("hisab/install.json")
        guard FileManager.default.fileExists(atPath: url.path) else { return }
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? url.setResourceValues(values)
    }
}

struct ContentView: View {
    var body: some View {
        ComposeView().ignoresSafeArea()
    }
}

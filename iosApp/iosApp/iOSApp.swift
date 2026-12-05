import SwiftUI
import UserNotifications
import ComposeApp

/// Sets the notification delegate before launch finishes, so tapping a notification that
/// started the app still opens its group.
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        UNUserNotificationCenter.current().delegate = IosChangeNotifier.shared
        IosChangeNotifier.shared.requestPermission()
        IosBackgroundSync.shared.register()
        return true
    }
}

@main
struct iOSApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) var appDelegate
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            ContentView()
                // A .hisab sync file (or an invite saved as text) opened with Hisab.
                .onOpenURL { url in Self.open(url) }
        }
        .onChange(of: scenePhase) { phase in
            MainViewControllerKt.setAppForeground(on: phase == .active)
            switch phase {
            case .background: IosBackgroundSync.shared.enteredBackground()
            case .active: IosBackgroundSync.shared.becameActive()
            default: break
            }
        }
    }

    private static func open(_ url: URL) {
        // An invite link (hisab://join/<code>): the invite is the URL itself.
        if url.scheme == "hisab" || url.scheme == "https" {
            MainViewControllerKt.offerSharedText(text: url.absoluteString)
            return
        }
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        if let text = try? String(contentsOf: url, encoding: .utf8) {
            MainViewControllerKt.offerSharedText(text: text)
        }
    }
}

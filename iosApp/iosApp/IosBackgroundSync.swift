import BackgroundTasks
import UIKit
import ComposeApp

/// iPhones suspend apps a few seconds after they leave the screen, so Hisab syncs while open.
/// Two ways to catch changes anyway, so "what changed" notifications can appear:
/// - Grace period: after leaving Hisab it keeps syncing for up to ~25 s (a background task).
/// - Background App Refresh: iOS wakes Hisab now and then (when and how often is up to iOS,
///   usually at most every 15 minutes, more for apps used often) for a ~25 s sync with phones
///   on the same Wi-Fi, such as a roommate's Android phone, which syncs all the time.
/// Neither runs if the user turned Background App Refresh off, or force-quit Hisab.
final class IosBackgroundSync {
    static let shared = IosBackgroundSync()
    static let refreshId = "com.yogeshpaliyal.hisab.refresh"
    private static let window: TimeInterval = 25

    private var grace: UIBackgroundTaskIdentifier = .invalid

    /// Call from application(_:didFinishLaunchingWithOptions:), before launch finishes.
    func register() {
        BGTaskScheduler.shared.register(forTaskWithIdentifier: Self.refreshId, using: nil) { task in
            self.handle(task as! BGAppRefreshTask)
        }
    }

    func schedule() {
        let request = BGAppRefreshTaskRequest(identifier: Self.refreshId)
        request.earliestBeginDate = Date(timeIntervalSinceNow: 15 * 60)
        try? BGTaskScheduler.shared.submit(request)
    }

    func enteredBackground() {
        schedule()
        endGrace()
        grace = UIApplication.shared.beginBackgroundTask(withName: "Hisab sync") { [weak self] in
            self?.endGrace()
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + Self.window) { [weak self] in
            self?.endGrace()
        }
    }

    func becameActive() {
        endGrace()
    }

    private func endGrace() {
        guard grace != .invalid else { return }
        UIApplication.shared.endBackgroundTask(grace)
        grace = .invalid
    }

    private func handle(_ task: BGAppRefreshTask) {
        schedule()
        var done = false
        let finish: (Bool) -> Void = { ok in
            guard !done else { return }
            done = true
            task.setTaskCompleted(success: ok)
        }
        task.expirationHandler = { finish(false) }
        DispatchQueue.main.async {
            MainViewControllerKt.backgroundSyncPass()
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + Self.window) { finish(true) }
    }
}

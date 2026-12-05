import Foundation
import UserNotifications
import ComposeApp

/// "What changed" notifications on iPhone: one per group, replaced as more changes arrive,
/// cleared when the group is opened. iOS suspends apps in the background, so these appear
/// for changes that arrive while Hisab is open on another screen or just coming back.
/// Tapping one opens its group.
final class IosChangeNotifier: NSObject, ChangeNotifier, UNUserNotificationCenterDelegate {
    static let shared = IosChangeNotifier()

    private let center = UNUserNotificationCenter.current()

    func requestPermission() {
        center.requestAuthorization(options: [.alert, .sound, .badge]) { _, _ in }
    }

    func show(groupId: String, groupName: String, lines: [String]) {
        let content = UNMutableNotificationContent()
        content.title = lines.count == 1 ? groupName : "\(groupName) · \(lines.count) changes"
        content.body = lines.suffix(6).joined(separator: "\n")
        content.sound = .default
        content.threadIdentifier = groupId
        content.userInfo = ["groupId": groupId]
        // Same identifier: replaces the group's earlier notification.
        center.add(UNNotificationRequest(identifier: groupId, content: content, trigger: nil))
    }

    func clear(groupId: String) {
        center.removeDeliveredNotifications(withIdentifiers: [groupId])
    }

    // Show it even while Hisab is open (the shared code skips the group you're looking at).
    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        completionHandler([.banner, .list, .sound])
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        if let groupId = response.notification.request.content.userInfo["groupId"] as? String {
            MainViewControllerKt.openGroupFromNotification(groupId: groupId)
        }
        completionHandler()
    }
}

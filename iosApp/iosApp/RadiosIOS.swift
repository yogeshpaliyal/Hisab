import Foundation
import Network
import ComposeApp

/// Watches the Wi-Fi connection so sync restarts by itself when Wi-Fi comes back, and the
/// Sync tab can say "Not connected to Wi-Fi". Bluetooth isn't used on iPhone yet (no Nearby),
/// so it's reported as on.
final class IosRadios: NSObject, RadioMonitor {
    private let monitor = NWPathMonitor(requiredInterfaceType: .wifi)
    private var wifiConnected = true

    func current() -> Radios {
        Radios(wifiEnabled: wifiConnected, wifiConnected: wifiConnected, bluetoothOn: true)
    }

    func watch(listener: RadioListener) {
        monitor.pathUpdateHandler = { [weak self] path in
            guard let self else { return }
            let connected = path.status == .satisfied
            DispatchQueue.main.async {
                self.wifiConnected = connected
                listener.onChanged(radios: self.current())
            }
        }
        monitor.start(queue: DispatchQueue(label: "hisab.wifi"))
    }
}

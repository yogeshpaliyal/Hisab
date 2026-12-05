import Foundation
import ComposeApp

/// Bonjour (mDNS) discovery. Speaks the same `_hisab._tcp` service type as Android's
/// NsdManager, so iPhones and Android phones find each other.
///
/// Kotlin calls these methods from a background thread; NetService needs a run loop,
/// so everything hops to the main queue.
final class BonjourDiscovery: NSObject, PeerDiscovery, NetServiceBrowserDelegate, NetServiceDelegate {
    private let type = "_hisab._tcp."
    private var published: NetService?
    private var browser: NetServiceBrowser?
    private var resolving: [NetService] = []
    private var listener: PeerListener?

    func advertise(serviceName: String, port: Int32) {
        DispatchQueue.main.async {
            self.published?.stop()
            let service = NetService(domain: "local.", type: self.type, name: serviceName, port: port)
            service.delegate = self
            service.publish()
            self.published = service
        }
    }

    func stopAdvertising() {
        DispatchQueue.main.async {
            self.published?.stop()
            self.published = nil
        }
    }

    func browse(listener: PeerListener) {
        DispatchQueue.main.async {
            self.stopBrowsingNow()
            self.listener = listener
            let browser = NetServiceBrowser()
            browser.delegate = self
            browser.searchForServices(ofType: self.type, inDomain: "local.")
            self.browser = browser
        }
    }

    func stopBrowsing() {
        DispatchQueue.main.async { self.stopBrowsingNow() }
    }

    private func stopBrowsingNow() {
        browser?.stop()
        browser = nil
        resolving.forEach { $0.stop() }
        resolving.removeAll()
        listener = nil
    }

    // MARK: NetServiceBrowserDelegate

    func netServiceBrowser(_ browser: NetServiceBrowser, didFind service: NetService, moreComing: Bool) {
        service.delegate = self
        resolving.append(service)
        service.resolve(withTimeout: 5)
    }

    func netServiceBrowser(_ browser: NetServiceBrowser, didRemove service: NetService, moreComing: Bool) {
        listener?.onPeerLost(serviceName: service.name)
    }

    func netServiceBrowser(_ browser: NetServiceBrowser, didNotSearch errorDict: [String: NSNumber]) {
        listener?.onError(message: "Wi-Fi: Bonjour search failed (\(errorDict)). Allow Local Network for Hisab in Settings.")
    }

    // MARK: NetServiceDelegate

    func netService(_ sender: NetService, didNotPublish errorDict: [String: NSNumber]) {
        guard sender === published else { return }
        listener?.onError(message: "Wi-Fi: couldn't announce this phone (\(errorDict))")
    }

    func netServiceDidResolveAddress(_ sender: NetService) {
        defer { resolving.removeAll { $0 === sender } }
        guard let host = Self.ipv4Address(of: sender) ?? sender.hostName else { return }
        listener?.onPeerFound(peer: Peer(serviceName: sender.name, host: host, port: Int32(sender.port)))
    }

    func netService(_ sender: NetService, didNotResolve errorDict: [String: NSNumber]) {
        resolving.removeAll { $0 === sender }
    }

    /// The first IPv4 address of a resolved service, as text ("192.168.1.23").
    private static func ipv4Address(of service: NetService) -> String? {
        for data in service.addresses ?? [] {
            let host: String? = data.withUnsafeBytes { raw in
                guard let sa = raw.baseAddress?.assumingMemoryBound(to: sockaddr.self),
                      sa.pointee.sa_family == sa_family_t(AF_INET) else { return nil }
                var buffer = [CChar](repeating: 0, count: Int(NI_MAXHOST))
                guard getnameinfo(sa, socklen_t(data.count), &buffer, socklen_t(buffer.count), nil, 0, NI_NUMERICHOST) == 0 else { return nil }
                return String(cString: buffer)
            }
            if let host { return host }
        }
        return nil
    }
}

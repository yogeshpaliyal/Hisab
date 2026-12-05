import AVFoundation
import UIKit
import VisionKit
import ComposeApp

/// Scans the invite QR with Apple's live text/barcode scanner (VisionKit, iOS 16+).
/// Needs NSCameraUsageDescription (Info.plist). Swipe down to cancel.
final class IosQrScanner: NSObject, QrScanner, DataScannerViewControllerDelegate {
    private var listener: QrScanListener?
    private weak var scannerController: DataScannerViewController?

    func scan(listener: QrScanListener) {
        // Ask for the camera first: the scanner reports "unavailable" until access is granted.
        if AVCaptureDevice.authorizationStatus(for: .video) == .notDetermined {
            AVCaptureDevice.requestAccess(for: .video) { _ in self.present(listener) }
        } else {
            present(listener)
        }
    }

    private func present(_ listener: QrScanListener) {
        DispatchQueue.main.async {
            guard DataScannerViewController.isSupported else {
                listener.onFailed(message: "This iPhone can't scan codes. Paste the invite code instead.")
                return
            }
            guard DataScannerViewController.isAvailable else {
                listener.onFailed(message: "Allow camera access for Hisab in Settings, or paste the invite code.")
                return
            }
            self.listener = listener
            let scanner = DataScannerViewController(
                recognizedDataTypes: [.barcode(symbologies: [.qr])],
                qualityLevel: .balanced,
                isHighlightingEnabled: true
            )
            scanner.delegate = self
            self.scannerController = scanner
            Self.topController()?.present(scanner, animated: true) {
                try? scanner.startScanning()
            }
        }
    }

    func dataScanner(_ dataScanner: DataScannerViewController, didAdd addedItems: [RecognizedItem], allItems: [RecognizedItem]) {
        for item in addedItems {
            if case .barcode(let barcode) = item, let text = barcode.payloadStringValue {
                dataScanner.stopScanning()
                let listener = self.listener
                self.listener = nil
                dataScanner.dismiss(animated: true) { listener?.onScanned(text: text) }
                return
            }
        }
    }

    private static func topController() -> UIViewController? {
        let window = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .flatMap { $0.windows }
            .first { $0.isKeyWindow }
        var top = window?.rootViewController
        while let presented = top?.presentedViewController { top = presented }
        return top
    }
}

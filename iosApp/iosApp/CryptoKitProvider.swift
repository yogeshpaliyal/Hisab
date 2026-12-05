import CryptoKit
import Foundation
import ComposeApp

/// AES-256-GCM via CryptoKit. `combined` is nonce (12) + ciphertext + tag (16), the same
/// layout the Android side produces, so iPhones and Android phones can read each other.
final class CryptoKitProvider: NSObject, CryptoProvider {
    func generateKey() -> String {
        SymmetricKey(size: .bits256).withUnsafeBytes { Data($0) }.base64EncodedString()
    }

    func cipher(keyBase64: String) -> GroupCipher {
        AesGcmCipher(key: SymmetricKey(data: Data(base64Encoded: keyBase64) ?? Data()))
    }
}

final class AesGcmCipher: NSObject, GroupCipher {
    private let key: SymmetricKey

    init(key: SymmetricKey) {
        self.key = key
    }

    func seal(plain: String) -> String {
        // Only fails for an invalid key size, which generateKey() never produces.
        let box = try! AES.GCM.seal(Data(plain.utf8), using: key)
        return box.combined!.base64EncodedString()
    }

    func open(sealed: String) -> String? {
        guard let data = Data(base64Encoded: sealed),
              let box = try? AES.GCM.SealedBox(combined: data),
              let plain = try? AES.GCM.open(box, using: key) else { return nil }
        return String(data: plain, encoding: .utf8)
    }
}

import CryptoKit
import Foundation

public enum VehicleCrypto {

    /// Computes Toyota/Lexus EU `x-client-ref` header: lowercase hex HMAC-SHA256(key = clientVersion, message = uuid).
    public static func generateClientRef(clientVersion: String, uuid: String) -> String {
        let key = SymmetricKey(data: Data(clientVersion.utf8))
        let mac = HMAC<SHA256>.authenticationCode(for: Data(uuid.utf8), using: key)
        return mac.map { String(format: "%02x", $0) }.joined()
    }

    /// Extracts the `uuid` (or `sub` fallback) claim from an unverified JWT ID token payload.
    public static func extractUUID(fromIDToken idToken: String) throws -> String {
        let parts = idToken.split(separator: ".")
        guard parts.count >= 2 else {
            throw VehicleApiError.authenticationFailed("Invalid ID token format")
        }
        var base64 = String(parts[1])
            .replacingOccurrences(of: "-", with: "+")
            .replacingOccurrences(of: "_", with: "/")
        let remainder = base64.count % 4
        if remainder > 0 {
            base64 += String(repeating: "=", count: 4 - remainder)
        }
        guard let payloadData = Data(base64Encoded: base64),
              let json = try? JSONSerialization.jsonObject(with: payloadData) as? [String: Any]
        else {
            throw VehicleApiError.authenticationFailed("Could not decode JWT payload")
        }
        if let uuid = json["uuid"] as? String, !uuid.isEmpty {
            return uuid
        }
        if let sub = json["sub"] as? String, !sub.isEmpty {
            return sub
        }
        throw VehicleApiError.authenticationFailed("ID token missing uuid/sub claim")
    }

    /// Encrypts sensitive JSON data with AES-256-GCM for shared App Group storage.
    public static func seal(_ plaintext: Data, key: SymmetricKey) throws -> Data {
        let sealed = try AES.GCM.seal(plaintext, using: key)
        guard let combined = sealed.combined else {
            throw VehicleApiError.storageError("Failed to combine AES-GCM ciphertext")
        }
        return combined
    }

    /// Decrypts AES-256-GCM data previously sealed with `seal(_:key:)`.
    public static func open(_ combined: Data, key: SymmetricKey) throws -> Data {
        let box = try AES.GCM.SealedBox(combined: combined)
        return try AES.GCM.open(box, using: key)
    }
}

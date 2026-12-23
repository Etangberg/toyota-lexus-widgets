package se.mytoyotawidget.api

import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object ToyotaCrypto {
    /**
     * Generates the x-client-ref header: HMAC-SHA256(key = CLIENT_VERSION, message = uuid)
     * as a lowercase hex string, matching pytoyoda.utils.helpers.generate_hmac_sha256.
     */
    fun generateClientRef(key: String, message: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        val secretKey = SecretKeySpec(key.toByteArray(StandardCharsets.UTF_8), "HmacSHA256")
        mac.init(secretKey)
        val digest = mac.doFinal(message.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Extracts the `uuid` claim from the OAuth id_token JWT payload without external JWT libs.
     */
    fun extractUuidFromIdToken(idToken: String): String {
        val parts = idToken.split(".")
        if (parts.size < 2) {
            throw ToyotaAuthException("Invalid id_token JWT format")
        }
        val payloadBytes = Base64.getUrlDecoder().decode(parts[1])
        val payloadJson = JSONObject(String(payloadBytes, StandardCharsets.UTF_8))
        val uuid = payloadJson.optString("uuid", "")
        if (uuid.isBlank()) {
            throw ToyotaAuthException("id_token payload missing uuid claim")
        }
        return uuid
    }
}

package com.example.crypto

import com.example.crypto.KeccakAndAddress.toHex
import com.example.domain.DecryptedMailMessage
import com.example.domain.DecryptedMailPayload
import com.example.domain.EncryptedMailEnvelope
import com.example.domain.JapMailCanonical
import com.example.domain.MailAttachment
import com.example.domain.MailKeyRecoveryBundle
import com.example.domain.MailPublicKeyJwk
import com.example.domain.MailSignatureBlock
import com.example.domain.WrappedAesKeyBox
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class LocalMailKeypair(
    val address: String,
    val fingerprint: String,
    val publicKeyJwk: MailPublicKeyJwk,
    val privateKeyPkcs8B64: String,
    val createdAtEpochSeconds: Long
)

object JapMailCryptoEngine {
    private const val PBKDF2_ITERATIONS = 310_000
    private val secureRandom = SecureRandom()

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

    fun sha256HexString(text: String): String =
        sha256Hex(text.encodeToByteArray())

    fun computePublicKeyFingerprint(jwk: MailPublicKeyJwk): String {
        val canonical = """{"crv":"${jwk.crv}","kty":"${jwk.kty}","x":"${jwk.x}","y":"${jwk.y}"}"""
        return sha256HexString(canonical)
    }

    fun generateMailKeypair(address: String): LocalMailKeypair {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
        val kp = kpg.generateKeyPair()
        val ecPub = kp.public as ECPublicKey
        val xBytes = ecPub.w.affineX.toUnsigned32()
        val yBytes = ecPub.w.affineY.toUnsigned32()
        val jwk = MailPublicKeyJwk(
            kty = "EC",
            crv = "P-256",
            x = Base64.getUrlEncoder().withoutPadding().encodeToString(xBytes),
            y = Base64.getUrlEncoder().withoutPadding().encodeToString(yBytes),
            ext = true
        )
        val fingerprint = computePublicKeyFingerprint(jwk)
        val privB64 = Base64.getEncoder().encodeToString(kp.private.encoded)
        return LocalMailKeypair(
            address = address.trim().lowercase(),
            fingerprint = fingerprint,
            publicKeyJwk = jwk,
            privateKeyPkcs8B64 = privB64,
            createdAtEpochSeconds = System.currentTimeMillis() / 1000L
        )
    }

    fun encryptMailForRecipients(
        payload: DecryptedMailPayload,
        senderPublicKeyJwk: MailPublicKeyJwk,
        recipientPublicKeyJwk: MailPublicKeyJwk
    ): EncryptedMailPayloadResult {
        val cekBytes = ByteArray(32).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }

        val payloadBytes = serializePayload(payload).encodeToByteArray()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(cekBytes, "AES"), GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(payloadBytes)
        val ciphertextB64 = Base64.getEncoder().encodeToString(encrypted)
        val ciphertextSha256 = sha256HexString(ciphertextB64)

        val recipientBox = wrapCekForPublicKey(cekBytes, recipientPublicKeyJwk)
        val senderBox = wrapCekForPublicKey(cekBytes, senderPublicKeyJwk)
        cekBytes.fill(0)

        return EncryptedMailPayloadResult(
            ciphertextB64 = ciphertextB64,
            ivB64 = Base64.getEncoder().encodeToString(iv),
            ciphertextSha256 = ciphertextSha256,
            recipientKeyBox = recipientBox,
            senderKeyBox = senderBox
        )
    }

    data class EncryptedMailPayloadResult(
        val ciphertextB64: String,
        val ivB64: String,
        val ciphertextSha256: String,
        val recipientKeyBox: WrappedAesKeyBox,
        val senderKeyBox: WrappedAesKeyBox
    )

    fun decryptMailEnvelope(
        envelope: EncryptedMailEnvelope,
        viewerAddress: String,
        localKeypair: LocalMailKeypair?
    ): DecryptedMailMessage {
        val challenge = JapMailCanonical.canonicalJapMailEnvelopeMessage(
            senderAddress = envelope.senderAddress,
            recipientAddress = envelope.recipientAddress,
            senderHandle = envelope.senderHandle,
            recipientHandle = envelope.recipientHandle,
            threadId = envelope.threadId,
            ciphertextSha256 = envelope.ciphertextSha256,
            ivB64 = envelope.ivB64,
            recipientKeyBox = envelope.recipientKeyBox,
            senderKeyBox = envelope.senderKeyBox
        )
        val recovered = Bip39HdWallet.recoverMessageAddress(challenge, envelope.senderSignature)
        val signatureVerified = recovered != null &&
            recovered.equals(envelope.senderAddress, ignoreCase = true)

        if (localKeypair == null) {
            return DecryptedMailMessage(
                envelope = envelope,
                payload = null,
                decryptError = "Local mail decryption key is not loaded on this device.",
                signatureVerified = signatureVerified
            )
        }

        val isRecipient = viewerAddress.equals(envelope.recipientAddress, ignoreCase = true)
        val box = if (isRecipient) envelope.recipientKeyBox else envelope.senderKeyBox

        return try {
            val cekBytes = unwrapCekFromBox(box, localKeypair.privateKeyPkcs8B64)
            val iv = Base64.getDecoder().decode(envelope.ivB64)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(cekBytes, "AES"), GCMParameterSpec(128, iv))
            val plaintext = cipher.doFinal(Base64.getDecoder().decode(envelope.ciphertextB64))
            cekBytes.fill(0)
            val parsed = deserializePayload(String(plaintext, Charsets.UTF_8))
            val emailSigOk = parsed.signatureBlock?.let {
                verifyEmailSignatureBlock(it, envelope.senderAddress)
            } ?: false
            DecryptedMailMessage(
                envelope = envelope,
                payload = parsed,
                decryptError = null,
                signatureVerified = signatureVerified,
                emailSignatureVerified = emailSigOk
            )
        } catch (_: Exception) {
            DecryptedMailMessage(
                envelope = envelope,
                payload = null,
                decryptError = "Encrypted with a different P-256 key. Restore your matching recovery backup to decrypt.",
                signatureVerified = signatureVerified
            )
        }
    }

    fun computeEmailSignatureDigest(
        japEmail: String,
        displayName: String,
        roleOrTagline: String,
        bodyText: String
    ): String {
        val canonical = JSONObject().apply {
            put("japEmail", japEmail.trim().lowercase())
            put("displayName", displayName.trim())
            put("roleOrTagline", roleOrTagline.trim())
            put("bodyText", bodyText.trim())
        }.toString()
        return sha256HexString(canonical)
    }

    fun verifyEmailSignatureBlock(block: MailSignatureBlock, expectedSenderAddress: String): Boolean {
        val sig = block.walletSignature ?: return false
        val fp = block.keyFingerprint ?: return false
        val digest = block.signatureDigestSha256 ?: return false
        val computed = computeEmailSignatureDigest(
            japEmail = block.japEmail,
            displayName = block.displayName.orEmpty(),
            roleOrTagline = block.roleOrTagline.orEmpty(),
            bodyText = block.bodyText
        )
        if (!computed.equals(digest, ignoreCase = true)) return false
        val msg = JapMailCanonical.canonicalJapMailSignatureMessage(
            address = expectedSenderAddress,
            japEmail = block.japEmail,
            keyFingerprint = fp,
            signatureDigestSha256 = computed
        )
        val recovered = Bip39HdWallet.recoverMessageAddress(msg, sig) ?: return false
        return recovered.equals(expectedAddressClean(expectedSenderAddress), ignoreCase = true)
    }

    private fun expectedAddressClean(addr: String): String = addr.trim().lowercase()

    fun exportEncryptedKeyRecoveryBundle(
        keypair: LocalMailKeypair,
        mailHandle: String,
        passphrase: String
    ): MailKeyRecoveryBundle {
        require(passphrase.trim().length >= 8) {
            "Recovery passphrase must be at least 8 characters."
        }
        val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val aesKey = derivePbkdf2AesKey(passphrase, salt)
        val serialized = serializeKeypairJson(keypair).encodeToByteArray()

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(serialized)

        return MailKeyRecoveryBundle(
            ownerAddress = keypair.address,
            ownerDid = "did:pkh:eip155:137:${keypair.address}",
            mailHandle = mailHandle,
            keyFingerprint = keypair.fingerprint,
            saltB64 = Base64.getEncoder().encodeToString(salt),
            ivB64 = Base64.getEncoder().encodeToString(iv),
            ciphertextB64 = Base64.getEncoder().encodeToString(encrypted),
            exportedAtEpochSeconds = System.currentTimeMillis() / 1000L
        )
    }

    fun restoreKeyFromRecoveryBundle(bundle: MailKeyRecoveryBundle, passphrase: String): LocalMailKeypair {
        require(bundle.version == 1 && bundle.saltB64.isNotBlank() && bundle.ivB64.isNotBlank()) {
            "Invalid Jap Mail recovery bundle format."
        }
        val salt = Base64.getDecoder().decode(bundle.saltB64)
        val iv = Base64.getDecoder().decode(bundle.ivB64)
        val aesKey = derivePbkdf2AesKey(passphrase, salt)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
            val decoded = cipher.doFinal(Base64.getDecoder().decode(bundle.ciphertextB64))
            deserializeKeypairJson(String(decoded, Charsets.UTF_8))
        } catch (_: Exception) {
            throw IllegalArgumentException("Incorrect recovery passphrase or corrupted key bundle.")
        }
    }

    private fun wrapCekForPublicKey(cekBytes: ByteArray, targetJwk: MailPublicKeyJwk): WrappedAesKeyBox {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
        val eph = kpg.generateKeyPair()
        val ephPub = eph.public as ECPublicKey
        val ephJwk = MailPublicKeyJwk(
            kty = "EC",
            crv = "P-256",
            x = Base64.getUrlEncoder().withoutPadding().encodeToString(ephPub.w.affineX.toUnsigned32()),
            y = Base64.getUrlEncoder().withoutPadding().encodeToString(ephPub.w.affineY.toUnsigned32()),
            ext = true
        )
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val peerPub = importP256PublicKey(targetJwk)
        val wrapKey = deriveSharedHkdfAesKey(eph.private, peerPub, iv)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, wrapKey, GCMParameterSpec(128, iv))
        val wrapped = cipher.doFinal(cekBytes)
        return WrappedAesKeyBox(
            ephemeralPublicKeyJwk = ephJwk,
            ivB64 = Base64.getEncoder().encodeToString(iv),
            wrappedKeyB64 = Base64.getEncoder().encodeToString(wrapped)
        )
    }

    private fun unwrapCekFromBox(box: WrappedAesKeyBox, recipientPrivPkcs8B64: String): ByteArray {
        val privBytes = Base64.getDecoder().decode(recipientPrivPkcs8B64)
        val privKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(privBytes))
        val peerPub = importP256PublicKey(box.ephemeralPublicKeyJwk)
        val iv = Base64.getDecoder().decode(box.ivB64)
        val unwrapKey = deriveSharedHkdfAesKey(privKey, peerPub, iv)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, unwrapKey, GCMParameterSpec(128, iv))
        return cipher.doFinal(Base64.getDecoder().decode(box.wrappedKeyB64))
    }

    private fun deriveSharedHkdfAesKey(privKey: PrivateKey, peerPub: PublicKey, salt: ByteArray): SecretKeySpec {
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(privKey)
        ka.doPhase(peerPub, true)
        val sharedSecret = ka.generateSecret()

        // RFC 5869 HKDF-SHA256
        val prkMac = Mac.getInstance("HmacSHA256")
        prkMac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = prkMac.doFinal(sharedSecret)

        val expandMac = Mac.getInstance("HmacSHA256")
        expandMac.init(SecretKeySpec(prk, "HmacSHA256"))
        val info = "japmail-ecdh-aes256-v1".encodeToByteArray()
        expandMac.update(info)
        expandMac.update(1.toByte())
        val okm = expandMac.doFinal().copyOfRange(0, 32)
        sharedSecret.fill(0)
        return SecretKeySpec(okm, "AES")
    }

    private fun importP256PublicKey(jwk: MailPublicKeyJwk): PublicKey {
        val xBytes = Base64.getUrlDecoder().decode(jwk.x)
        val yBytes = Base64.getUrlDecoder().decode(jwk.y)
        val point = ECPoint(BigInteger(1, xBytes), BigInteger(1, yBytes))
        val params = getP256Params()
        val kf = KeyFactory.getInstance("EC")
        return kf.generatePublic(ECPublicKeySpec(point, params))
    }

    private fun getP256Params(): ECParameterSpec {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        return (kpg.generateKeyPair().public as ECPublicKey).params
    }

    private fun derivePbkdf2AesKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        val bytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    private fun BigInteger.toUnsigned32(): ByteArray {
        val raw = toByteArray()
        val out = ByteArray(32)
        val src = if (raw.size > 32) raw.size - 32 else 0
        val len = minOf(raw.size, 32)
        System.arraycopy(raw, src, out, 32 - len, len)
        return out
    }

    fun serializePayload(payload: DecryptedMailPayload): String {
        val obj = JSONObject().apply {
            put("subject", payload.subject)
            put("body", payload.body)
            put("sentAtIso", payload.sentAtIso)
            payload.replyToId?.let { put("replyToId", it) }
            if (payload.attachments.isNotEmpty()) {
                val arr = JSONArray()
                payload.attachments.forEach { att ->
                    arr.put(
                        JSONObject().apply {
                            put("id", att.id)
                            put("filename", att.filename)
                            put("mimeType", att.mimeType)
                            put("sizeBytes", att.sizeBytes)
                            put("dataB64", att.dataB64)
                            put("sha256", att.sha256)
                        }
                    )
                }
                put("attachments", arr)
            }
            payload.signatureBlock?.let { sig ->
                put(
                    "signatureBlock",
                    JSONObject().apply {
                        put("japEmail", sig.japEmail)
                        sig.displayName?.let { put("displayName", it) }
                        sig.roleOrTagline?.let { put("roleOrTagline", it) }
                        put("bodyText", sig.bodyText)
                        sig.did?.let { put("did", it) }
                        sig.keyFingerprint?.let { put("keyFingerprint", it) }
                        sig.walletSignature?.let { put("walletSignature", it) }
                        sig.signatureDigestSha256?.let { put("signatureDigestSha256", it) }
                    }
                )
            }
        }
        return obj.toString()
    }

    fun deserializePayload(json: String): DecryptedMailPayload {
        val obj = JSONObject(json)
        val attachments = mutableListOf<MailAttachment>()
        val attArr = obj.optJSONArray("attachments")
        if (attArr != null) {
            for (i in 0 until attArr.length()) {
                val a = attArr.getJSONObject(i)
                attachments.add(
                    MailAttachment(
                        id = a.optString("id"),
                        filename = a.optString("filename"),
                        mimeType = a.optString("mimeType", "application/octet-stream"),
                        sizeBytes = a.optInt("sizeBytes"),
                        dataB64 = a.optString("dataB64"),
                        sha256 = a.optString("sha256")
                    )
                )
            }
        }
        val sigObj = obj.optJSONObject("signatureBlock")
        val sigBlock = sigObj?.let {
            MailSignatureBlock(
                japEmail = it.optString("japEmail"),
                displayName = it.optString("displayName").takeIf { s -> s.isNotEmpty() },
                roleOrTagline = it.optString("roleOrTagline").takeIf { s -> s.isNotEmpty() },
                bodyText = it.optString("bodyText"),
                did = it.optString("did").takeIf { s -> s.isNotEmpty() },
                keyFingerprint = it.optString("keyFingerprint").takeIf { s -> s.isNotEmpty() },
                walletSignature = it.optString("walletSignature").takeIf { s -> s.isNotEmpty() },
                signatureDigestSha256 = it.optString("signatureDigestSha256").takeIf { s -> s.isNotEmpty() }
            )
        }
        return DecryptedMailPayload(
            subject = obj.optString("subject"),
            body = obj.optString("body"),
            sentAtIso = obj.optString("sentAtIso"),
            replyToId = obj.optString("replyToId").takeIf { it.isNotEmpty() },
            attachments = attachments,
            signatureBlock = sigBlock
        )
    }

    private fun serializeKeypairJson(kp: LocalMailKeypair): String =
        JSONObject().apply {
            put("address", kp.address)
            put("fingerprint", kp.fingerprint)
            put(
                "publicKeyJwk",
                JSONObject().apply {
                    put("kty", kp.publicKeyJwk.kty)
                    put("crv", kp.publicKeyJwk.crv)
                    put("x", kp.publicKeyJwk.x)
                    put("y", kp.publicKeyJwk.y)
                }
            )
            put("privateKeyPkcs8B64", kp.privateKeyPkcs8B64)
            put("createdAtEpochSeconds", kp.createdAtEpochSeconds)
        }.toString()

    private fun deserializeKeypairJson(json: String): LocalMailKeypair {
        val obj = JSONObject(json)
        val pubObj = obj.getJSONObject("publicKeyJwk")
        return LocalMailKeypair(
            address = obj.getString("address"),
            fingerprint = obj.getString("fingerprint"),
            publicKeyJwk = MailPublicKeyJwk(
                kty = pubObj.getString("kty"),
                crv = pubObj.getString("crv"),
                x = pubObj.getString("x"),
                y = pubObj.getString("y")
            ),
            privateKeyPkcs8B64 = obj.getString("privateKeyPkcs8B64"),
            createdAtEpochSeconds = obj.optLong("createdAtEpochSeconds", System.currentTimeMillis() / 1000L)
        )
    }
}

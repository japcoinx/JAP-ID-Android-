package com.example.domain

const val MAX_MAIL_ATTACHMENT_BYTES = 160 * 1024
const val MAX_MAIL_ATTACHMENT_COUNT = 3

data class MailPublicKeyJwk(
    val kty: String = "EC",
    val crv: String = "P-256",
    val x: String,
    val y: String,
    val ext: Boolean = true
)

data class MailDirectoryEntry(
    val address: String,
    val did: String,
    val mailHandle: String,
    val mailAlias: String,
    val japEmail: String,
    val label: String? = null,
    val publicKeyJwk: MailPublicKeyJwk,
    val keyFingerprint: String,
    val registeredAtEpochSeconds: Long,
    val registrationSignature: String
)

enum class ContactGroupCategory(val label: String) {
    PERSONAL("Personal"),
    WORK("Work"),
    VIP("VIP")
}

enum class ContactFilterCategory(val label: String) {
    ALL("All Directory"),
    SAVED("Saved"),
    PERSONAL("Personal"),
    WORK("Work"),
    VIP("VIP")
}

data class SavedMailContact(
    val address: String,
    val did: String,
    val mailHandle: String,
    val japEmail: String,
    val displayName: String,
    val keyFingerprint: String,
    val category: ContactGroupCategory = ContactGroupCategory.PERSONAL,
    val addedAtEpochSeconds: Long
)

data class MailBodyTemplate(
    val id: String,
    val title: String,
    val subject: String? = null,
    val body: String,
    val createdAtEpochSeconds: Long,
    val updatedAtEpochSeconds: Long
)

data class WrappedAesKeyBox(
    val ephemeralPublicKeyJwk: MailPublicKeyJwk,
    val ivB64: String,
    val wrappedKeyB64: String
)

data class EncryptedMailEnvelope(
    val id: String,
    val threadId: String,
    val senderAddress: String,
    val senderDid: String,
    val senderHandle: String,
    val recipientAddress: String,
    val recipientDid: String,
    val recipientHandle: String,
    val ciphertextB64: String,
    val ivB64: String,
    val recipientKeyBox: WrappedAesKeyBox,
    val senderKeyBox: WrappedAesKeyBox,
    val ciphertextSha256: String,
    val senderSignature: String,
    val readByRecipient: Boolean,
    val deletedBySender: Boolean,
    val deletedByRecipient: Boolean,
    val createdAtEpochSeconds: Long
)

data class MailAttachment(
    val id: String,
    val filename: String,
    val mimeType: String,
    val sizeBytes: Int,
    val dataB64: String,
    val sha256: String
)

data class MailSignatureBlock(
    val japEmail: String,
    val displayName: String? = null,
    val roleOrTagline: String? = null,
    val bodyText: String,
    val did: String? = null,
    val keyFingerprint: String? = null,
    val walletSignature: String? = null,
    val signatureDigestSha256: String? = null
)

data class MailEmailSignatureConfig(
    val id: String,
    val address: String,
    val japEmail: String,
    val mailHandle: String,
    val displayName: String,
    val roleOrTagline: String,
    val bodyText: String,
    val includeDidFooter: Boolean = true,
    val includeFingerprintFooter: Boolean = true,
    val autoAppendCompose: Boolean = true,
    val autoAppendQuickReply: Boolean = true,
    val walletSignature: String? = null,
    val signatureDigestSha256: String? = null,
    val updatedAtEpochSeconds: Long = System.currentTimeMillis() / 1000L
)

data class DecryptedMailPayload(
    val subject: String,
    val body: String,
    val sentAtIso: String,
    val replyToId: String? = null,
    val attachments: List<MailAttachment> = emptyList(),
    val signatureBlock: MailSignatureBlock? = null
)

data class DecryptedMailMessage(
    val envelope: EncryptedMailEnvelope,
    val payload: DecryptedMailPayload?,
    val decryptError: String?,
    val signatureVerified: Boolean,
    val emailSignatureVerified: Boolean = false
)

data class MailKeyRecoveryBundle(
    val version: Int = 1,
    val algorithm: String = "PBKDF2-SHA256-AES-256-GCM",
    val ownerAddress: String,
    val ownerDid: String,
    val mailHandle: String,
    val keyFingerprint: String,
    val saltB64: String,
    val ivB64: String,
    val ciphertextB64: String,
    val exportedAtEpochSeconds: Long
)

object JapMailCanonical {
    fun canonicalKeyBoxJson(box: WrappedAesKeyBox): String {
        val k = box.ephemeralPublicKeyJwk
        return """{"ephemeralPublicKeyJwk":{"crv":"${k.crv}","kty":"${k.kty}","x":"${k.x}","y":"${k.y}"},"ivB64":"${box.ivB64}","wrappedKeyB64":"${box.wrappedKeyB64}"}"""
    }

    fun canonicalJapMailEnvelopeMessage(
        senderAddress: String,
        recipientAddress: String,
        senderHandle: String,
        recipientHandle: String,
        threadId: String,
        ciphertextSha256: String,
        ivB64: String,
        recipientKeyBox: WrappedAesKeyBox,
        senderKeyBox: WrappedAesKeyBox
    ): String = listOf(
        "JAP-MAIL-ENVELOPE-V2",
        "Chain ID: 137",
        "From Address: ${senderAddress.trim().lowercase()}",
        "Sender Handle: ${senderHandle.trim().lowercase()}",
        "To Address: ${recipientAddress.trim().lowercase()}",
        "Recipient Handle: ${recipientHandle.trim().lowercase()}",
        "Thread ID: ${threadId.trim()}",
        "Ciphertext SHA-256: ${ciphertextSha256.trim().lowercase()}",
        "IV: ${ivB64.trim()}",
        "Recipient Key Box: ${canonicalKeyBoxJson(recipientKeyBox)}",
        "Sender Key Box: ${canonicalKeyBoxJson(senderKeyBox)}"
    ).joinToString("\n")

    fun canonicalJapMailSignatureMessage(
        address: String,
        japEmail: String,
        keyFingerprint: String,
        signatureDigestSha256: String
    ): String = listOf(
        "JAP-MAIL-SIGNATURE-V1",
        "Chain ID: 137",
        "Owner Address: ${address.trim().lowercase()}",
        "Mail Address: ${japEmail.trim().lowercase()}",
        "P-256 Key Fingerprint: ${keyFingerprint.trim().lowercase()}",
        "Signature Digest SHA-256: ${signatureDigestSha256.trim().lowercase()}"
    ).joinToString("\n")
}

package com.example.sdk

import com.example.crypto.Bip39HdWallet
import com.example.crypto.KeccakAndAddress
import com.example.domain.JapIdPolygon
import com.example.network.PublicJapResolver
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

sealed class UniversalSignInError(message: String) : Exception(message) {
    class InvalidRequest(message: String) : UniversalSignInError(message)
    class ConsentRequired(message: String) : UniversalSignInError(message)
    class OriginMismatch(message: String) : UniversalSignInError(message)
    class ChallengeExpired(message: String) : UniversalSignInError(message)
    class ReplayDetected(message: String) : UniversalSignInError(message)
    class SignatureInvalid(message: String) : UniversalSignInError(message)
    class HandleOwnershipInvalid(message: String) : UniversalSignInError(message)
    class SessionNotFound(message: String) : UniversalSignInError(message)
    class SessionExpired(message: String) : UniversalSignInError(message)
    class SessionRevoked(message: String) : UniversalSignInError(message)
}

data class UniversalSignInChallenge(
    val challengeId: String,
    val rpDomain: String,
    val originUri: String,
    val chainId: Int,
    val nonce: String,
    val statement: String,
    val targetHandle: String?,
    val issuedAtEpochSeconds: Long,
    val expiresAtEpochSeconds: Long,
    val message: String
)

data class UniversalAuthSession(
    val sessionId: String,
    val subjectAddress: String,
    val subjectDid: String,
    val verifiedHandle: String?,
    val rpDomain: String,
    val originUri: String,
    val chainId: Int,
    val issuedAtEpochSeconds: Long,
    val expiresAtEpochSeconds: Long,
    val revoked: Boolean = false
)

/**
 * Universal JAP ID Sign-In Protocol (Challenge-Response, Origin-Bound, Consent-Gated).
 *
 * Security invariants:
 * - Zero private key or seed phrase transmission (signatures stay in user's wallet).
 * - Strict RP domain & origin URI binding to mitigate phishing/cross-site replay.
 * - Single-use cryptographic nonces with TTL enforcement and replay registry.
 * - Explicit user consent flag required before verifying/opening any session.
 * - Optional authoritative on-chain .jap handle ownership binding via PublicJapResolver.
 * - Session TTL enforcement and explicit revocation.
 */
class UniversalSignInProtocol(
    private val chainId: Int = JapIdPolygon.AMOY_CHAIN_ID,
    private val resolver: PublicJapResolver? = null,
    private val clockSeconds: () -> Long = { System.currentTimeMillis() / 1000L }
) {
    private val random = SecureRandom()
    private val consumedNonces = ConcurrentHashMap<String, Long>()
    private val activeSessions = ConcurrentHashMap<String, UniversalAuthSession>()

    fun createChallenge(
        rpDomain: String,
        originUri: String,
        statement: String = "Sign in securely using your JAP ID without exposing private keys.",
        targetHandle: String? = null,
        challengeTtlSeconds: Long = 300L
    ): Result<UniversalSignInChallenge> {
        val cleanRpDomain = rpDomain.trim().lowercase()
        val cleanOrigin = originUri.trim()
        if (cleanRpDomain.isBlank() || !cleanOrigin.startsWith("https://", ignoreCase = true) && !cleanOrigin.startsWith("app://", ignoreCase = true)) {
            return Result.failure(
                UniversalSignInError.InvalidRequest("Relying party domain and valid https:// or app:// origin URI are required.")
            )
        }
        if (challengeTtlSeconds !in 30L..900L) {
            return Result.failure(
                UniversalSignInError.InvalidRequest("Challenge TTL must be between 30 and 900 seconds.")
            )
        }

        val cleanHandle = targetHandle?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let {
            if (it.endsWith(".jap")) it else "$it.jap"
        }

        val now = clockSeconds()
        val expiresAt = now + challengeTtlSeconds
        val challengeId = "japsi_${randomHex(8)}"
        val nonce = randomHex(16)
        val message = buildSignInMessage(
            rpDomain = cleanRpDomain,
            originUri = cleanOrigin,
            chainId = chainId,
            challengeId = challengeId,
            nonce = nonce,
            statement = statement.trim(),
            targetHandle = cleanHandle,
            issuedAtEpochSeconds = now,
            expiresAtEpochSeconds = expiresAt
        )

        return Result.success(
            UniversalSignInChallenge(
                challengeId = challengeId,
                rpDomain = cleanRpDomain,
                originUri = cleanOrigin,
                chainId = chainId,
                nonce = nonce,
                statement = statement.trim(),
                targetHandle = cleanHandle,
                issuedAtEpochSeconds = now,
                expiresAtEpochSeconds = expiresAt,
                message = message
            )
        )
    }

    suspend fun verifyAndCreateSession(
        challenge: UniversalSignInChallenge,
        claimedAddress: String,
        signatureHex: String,
        expectedRpDomain: String,
        expectedOriginUri: String,
        userConsented: Boolean,
        sessionTtlSeconds: Long = 3600L
    ): Result<UniversalAuthSession> {
        if (!userConsented) {
            return Result.failure(
                UniversalSignInError.ConsentRequired("User did not approve the sign-in request for ${challenge.rpDomain}.")
            )
        }
        if (!KeccakAndAddress.isValidAddress(claimedAddress)) {
            return Result.failure(UniversalSignInError.InvalidRequest("Invalid claimed wallet address."))
        }
        if (!challenge.rpDomain.equals(expectedRpDomain.trim(), ignoreCase = true) ||
            !challenge.originUri.equals(expectedOriginUri.trim(), ignoreCase = false)
        ) {
            return Result.failure(
                UniversalSignInError.OriginMismatch(
                    "Challenge binding (${challenge.rpDomain} @ ${challenge.originUri}) does not match expected origin ($expectedRpDomain @ $expectedOriginUri)."
                )
            )
        }

        val now = clockSeconds()
        if (challenge.issuedAtEpochSeconds > now + 30L) {
            return Result.failure(UniversalSignInError.ChallengeExpired("Challenge issuedAt timestamp is in the future."))
        }
        if (now > challenge.expiresAtEpochSeconds) {
            return Result.failure(UniversalSignInError.ChallengeExpired("Challenge expired at ${challenge.expiresAtEpochSeconds}."))
        }

        // Canonical message integrity check
        val expectedMessage = buildSignInMessage(
            rpDomain = challenge.rpDomain,
            originUri = challenge.originUri,
            chainId = challenge.chainId,
            challengeId = challenge.challengeId,
            nonce = challenge.nonce,
            statement = challenge.statement,
            targetHandle = challenge.targetHandle,
            issuedAtEpochSeconds = challenge.issuedAtEpochSeconds,
            expiresAtEpochSeconds = challenge.expiresAtEpochSeconds
        )
        if (challenge.message != expectedMessage) {
            return Result.failure(UniversalSignInError.InvalidRequest("Challenge message failed canonical domain/nonce verification."))
        }

        // Prevent replay of single-use nonce/challenge
        val replayKey = "${challenge.challengeId}:${challenge.nonce}"
        if (consumedNonces.containsKey(replayKey)) {
            return Result.failure(UniversalSignInError.ReplayDetected("Challenge nonce has already been used."))
        }

        // Verify secp256k1 personal_sign signature without handling private keys
        val recovered = Bip39HdWallet.recoverMessageAddress(challenge.message, signatureHex)
            ?: return Result.failure(UniversalSignInError.SignatureInvalid("Signature could not be recovered."))

        if (!recovered.equals(claimedAddress, ignoreCase = true)) {
            return Result.failure(
                UniversalSignInError.SignatureInvalid("Recovered signer $recovered does not match claimed address $claimedAddress.")
            )
        }

        val checksumOwner = KeccakAndAddress.toEip55ChecksumAddress(recovered)

        // Authoritative .jap handle verification if handle assertion was requested
        var verifiedHandle: String? = null
        if (challenge.targetHandle != null) {
            val activeResolver = resolver
                ?: return Result.failure(
                    UniversalSignInError.HandleOwnershipInvalid("PublicJapResolver is required to verify asserted .jap handle ${challenge.targetHandle}.")
                )
            val resolution = activeResolver.resolve(challenge.targetHandle, callerKey = challenge.rpDomain, bypassCache = true)
                .getOrElse { err ->
                    return Result.failure(
                        UniversalSignInError.HandleOwnershipInvalid("Failed on-chain handle verification for ${challenge.targetHandle}: ${err.message}")
                    )
                }
            if (!resolution.ownerAddress.equals(checksumOwner, ignoreCase = true)) {
                return Result.failure(
                    UniversalSignInError.HandleOwnershipInvalid("On-chain owner of ${resolution.domain} is ${resolution.ownerAddress}, not $checksumOwner.")
                )
            }
            verifiedHandle = resolution.domain
        }

        // Atomically mark nonce consumed only after all validation passes
        val prev = consumedNonces.putIfAbsent(replayKey, now)
        if (prev != null) {
            return Result.failure(UniversalSignInError.ReplayDetected("Concurrent challenge replay detected."))
        }

        val boundedTtl = sessionTtlSeconds.coerceIn(60L, 86_400L)
        val session = UniversalAuthSession(
            sessionId = "japsess_${randomHex(12)}",
            subjectAddress = checksumOwner,
            subjectDid = "did:pkh:eip155:${challenge.chainId}:${checksumOwner.lowercase()}",
            verifiedHandle = verifiedHandle,
            rpDomain = challenge.rpDomain,
            originUri = challenge.originUri,
            chainId = challenge.chainId,
            issuedAtEpochSeconds = now,
            expiresAtEpochSeconds = now + boundedTtl,
            revoked = false
        )
        activeSessions[session.sessionId] = session
        return Result.success(session)
    }

    fun validateSession(sessionId: String): Result<UniversalAuthSession> {
        val sess = activeSessions[sessionId]
            ?: return Result.failure(UniversalSignInError.SessionNotFound("Session not found."))
        if (sess.revoked) {
            return Result.failure(UniversalSignInError.SessionRevoked("Session has been revoked."))
        }
        if (clockSeconds() > sess.expiresAtEpochSeconds) {
            return Result.failure(UniversalSignInError.SessionExpired("Session expired at ${sess.expiresAtEpochSeconds}."))
        }
        return Result.success(sess)
    }

    fun revokeSession(sessionId: String): Boolean {
        val existing = activeSessions[sessionId] ?: return false
        activeSessions[sessionId] = existing.copy(revoked = true)
        return true
    }

    private fun randomHex(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        fun buildSignInMessage(
            rpDomain: String,
            originUri: String,
            chainId: Int,
            challengeId: String,
            nonce: String,
            statement: String,
            targetHandle: String?,
            issuedAtEpochSeconds: Long,
            expiresAtEpochSeconds: Long
        ): String {
            return buildString {
                appendLine("$rpDomain wants you to sign in with your JAP ID:")
                appendLine()
                appendLine(statement)
                appendLine()
                appendLine("URI: $originUri")
                appendLine("Domain: $rpDomain")
                appendLine("Chain ID: $chainId")
                if (!targetHandle.isNullOrBlank()) {
                    appendLine("Handle: $targetHandle")
                }
                appendLine("Challenge ID: $challengeId")
                appendLine("Nonce: $nonce")
                appendLine("Issued At: $issuedAtEpochSeconds")
                append("Expiration Time: $expiresAtEpochSeconds")
            }
        }
    }
}

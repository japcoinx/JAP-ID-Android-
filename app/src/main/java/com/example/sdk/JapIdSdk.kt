package com.example.sdk

import com.example.crypto.Bip39HdWallet
import com.example.crypto.KeccakAndAddress
import com.example.domain.JapIdPolygon
import com.example.network.PublicJapResolution
import com.example.network.PublicJapResolver
import com.example.network.JapResolverException

sealed class JapSdkError(message: String) : Exception(message) {
    class InvalidInput(message: String) : JapSdkError(message)
    class InvalidDomain(message: String) : JapSdkError(message)
    class DomainNotFound(message: String) : JapSdkError(message)
    class DomainExpired(val expiresAt: Long, message: String) : JapSdkError(message)
    class OwnershipMismatch(val expectedOwner: String, val actualOwner: String, message: String) : JapSdkError(message)
    class InvalidSignature(message: String) : JapSdkError(message)
    class RateLimited(val retryAfterSeconds: Long, message: String) : JapSdkError(message)
    class NetworkError(message: String) : JapSdkError(message)
}

data class PublicIdentityMetadata(
    val domain: String,
    val stem: String,
    val ownerAddress: String,
    val did: String,
    val chainId: Int,
    val expiresAtEpochSeconds: Long,
    val active: Boolean,
    val explorerAddressUrl: String,
    val explorerRegistryUrl: String
)

data class DomainOwnershipVerification(
    val domain: String,
    val claimedAddress: String,
    val authoritativeOwner: String,
    val isOwner: Boolean,
    val expiresAtEpochSeconds: Long,
    val chainId: Int
)

/**
 * Clean, third-party developer SDK for JAP ID on Polygon.
 *
 * Strictly read-only / public verification: NEVER accesses user private keys,
 * seed phrases, encrypted vault secrets, or local device JSON files.
 * Completely independent of any specific merchant or ecosystem application.
 */
class JapIdSdk(
    private val resolver: PublicJapResolver = PublicJapResolver(),
    private val chainId: Int = JapIdPolygon.AMOY_CHAIN_ID,
    private val registryAddress: String = JapIdPolygon.DEFAULT_IDENTITY_REGISTRY_ADDRESS
) {
    suspend fun resolveIdentity(
        domainOrHandle: String,
        callerKey: String = "sdk",
        bypassCache: Boolean = false
    ): Result<PublicJapResolution> {
        val result = resolver.resolve(domainOrHandle, callerKey = callerKey, bypassCache = bypassCache)
        return result.fold(
            onSuccess = { Result.success(it) },
            onFailure = { err -> Result.failure(mapResolverError(err)) }
        )
    }

    suspend fun verifyDomainOwnership(
        domainOrHandle: String,
        claimedAddress: String,
        callerKey: String = "sdk"
    ): Result<DomainOwnershipVerification> {
        if (!KeccakAndAddress.isValidAddress(claimedAddress)) {
            return Result.failure(JapSdkError.InvalidInput("Invalid EVM address: $claimedAddress"))
        }
        val checksumClaimed = KeccakAndAddress.toEip55ChecksumAddress(claimedAddress)
        val res = resolveIdentity(domainOrHandle, callerKey = callerKey, bypassCache = true)
        return res.fold(
            onSuccess = { resolved ->
                val matches = resolved.ownerAddress.equals(checksumClaimed, ignoreCase = true)
                if (!matches) {
                    Result.failure(
                        JapSdkError.OwnershipMismatch(
                            expectedOwner = checksumClaimed,
                            actualOwner = resolved.ownerAddress,
                            message = "${resolved.domain} is owned by ${resolved.ownerAddress}, not $checksumClaimed."
                        )
                    )
                } else {
                    Result.success(
                        DomainOwnershipVerification(
                            domain = resolved.domain,
                            claimedAddress = checksumClaimed,
                            authoritativeOwner = resolved.ownerAddress,
                            isOwner = true,
                            expiresAtEpochSeconds = resolved.expiresAtEpochSeconds,
                            chainId = resolved.chainId
                        )
                    )
                }
            },
            onFailure = { Result.failure(it) }
        )
    }

    fun verifyIdentitySignature(
        message: String,
        signatureHex: String,
        expectedSignerAddress: String
    ): Result<String> {
        if (message.isEmpty()) {
            return Result.failure(JapSdkError.InvalidInput("Signed message cannot be empty."))
        }
        if (!KeccakAndAddress.isValidAddress(expectedSignerAddress)) {
            return Result.failure(JapSdkError.InvalidInput("Invalid expected signer address."))
        }
        val recovered = Bip39HdWallet.recoverMessageAddress(message, signatureHex)
            ?: return Result.failure(JapSdkError.InvalidSignature("Malformed or unrecoverable secp256k1 signature."))

        val checksumRecovered = KeccakAndAddress.toEip55ChecksumAddress(recovered)
        if (!checksumRecovered.equals(expectedSignerAddress, ignoreCase = true)) {
            return Result.failure(
                JapSdkError.InvalidSignature("Signature recovered $checksumRecovered, expected $expectedSignerAddress.")
            )
        }
        return Result.success(checksumRecovered)
    }

    suspend fun verifyHandleSignature(
        domainOrHandle: String,
        message: String,
        signatureHex: String,
        callerKey: String = "sdk"
    ): Result<PublicJapResolution> {
        val resolution = resolveIdentity(domainOrHandle, callerKey = callerKey, bypassCache = false)
            .getOrElse { return Result.failure(it) }
        verifyIdentitySignature(message, signatureHex, resolution.ownerAddress)
            .getOrElse { return Result.failure(it) }
        return Result.success(resolution)
    }

    suspend fun readPublicIdentityMetadata(
        domainOrHandle: String,
        callerKey: String = "sdk"
    ): Result<PublicIdentityMetadata> {
        val resolved = resolveIdentity(domainOrHandle, callerKey = callerKey)
            .getOrElse { return Result.failure(it) }
        val explorerBase = if (chainId == JapIdPolygon.AMOY_CHAIN_ID) {
            "https://amoy.polygonscan.com/"
        } else {
            JapIdPolygon.EXPLORER_BASE_URL
        }
        return Result.success(
            PublicIdentityMetadata(
                domain = resolved.domain,
                stem = resolved.stem,
                ownerAddress = resolved.ownerAddress,
                did = resolved.did,
                chainId = resolved.chainId,
                expiresAtEpochSeconds = resolved.expiresAtEpochSeconds,
                active = resolved.active,
                explorerAddressUrl = "${explorerBase}address/${resolved.ownerAddress}",
                explorerRegistryUrl = "${explorerBase}address/$registryAddress"
            )
        )
    }

    private fun mapResolverError(err: Throwable): JapSdkError {
        return when (err) {
            is JapResolverException.InvalidDomain -> JapSdkError.InvalidDomain(err.message ?: "Invalid domain")
            is JapResolverException.ExpiredDomain -> JapSdkError.DomainExpired(err.expiresAt, err.message ?: "Domain expired")
            is JapResolverException.UnregisteredDomain -> JapSdkError.DomainNotFound(err.message ?: "Domain not registered")
            is JapResolverException.RateLimited -> JapSdkError.RateLimited(err.retryAfterSeconds, err.message ?: "Rate limited")
            is JapResolverException.RpcUnavailable -> JapSdkError.NetworkError(err.message ?: "Polygon RPC unavailable")
            is JapSdkError -> err
            else -> JapSdkError.NetworkError(err.message ?: "Unexpected SDK resolution error")
        }
    }
}

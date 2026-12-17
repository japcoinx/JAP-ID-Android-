package com.example

import com.example.crypto.Bip39HdWallet
import com.example.domain.JapIdPolygon
import com.example.network.EtherscanV2Client
import com.example.network.JapResolverException
import com.example.network.PolygonEthCallTransport
import com.example.network.PublicJapResolver
import com.example.sdk.JapIdSdk
import com.example.sdk.JapSdkError
import com.example.sdk.UniversalSignInError
import com.example.sdk.UniversalSignInProtocol
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResolverAndSdkTests {

    private fun encodeResolveAbi(ownerAddress: String, expiresAtSec: Long, active: Boolean): String {
        val cleanOwner = ownerAddress.trim().removePrefix("0x").lowercase().padStart(64, '0')
        val cleanExpiry = expiresAtSec.toString(16).padStart(64, '0')
        val cleanActive = (if (active) "1" else "0").padStart(64, '0')
        return "0x$cleanOwner$cleanExpiry$cleanActive"
    }

    @Test
    fun testPublicResolverCachesWithinTtlAndRespectsDomainExpiry() = runTest {
        var nowSec = 10_000L
        var calls = 0
        val (account, _) = Bip39HdWallet.createNewIdentity(12)
        val owner = account.checksumAddress

        val transport = object : PolygonEthCallTransport {
            override suspend fun ethCall(rpcUrls: List<String>, toContract: String, calldataHex: String): Result<String> {
                calls += 1
                return Result.success(encodeResolveAbi(owner, 10_020L, true))
            }
        }

        val resolver = PublicJapResolver(
            chainId = JapIdPolygon.AMOY_CHAIN_ID,
            cacheTtlSeconds = 60L,
            transport = transport,
            clockSeconds = { nowSec },
            clockMillis = { nowSec * 1000L }
        )

        val first = resolver.resolve("Satoshi.jap", callerKey = "dapp-a").getOrThrow()
        assertEquals("satoshi.jap", first.domain)
        assertEquals(owner, first.ownerAddress)
        assertFalse(first.fromCache)
        assertEquals(1, calls)

        nowSec = 10_010L
        val second = resolver.resolve("satoshi", callerKey = "dapp-a").getOrThrow()
        assertTrue(second.fromCache)
        assertEquals(1, calls)

        // Advance past domain expiry (10_020) even though 60s cache TTL has not elapsed
        nowSec = 10_025L
        val expiredResult = resolver.resolve("satoshi.jap", callerKey = "dapp-a")
        assertTrue(expiredResult.isFailure)
        assertTrue(expiredResult.exceptionOrNull() is JapResolverException.ExpiredDomain)
        assertEquals(2, calls)
        account.wipe()
    }

    @Test
    fun testPublicResolverRateLimitingInvalidationAndFailures() = runTest {
        val nowMs = 50_000L
        var calls = 0
        val owner = "0xaD219C62746EFfde793D5571520C5badee5B6eC2"

        val resolver = PublicJapResolver(
            cacheTtlSeconds = 60L,
            rateLimitMaxRequests = 2,
            rateLimitWindowMillis = 10_000L,
            transport = object : PolygonEthCallTransport {
                override suspend fun ethCall(rpcUrls: List<String>, toContract: String, calldataHex: String): Result<String> {
                    calls += 1
                    return Result.success(encodeResolveAbi(owner, 999_999L, true))
                }
            },
            clockSeconds = { nowMs / 1000L },
            clockMillis = { nowMs }
        )

        // Invalid domain format rejected before RPC
        val invalid = resolver.resolve("-invalid!.jap")
        assertTrue(invalid.exceptionOrNull() is JapResolverException.InvalidDomain)
        assertEquals(0, calls)

        assertTrue(resolver.resolve("alice.jap", callerKey = "caller1").isSuccess)
        resolver.invalidate("alice.jap")
        assertTrue(resolver.resolve("alice.jap", callerKey = "caller1").isSuccess)
        resolver.invalidate("alice.jap")

        // 3rd request within 10s window exceeds limit = 2
        val limited = resolver.resolve("alice.jap", callerKey = "caller1")
        assertTrue(limited.exceptionOrNull() is JapResolverException.RateLimited)
        assertEquals(2, calls)
    }

    @Test
    fun testJapIdSdkOwnershipSignatureAndMetadata() = runTest {
        val (ownerAccount, _) = Bip39HdWallet.createNewIdentity(12)
        val (otherAccount, _) = Bip39HdWallet.createNewIdentity(12)

        val resolver = PublicJapResolver(
            chainId = JapIdPolygon.AMOY_CHAIN_ID,
            transport = object : PolygonEthCallTransport {
                override suspend fun ethCall(rpcUrls: List<String>, toContract: String, calldataHex: String): Result<String> {
                    return Result.success(encodeResolveAbi(ownerAccount.checksumAddress, 9_999_999_999L, true))
                }
            }
        )
        val sdk = JapIdSdk(resolver = resolver, chainId = JapIdPolygon.AMOY_CHAIN_ID)

        val verified = sdk.verifyDomainOwnership("builder.jap", ownerAccount.checksumAddress).getOrThrow()
        assertTrue(verified.isOwner)
        assertEquals(ownerAccount.checksumAddress, verified.authoritativeOwner)

        val mismatch = sdk.verifyDomainOwnership("builder.jap", otherAccount.checksumAddress)
        assertTrue(mismatch.exceptionOrNull() is JapSdkError.OwnershipMismatch)

        val msg = "Authorize action at epoch 12345"
        val sig = Bip39HdWallet.signPersonalMessage(msg, ownerAccount.privateKeyBytes)
        val recovered = sdk.verifyIdentitySignature(msg, sig, ownerAccount.checksumAddress).getOrThrow()
        assertEquals(ownerAccount.checksumAddress, recovered)

        val tampered = sdk.verifyIdentitySignature("Tampered", sig, ownerAccount.checksumAddress)
        assertTrue(tampered.exceptionOrNull() is JapSdkError.InvalidSignature)

        val meta = sdk.readPublicIdentityMetadata("builder.jap").getOrThrow()
        assertTrue(meta.explorerAddressUrl.startsWith("https://amoy.polygonscan.com/address/"))

        ownerAccount.wipe()
        otherAccount.wipe()
    }

    @Test
    fun testUniversalSignInConsentOriginReplayExpiryAndRevocation() = runTest {
        var nowSec = 20_000L
        val (userAccount, _) = Bip39HdWallet.createNewIdentity(12)
        val (attackerAccount, _) = Bip39HdWallet.createNewIdentity(12)

        val resolver = PublicJapResolver(
            chainId = JapIdPolygon.AMOY_CHAIN_ID,
            clockSeconds = { nowSec },
            clockMillis = { nowSec * 1000L },
            transport = object : PolygonEthCallTransport {
                override suspend fun ethCall(rpcUrls: List<String>, toContract: String, calldataHex: String): Result<String> {
                    return Result.success(encodeResolveAbi(userAccount.checksumAddress, 99_999L, true))
                }
            }
        )
        val protocol = UniversalSignInProtocol(
            chainId = JapIdPolygon.AMOY_CHAIN_ID,
            resolver = resolver,
            clockSeconds = { nowSec }
        )

        val challenge = protocol.createChallenge(
            rpDomain = "docs.openweb.org",
            originUri = "https://docs.openweb.org/callback",
            targetHandle = "writer.jap",
            challengeTtlSeconds = 120L
        ).getOrThrow()

        val sig = Bip39HdWallet.signPersonalMessage(challenge.message, userAccount.privateKeyBytes)

        // 1. Reject missing consent
        val noConsent = protocol.verifyAndCreateSession(
            challenge = challenge,
            claimedAddress = userAccount.checksumAddress,
            signatureHex = sig,
            expectedRpDomain = "docs.openweb.org",
            expectedOriginUri = "https://docs.openweb.org/callback",
            userConsented = false
        )
        assertTrue(noConsent.exceptionOrNull() is UniversalSignInError.ConsentRequired)

        // 2. Reject origin mismatch
        val wrongOrigin = protocol.verifyAndCreateSession(
            challenge = challenge,
            claimedAddress = userAccount.checksumAddress,
            signatureHex = sig,
            expectedRpDomain = "phish.org",
            expectedOriginUri = "https://phish.org/callback",
            userConsented = true
        )
        assertTrue(wrongOrigin.exceptionOrNull() is UniversalSignInError.OriginMismatch)

        // 3. Reject attacker signing for victim's .jap handle
        val attackerSig = Bip39HdWallet.signPersonalMessage(challenge.message, attackerAccount.privateKeyBytes)
        val attackerRes = protocol.verifyAndCreateSession(
            challenge = challenge,
            claimedAddress = attackerAccount.checksumAddress,
            signatureHex = attackerSig,
            expectedRpDomain = "docs.openweb.org",
            expectedOriginUri = "https://docs.openweb.org/callback",
            userConsented = true
        )
        assertTrue(attackerRes.exceptionOrNull() is UniversalSignInError.HandleOwnershipInvalid)

        // 4. Valid consented flow creates active session
        val session = protocol.verifyAndCreateSession(
            challenge = challenge,
            claimedAddress = userAccount.checksumAddress,
            signatureHex = sig,
            expectedRpDomain = "docs.openweb.org",
            expectedOriginUri = "https://docs.openweb.org/callback",
            userConsented = true,
            sessionTtlSeconds = 600L
        ).getOrThrow()
        assertEquals("writer.jap", session.verifiedHandle)
        assertTrue(protocol.validateSession(session.sessionId).isSuccess)

        // 5. Reject replay of consumed challenge
        val replay = protocol.verifyAndCreateSession(
            challenge = challenge,
            claimedAddress = userAccount.checksumAddress,
            signatureHex = sig,
            expectedRpDomain = "docs.openweb.org",
            expectedOriginUri = "https://docs.openweb.org/callback",
            userConsented = true
        )
        assertTrue(replay.exceptionOrNull() is UniversalSignInError.ReplayDetected)

        // 6. Revocation closes session
        assertTrue(protocol.revokeSession(session.sessionId))
        val afterRevoke = protocol.validateSession(session.sessionId)
        assertTrue(afterRevoke.exceptionOrNull() is UniversalSignInError.SessionRevoked)

        // 7. Challenge expiry enforced
        val c2 = protocol.createChallenge(
            rpDomain = "docs.openweb.org",
            originUri = "https://docs.openweb.org/callback",
            challengeTtlSeconds = 60L
        ).getOrThrow()
        val sig2 = Bip39HdWallet.signPersonalMessage(c2.message, userAccount.privateKeyBytes)
        nowSec += 120L
        val expiredAttempt = protocol.verifyAndCreateSession(
            challenge = c2,
            claimedAddress = userAccount.checksumAddress,
            signatureHex = sig2,
            expectedRpDomain = "docs.openweb.org",
            expectedOriginUri = "https://docs.openweb.org/callback",
            userConsented = true
        )
        assertTrue(expiredAttempt.exceptionOrNull() is UniversalSignInError.ChallengeExpired)

        userAccount.wipe()
        attackerAccount.wipe()
    }

    @Test
    fun testEtherscanV2ClientUrlConstructionAndMissingKeyGuard() = runTest {
        val unconfiguredClient = EtherscanV2Client(apiKeyProvider = { "MY_ETHERSCAN_API_KEY" })
        assertFalse(unconfiguredClient.isApiKeyConfigured())
        val balFail = unconfiguredClient.getNativeBalance(
            JapIdPolygon.AMOY_CHAIN_ID,
            JapIdPolygon.OFFICIAL_AMOY_TEST_WALLET
        )
        assertTrue(balFail.isFailure)
        assertTrue(balFail.exceptionOrNull()?.message?.contains("ETHERSCAN_API_KEY") == true)

        val configuredClient = EtherscanV2Client(apiKeyProvider = { "TEST_KEY_123" })
        assertTrue(configuredClient.isApiKeyConfigured())
        val amoyUrl = configuredClient.buildAccountBalanceUrl(
            JapIdPolygon.AMOY_CHAIN_ID,
            JapIdPolygon.OFFICIAL_AMOY_TEST_WALLET,
            "TEST_KEY_123"
        )
        assertTrue(amoyUrl.startsWith("https://api.etherscan.io/v2/api?chainid=80002&module=account&action=balance"))
        assertTrue(amoyUrl.contains(JapIdPolygon.OFFICIAL_AMOY_TEST_WALLET))

        val mainnetTxUrl = configuredClient.buildTxStatusUrl(JapIdPolygon.CHAIN_ID, "0xabc", "TEST_KEY_123")
        assertTrue(mainnetTxUrl.startsWith("https://api.etherscan.io/v2/api?chainid=137&module=transaction&action=gettxreceiptstatus"))
    }
}

package com.example

import com.example.crypto.Bip39HdWallet
import com.example.crypto.JapIdCryptoEngine
import com.example.crypto.JapMailCryptoEngine
import com.example.domain.CredentialIssuer
import com.example.domain.CredentialProof
import com.example.domain.CredentialSubject
import com.example.domain.DecryptedMailPayload
import com.example.domain.EncryptedMailEnvelope
import com.example.domain.JapDomainPricing
import com.example.domain.JapMailCanonical
import com.example.domain.MultisigTransactionKind
import com.example.domain.SmartTransactionAlertRule
import com.example.domain.SmartTransactionAlertEvaluator
import com.example.domain.TrustedIssuer
import com.example.domain.VerifiableCredentialDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JapIdCoreTests {

    @Test
    fun `deterministic jap domain pricing ranks short memorable handles higher`() {
        val rare = JapDomainPricing.calculateJapDomainQuote("ai.jap")
        val extended = JapDomainPricing.calculateJapDomainQuote("my-node-24.jap")
        assertTrue(rare.annualUsd > extended.annualUsd)
        assertTrue(rare.memorabilityScore > extended.memorabilityScore)
        assertEquals("ai.jap", rare.handle)
    }

    @Test
    fun `bip39 wallet derives polygon did and recovers eip191 signer`() {
        val (account, identity) = Bip39HdWallet.createNewIdentity(12)
        assertTrue(identity.did.startsWith("did:pkh:eip155:137:0x"))
        val challenge = JapIdCryptoEngine.buildOwnershipChallenge(identity, "japcoinx.com")
        val proof = JapIdCryptoEngine.signAndVerifyChallenge(identity, challenge, account)
        assertTrue(proof.isVerified)
        assertEquals(account.addressLower, proof.recoveredAddress)
        account.wipe()
    }

    @Test
    fun `vc verifier passes genuine local authority credential and rejects compromised keys`() {
        val (holderAcc, holderId) = Bip39HdWallet.createNewIdentity(12)
        val (issuerAcc, issuerId) = Bip39HdWallet.createNewIdentity(12)

        val now = 1_750_000_000L
        val unsigned = VerifiableCredentialDocument(
            id = "urn:uuid:test-vc-1",
            type = listOf("VerifiableCredential", "JapKycLiteCredential"),
            issuer = CredentialIssuer(issuerId.did, "Test Authority", issuerAcc.addressLower),
            issuanceDate = Instant.ofEpochSecond(now).toString(),
            expirationDate = null,
            issuedAtEpochSeconds = now,
            expiresAtEpochSeconds = now + 86400L * 30L,
            credentialSubject = CredentialSubject(holderId.did, mapOf("kyc_tier" to "Tier-2")),
            proof = CredentialProof(
                created = Instant.ofEpochSecond(now).toString(),
                verificationMethod = "${issuerId.did}#key",
                jwsOrSignature = "0x"
            )
        )
        val sig = Bip39HdWallet.signPersonalMessage(
            JapIdCryptoEngine.canonicalCredentialPayload(unsigned),
            issuerAcc.privateKeyBytes
        )
        val signed = unsigned.copy(proof = unsigned.proof.copy(jwsOrSignature = sig))

        val issuers = listOf(
            TrustedIssuer("iss1", "Test Authority", issuerId.did, issuerAcc.addressLower, "KYC", true)
        )
        val okSummary = JapIdCryptoEngine.verifyVerifiableCredential(
            doc = signed,
            activeSubjectDid = holderId.did,
            trustedIssuers = issuers,
            revokedIds = emptyList(),
            nowEpochSeconds = now + 60L
        )
        assertTrue(okSummary.isVerified)

        // Compromised issuer address must always fail trust check
        val compromisedAddr = JapIdCryptoEngine.COMPROMISED_ISSUER_ADDRESSES.first()
        val compromisedDoc = signed.copy(issuer = signed.issuer.copy(address = compromisedAddr))
        val badSummary = JapIdCryptoEngine.verifyVerifiableCredential(
            doc = compromisedDoc,
            activeSubjectDid = holderId.did,
            trustedIssuers = issuers,
            revokedIds = emptyList(),
            nowEpochSeconds = now + 60L
        )
        assertFalse(badSummary.isVerified)
        holderAcc.wipe()
        issuerAcc.wipe()
    }

    @Test
    fun `jap mail ecdh p256 aes256 gcm round trip succeeds`() {
        val (senderAcc, senderId) = Bip39HdWallet.createNewIdentity(12)
        val (recipAcc, recipId) = Bip39HdWallet.createNewIdentity(12)

        val senderMailKp = JapMailCryptoEngine.generateMailKeypair(senderId.address)
        val recipMailKp = JapMailCryptoEngine.generateMailKeypair(recipId.address)

        val payload = DecryptedMailPayload(
            subject = "Confidential Polygon Settlement",
            body = "End-to-end encrypted via ECDH P-256 + HKDF-SHA256.",
            sentAtIso = Instant.now().toString()
        )
        val enc = JapMailCryptoEngine.encryptMailForRecipients(
            payload = payload,
            senderPublicKeyJwk = senderMailKp.publicKeyJwk,
            recipientPublicKeyJwk = recipMailKp.publicKeyJwk
        )
        val challenge = JapMailCanonical.canonicalJapMailEnvelopeMessage(
            senderAddress = senderId.address,
            recipientAddress = recipId.address,
            senderHandle = "alice.jap",
            recipientHandle = "bob.jap",
            threadId = "thr_1",
            ciphertextSha256 = enc.ciphertextSha256,
            ivB64 = enc.ivB64,
            recipientKeyBox = enc.recipientKeyBox,
            senderKeyBox = enc.senderKeyBox
        )
        val envSig = Bip39HdWallet.signPersonalMessage(challenge, senderAcc.privateKeyBytes)
        val envelope = EncryptedMailEnvelope(
            id = "mail_1",
            threadId = "thr_1",
            senderAddress = senderId.address,
            senderDid = senderId.did,
            senderHandle = "alice.jap",
            recipientAddress = recipId.address,
            recipientDid = recipId.did,
            recipientHandle = "bob.jap",
            ciphertextB64 = enc.ciphertextB64,
            ivB64 = enc.ivB64,
            recipientKeyBox = enc.recipientKeyBox,
            senderKeyBox = enc.senderKeyBox,
            ciphertextSha256 = enc.ciphertextSha256,
            senderSignature = envSig,
            readByRecipient = false,
            deletedBySender = false,
            deletedByRecipient = false,
            createdAtEpochSeconds = 1_750_000_000L
        )
        val decrypted = JapMailCryptoEngine.decryptMailEnvelope(envelope, recipId.address, recipMailKp)
        assertTrue(decrypted.signatureVerified)
        assertNotNull(decrypted.payload)
        assertEquals(payload.subject, decrypted.payload?.subject)
        assertEquals(payload.body, decrypted.payload?.body)
        senderAcc.wipe()
        recipAcc.wipe()
    }

    @Test
    fun `smart transaction alert evaluator catches delegatecall and unlimited approvals`() {
        val unlimitedApprove = "0x095ea7b3" +
            "0000000000000000000000001111111111111111111111111111111111111111" +
            "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff"
        val (alerts, _) = SmartTransactionAlertEvaluator.evaluate(
            kind = MultisigTransactionKind.CONTRACT_INTERACTION,
            toAddress = "0x1111111111111111111111111111111111111111",
            assetSymbol = "USDC",
            amountNumeric = 1000.0,
            estimatedUsdValue = 1000.0,
            dataHex = unlimitedApprove,
            operation = 1
        )
        val rules = alerts.map { it.ruleCode }.toSet()
        assertTrue(SmartTransactionAlertRule.DELEGATECALL_DETECTED in rules)
        assertTrue(SmartTransactionAlertRule.UNLIMITED_TOKEN_APPROVAL in rules)
        assertTrue(SmartTransactionAlertRule.LARGE_VALUE_TRANSFER in rules)
    }
}

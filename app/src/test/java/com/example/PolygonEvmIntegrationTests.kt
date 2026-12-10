package com.example

import com.example.crypto.Bip39HdWallet
import com.example.crypto.EvmAbiAndRlp
import com.example.domain.JapIdPolygon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

class PolygonEvmIntegrationTests {

    @Test
    fun testAbiEncodingRegisterDomainMatchesSelectorAndPadding() {
        val calldata = EvmAbiAndRlp.encodeRegisterDomain("satoshi")
        assertTrue(calldata.startsWith("0xa5cad08a"))
        // 4 bytes selector + 32 bytes offset + 32 bytes len + 32 bytes data = 100 bytes = 202 hex chars
        assertEquals(202, calldata.length)
        assertTrue(calldata.contains("7361746f736869")) // "satoshi" in hex
    }

    @Test
    fun testAbiEncodingRenewDomainMatchesSelector() {
        val calldata = EvmAbiAndRlp.encodeRenewDomain("alex")
        assertTrue(calldata.startsWith("0xf5fb9de3"))
        assertEquals(202, calldata.length)
    }

    @Test
    fun testAbiEncodingTransferDomainMatchesSelectorAndRecipient() {
        val calldata = EvmAbiAndRlp.encodeTransferDomain("satoshi", "0x1111111111111111111111111111111111111111")
        assertTrue(calldata.startsWith("0x19fbe87e"))
        assertTrue(calldata.contains("1111111111111111111111111111111111111111"))
    }

    @Test
    fun testAbiEncodingResolveDomainMatchesSelector() {
        val calldata = EvmAbiAndRlp.encodeResolveDomain("satoshi")
        assertTrue(calldata.startsWith("0x364460f3"))
    }

    @Test
    fun testAbiDecodingResolveDomainDecodesOwnerExpiresAtAndActiveFlag() {
        val mockHex = "0x" +
            "0000000000000000000000002791bca1f2de4661ed88a30c99a7a9449aa84174" +
            "0000000000000000000000000000000000000000000000000000000067570000" +
            "0000000000000000000000000000000000000000000000000000000000000001"

        val res = EvmAbiAndRlp.decodeResolveDomain("satoshi", mockHex)
        assertNotNull(res)
        assertEquals("satoshi", res?.stem)
        assertTrue(res!!.owner.equals("0x2791Bca1f2de4661ED88A30C99A7a9449Aa84174", ignoreCase = true))
        assertEquals(0x67570000L, res.expiresAtEpochSeconds)
        assertTrue(res.isActive)
    }

    @Test
    fun testSignEip155TransactionCreatesValidSignedEvmPayload() {
        val (account, _) = Bip39HdWallet.createNewIdentity(12)
        val signedHex = EvmAbiAndRlp.signEip155Transaction(
            account = account,
            nonce = BigInteger.ZERO,
            gasPrice = BigInteger.valueOf(30_000_000_000L),
            gasLimit = BigInteger.valueOf(250_000L),
            toAddress = JapIdPolygon.DEFAULT_IDENTITY_REGISTRY_ADDRESS,
            valueWei = BigInteger.ZERO,
            dataHex = EvmAbiAndRlp.encodeRegisterDomain("satoshi"),
            chainId = JapIdPolygon.CHAIN_ID
        )

        assertTrue(signedHex.startsWith("0x"))
        assertTrue(signedHex.length > 200)
        account.wipe()
    }
}

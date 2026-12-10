package com.example.crypto

import com.example.crypto.KeccakAndAddress.hexToBytes
import com.example.crypto.KeccakAndAddress.toHex
import java.math.BigInteger

data class OnChainDomainResolution(
    val stem: String,
    val owner: String,
    val expiresAtEpochSeconds: Long,
    val isActive: Boolean
)

object EvmAbiAndRlp {

    // Function Selectors (keccak256 signature prefix)
    const val SELECTOR_REGISTER_DOMAIN = "0xa5cad08a" // registerDomain(string)
    const val SELECTOR_RENEW_DOMAIN = "0xf5fb9de3"    // renewDomain(string)
    const val SELECTOR_TRANSFER_DOMAIN = "0x19fbe87e" // transferDomain(string,address)
    const val SELECTOR_RESOLVE_DOMAIN = "0x364460f3"  // resolveDomain(string)
    const val SELECTOR_IS_AVAILABLE = "0x32752b09"    // isDomainAvailable(string)

    // ==================== ABI ENCODING ====================

    fun encodeRegisterDomain(stem: String): String {
        val clean = stem.trim().lowercase()
        return SELECTOR_REGISTER_DOMAIN + encodeDynamicString(clean)
    }

    fun encodeRenewDomain(stem: String): String {
        val clean = stem.trim().lowercase()
        return SELECTOR_RENEW_DOMAIN + encodeDynamicString(clean)
    }

    fun encodeTransferDomain(stem: String, newOwner: String): String {
        val cleanStem = stem.trim().lowercase()
        val cleanOwner = newOwner.trim().lowercase().removePrefix("0x")
        require(cleanOwner.length == 40) { "Invalid recipient address" }

        // Head: offset to string (0x40 = 64 bytes) + newOwner (32 bytes padded)
        val offsetHead = "0000000000000000000000000000000000000000000000000000000000000040"
        val ownerHead = "000000000000000000000000$cleanOwner"

        // Tail: string data
        val stringTail = encodeStringTail(cleanStem)
        return SELECTOR_TRANSFER_DOMAIN + offsetHead + ownerHead + stringTail
    }

    fun encodeResolveDomain(stem: String): String {
        val clean = stem.trim().lowercase()
        return SELECTOR_RESOLVE_DOMAIN + encodeDynamicString(clean)
    }

    fun encodeIsDomainAvailable(stem: String): String {
        val clean = stem.trim().lowercase()
        return SELECTOR_IS_AVAILABLE + encodeDynamicString(clean)
    }

    private fun encodeDynamicString(s: String): String {
        // Offset to string payload: 0x20 = 32 bytes
        val offset = "0000000000000000000000000000000000000000000000000000000000000020"
        return offset + encodeStringTail(s)
    }

    private fun encodeStringTail(s: String): String {
        val utf8 = s.encodeToByteArray()
        val lenHex = BigInteger.valueOf(utf8.size.toLong()).toString(16).padStart(64, '0')
        val padCount = if (utf8.size % 32 == 0) 0 else 32 - (utf8.size % 32)
        val dataPadded = utf8 + ByteArray(padCount)
        return lenHex + dataPadded.toHex()
    }

    // ==================== ABI DECODING ====================

    fun decodeResolveDomain(stem: String, hexResult: String?): OnChainDomainResolution? {
        if (hexResult == null || hexResult.isBlank() || hexResult == "0x") return null
        val clean = hexResult.trim().removePrefix("0x")
        // Expected: 3 words (96 bytes = 192 hex chars)
        if (clean.length < 192) return null
        return runCatching {
            val ownerWord = clean.substring(0, 64)
            val expiresWord = clean.substring(64, 128)
            val activeWord = clean.substring(128, 192)

            val ownerAddr = "0x" + ownerWord.takeLast(40)
            val checksumOwner = KeccakAndAddress.toEip55ChecksumAddress(ownerAddr)
            val expiresAt = BigInteger(expiresWord, 16).toLong()
            val isActive = BigInteger(activeWord, 16) != BigInteger.ZERO

            OnChainDomainResolution(
                stem = stem.trim().lowercase(),
                owner = checksumOwner,
                expiresAtEpochSeconds = expiresAt,
                isActive = isActive
            )
        }.getOrNull()
    }

    fun decodeIsDomainAvailable(hexResult: String?): Boolean? {
        if (hexResult == null || hexResult.isBlank() || hexResult == "0x") return null
        val clean = hexResult.trim().removePrefix("0x")
        if (clean.length < 64) return null
        return runCatching {
            BigInteger(clean.take(64), 16) != BigInteger.ZERO
        }.getOrNull()
    }

    // ==================== RLP ENCODING ====================

    fun rlpEncodeBytes(b: ByteArray): ByteArray {
        if (b.size == 1 && (b[0].toInt() and 0xFF) < 0x80) {
            return b
        }
        return if (b.size <= 55) {
            byteArrayOf((0x80 + b.size).toByte()) + b
        } else {
            val lenBytes = toMinimalBigEndianBytes(b.size)
            byteArrayOf((0xb7 + lenBytes.size).toByte()) + lenBytes + b
        }
    }

    fun rlpEncodeBigInteger(n: BigInteger): ByteArray {
        if (n <= BigInteger.ZERO) {
            return byteArrayOf(0x80.toByte()) // empty byte string
        }
        val raw = n.toByteArray()
        val trimmed = if (raw.isNotEmpty() && raw[0] == 0.toByte()) {
            raw.copyOfRange(1, raw.size)
        } else raw
        return rlpEncodeBytes(trimmed)
    }

    fun rlpEncodeList(items: List<ByteArray>): ByteArray {
        var totalLen = 0
        for (item in items) totalLen += item.size
        val payload = ByteArray(totalLen)
        var pos = 0
        for (item in items) {
            System.arraycopy(item, 0, payload, pos, item.size)
            pos += item.size
        }
        return if (totalLen <= 55) {
            byteArrayOf((0xc0 + totalLen).toByte()) + payload
        } else {
            val lenBytes = toMinimalBigEndianBytes(totalLen)
            byteArrayOf((0xf7 + lenBytes.size).toByte()) + lenBytes + payload
        }
    }

    private fun toMinimalBigEndianBytes(value: Int): ByteArray {
        val b = BigInteger.valueOf(value.toLong()).toByteArray()
        return if (b.isNotEmpty() && b[0] == 0.toByte()) {
            b.copyOfRange(1, b.size)
        } else b
    }

    // ==================== TRANSACTION SIGNING ====================

    /**
     * Signs an authoritative EIP-155 transaction using the BIP-39 HD Account private key.
     * Returns the serialized hex payload ready for eth_sendRawTransaction.
     */
    fun signEip155Transaction(
        account: DerivedHdAccount,
        nonce: BigInteger,
        gasPrice: BigInteger,
        gasLimit: BigInteger,
        toAddress: String,
        valueWei: BigInteger,
        dataHex: String,
        chainId: Int
    ): String {
        val cleanTo = toAddress.trim().removePrefix("0x")
        val toBytes = cleanTo.hexToBytes()
        val dataBytes = dataHex.trim().removePrefix("0x").hexToBytes()

        // 1. Construct EIP-155 Unsigned List:
        // [nonce, gasPrice, gasLimit, to, value, data, chainId, 0, 0]
        val unsignedItems = listOf(
            rlpEncodeBigInteger(nonce),
            rlpEncodeBigInteger(gasPrice),
            rlpEncodeBigInteger(gasLimit),
            rlpEncodeBytes(toBytes),
            rlpEncodeBigInteger(valueWei),
            rlpEncodeBytes(dataBytes),
            rlpEncodeBigInteger(BigInteger.valueOf(chainId.toLong())),
            byteArrayOf(0x80.toByte()),
            byteArrayOf(0x80.toByte())
        )
        val unsignedRlp = rlpEncodeList(unsignedItems)

        // 2. Hash with Keccak256
        val txHash = KeccakAndAddress.keccak256(unsignedRlp)

        // 3. Sign hash with private key
        val sigHex = Bip39HdWallet.signDigest(txHash, account.privateKeyBytes)
        val sigBytes = sigHex.removePrefix("0x").hexToBytes()
        val rBytes = sigBytes.copyOfRange(0, 32)
        val sBytes = sigBytes.copyOfRange(32, 64)
        val vRaw = sigBytes[64].toInt() and 0xFF
        val recId = if (vRaw >= 27) vRaw - 27 else vRaw

        // EIP-155 v calculation: v = recId + chainId * 2 + 35
        val vEip155 = BigInteger.valueOf(recId.toLong() + chainId.toLong() * 2L + 35L)

        // 4. Construct Signed List:
        // [nonce, gasPrice, gasLimit, to, value, data, v, r, s]
        val signedItems = listOf(
            rlpEncodeBigInteger(nonce),
            rlpEncodeBigInteger(gasPrice),
            rlpEncodeBigInteger(gasLimit),
            rlpEncodeBytes(toBytes),
            rlpEncodeBigInteger(valueWei),
            rlpEncodeBytes(dataBytes),
            rlpEncodeBigInteger(vEip155),
            rlpEncodeBigInteger(BigInteger(1, rBytes)),
            rlpEncodeBigInteger(BigInteger(1, sBytes))
        )
        val signedRlp = rlpEncodeList(signedItems)
        return "0x" + signedRlp.toHex()
    }
}

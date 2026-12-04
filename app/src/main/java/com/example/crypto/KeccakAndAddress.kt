package com.example.crypto

import com.example.domain.JapIdPolygon
import com.example.domain.MultisigTransactionKind
import org.bouncycastle.crypto.digests.KeccakDigest
import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.SecureRandom

object KeccakAndAddress {
    private val EVM_HEX_REGEX = Regex("^0x[0-9a-fA-F]{40}$")
    private val secureRandom = SecureRandom()

    fun keccak256(input: ByteArray): ByteArray {
        val digest = KeccakDigest(256)
        digest.update(input, 0, input.size)
        val out = ByteArray(32)
        digest.doFinal(out, 0)
        return out
    }

    fun isValidAddress(raw: String?): Boolean =
        raw != null && EVM_HEX_REGEX.matches(raw.trim())

    fun toEip55ChecksumAddress(raw: String): String {
        val clean = raw.trim().lowercase().removePrefix("0x")
        require(clean.length == 40 && clean.all { it in '0'..'9' || it in 'a'..'f' }) {
            "Invalid 20-byte EVM address"
        }
        val hashHex = keccak256(clean.encodeToByteArray()).toHex()
        val sb = StringBuilder("0x")
        for (i in clean.indices) {
            val ch = clean[i]
            if (ch in 'a'..'f') {
                val nibble = hashHex[i].digitToInt(16)
                sb.append(if (nibble >= 8) ch.uppercaseChar() else ch)
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun deriveDomainTokenId(stem: String): String {
        val hash = keccak256("jap:${stem.trim().lowercase()}".encodeToByteArray())
        return "#${BigInteger(1, hash).toString(10).take(12)}"
    }

    fun deriveDeterministicSafeAddress(accountAddress: String): String {
        val cleanHex = if (isValidAddress(accountAddress)) {
            accountAddress.trim().lowercase().removePrefix("0x")
        } else {
            "0000000000000000000000000000000000000000"
        }
        val chainIdBytes = BigInteger.valueOf(JapIdPolygon.CHAIN_ID.toLong()).toUint256Bytes()
        val packed = "JAP_ID_SAFE_V1".encodeToByteArray() + chainIdBytes + cleanHex.hexToBytes()
        val digest = keccak256(packed)
        val raw20 = "0x" + digest.copyOfRange(12, 32).toHex()
        return toEip55ChecksumAddress(raw20)
    }

    fun computeSafeTxHash(
        safeAddress: String,
        toAddress: String,
        amountDisplay: String,
        dataHex: String,
        operation: Int,
        nonce: Int,
        kind: MultisigTransactionKind
    ): String {
        val cleanSafe = if (isValidAddress(safeAddress)) safeAddress.trim().lowercase().removePrefix("0x")
        else "0000000000000000000000000000000000000000"
        val cleanTo = if (isValidAddress(toAddress)) toAddress.trim().lowercase().removePrefix("0x")
        else "0000000000000000000000000000000000000000"
        val normalizedData = if (Regex("^0x[0-9a-fA-F]*$").matches(dataHex.trim())) {
            dataHex.trim().lowercase()
        } else {
            "0x"
        }
        val packed = "JAP_SAFE_TX_V1".encodeToByteArray() +
            BigInteger.valueOf(JapIdPolygon.CHAIN_ID.toLong()).toUint256Bytes() +
            cleanSafe.hexToBytes() +
            cleanTo.hexToBytes() +
            amountDisplay.trim().encodeToByteArray() +
            normalizedData.encodeToByteArray() +
            byteArrayOf((operation and 0xFF).toByte()) +
            BigInteger.valueOf(nonce.toLong()).toUint256Bytes() +
            kind.name.lowercase().encodeToByteArray()
        return "0x" + keccak256(packed).toHex()
    }

    fun randomHex(byteCount: Int = 16): String {
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return bytes.toHex()
    }

    fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    fun String.hexToBytes(): ByteArray {
        val clean = trim().removePrefix("0x").removePrefix("0X")
        require(clean.length % 2 == 0) { "Odd hex length" }
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private fun BigInteger.toUint256Bytes(): ByteArray {
        val raw = toByteArray()
        val out = ByteArray(32)
        val srcPos = if (raw.size > 32) raw.size - 32 else 0
        val copyLen = minOf(raw.size, 32)
        System.arraycopy(raw, srcPos, out, 32 - copyLen, copyLen)
        return out
    }
}

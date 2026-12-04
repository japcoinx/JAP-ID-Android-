package com.example.crypto

import cash.z.ecc.android.bip39.Mnemonics
import com.example.crypto.KeccakAndAddress.hexToBytes
import com.example.crypto.KeccakAndAddress.toHex
import com.example.domain.JapIdIdentity
import com.example.domain.WalletConnectionMode
import org.bouncycastle.asn1.x9.X9IntegerConverter
import org.bouncycastle.crypto.generators.PKCS5S2ParametersGenerator
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.digests.SHA512Digest
import org.bouncycastle.crypto.macs.HMac
import org.bouncycastle.crypto.params.ECDomainParameters
import org.bouncycastle.crypto.params.ECPrivateKeyParameters
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.signers.ECDSASigner
import org.bouncycastle.crypto.signers.HMacDSAKCalculator
import org.bouncycastle.jce.ECNamedCurveTable
import org.bouncycastle.math.ec.ECAlgorithms
import org.bouncycastle.math.ec.ECPoint
import org.bouncycastle.math.ec.custom.sec.SecP256K1Curve
import java.math.BigInteger
import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class DerivedHdAccount(
    val mnemonic: String,
    val privateKeyBytes: ByteArray,
    val addressLower: String,
    val checksumAddress: String
) {
    fun wipe() {
        privateKeyBytes.fill(0)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DerivedHdAccount) return false
        return addressLower == other.addressLower
    }

    override fun hashCode(): Int = addressLower.hashCode()
}

object Bip39HdWallet {
    private val CURVE_PARAMS = ECNamedCurveTable.getParameterSpec("secp256k1")
    private val EC_DOMAIN = ECDomainParameters(
        CURVE_PARAMS.curve,
        CURVE_PARAMS.g,
        CURVE_PARAMS.n,
        CURVE_PARAMS.h
    )
    private val HALF_CURVE_ORDER: BigInteger = CURVE_PARAMS.n.shiftRight(1)

    fun createNewIdentity(wordCount: Int = 12): Pair<DerivedHdAccount, JapIdIdentity> {
        val wc = if (wordCount == 24) Mnemonics.WordCount.COUNT_24 else Mnemonics.WordCount.COUNT_12
        val code = Mnemonics.MnemonicCode(wc)
        val phrase = code.words.joinToString(" ") { String(it) }
        val account = deriveAccountFromMnemonic(phrase)
        val identity = JapIdIdentity.fromPolygonAddress(
            validatedAddress = account.addressLower,
            checksumAddress = account.checksumAddress,
            connectionMode = WalletConnectionMode.LOCAL_HD_KEY
        )
        return account to identity
    }

    fun importIdentity(rawMnemonic: String): Pair<DerivedHdAccount, JapIdIdentity> {
        val normalized = normalizeMnemonic(rawMnemonic)
        val account = deriveAccountFromMnemonic(normalized)
        val identity = JapIdIdentity.fromPolygonAddress(
            validatedAddress = account.addressLower,
            checksumAddress = account.checksumAddress,
            connectionMode = WalletConnectionMode.LOCAL_HD_KEY
        )
        return account to identity
    }

    fun normalizeMnemonic(raw: String): String =
        raw.trim().lowercase().replace(Regex("\\s+"), " ")

    fun validateMnemonicWords(raw: String): Boolean {
        val normalized = normalizeMnemonic(raw)
        val words = normalized.split(" ").filter { it.isNotEmpty() }
        if (words.size != 12 && words.size != 24) return false
        return runCatching {
            Mnemonics.MnemonicCode(normalized).validate()
            true
        }.getOrDefault(false)
    }

    fun deriveAccountFromMnemonic(rawMnemonic: String): DerivedHdAccount {
        val normalized = normalizeMnemonic(rawMnemonic)
        val words = normalized.split(" ").filter { it.isNotEmpty() }
        require(words.size == 12 || words.size == 24) {
            "Recovery phrase must contain 12 or 24 BIP-39 words."
        }
        val mnemonicCode = Mnemonics.MnemonicCode(normalized)
        mnemonicCode.validate()

        val gen = PKCS5S2ParametersGenerator(SHA512Digest())
        gen.init(normalized.toByteArray(Charsets.UTF_8), "mnemonic".toByteArray(Charsets.UTF_8), 2048)
        val seed = (gen.generateDerivedParameters(512) as KeyParameter).key

        // BIP-32 Master Key from seed
        var (key, chainCode) = hmacSha512("Bitcoin seed".encodeToByteArray(), seed)

        // Ethereum / Polygon BIP-44 path: m/44'/60'/0'/0/0
        val path = intArrayOf(
            44 or 0x80000000.toInt(),
            60 or 0x80000000.toInt(),
            0 or 0x80000000.toInt(),
            0,
            0
        )
        for (index in path) {
            val child = deriveChildKey(key, chainCode, index)
            key = child.first
            chainCode = child.second
        }

        val privInt = BigInteger(1, key)
        val pubPoint = EC_DOMAIN.g.multiply(privInt).normalize()
        val encodedPub = pubPoint.getEncoded(false) // 65 bytes: 0x04 + X(32) + Y(32)
        val addressBytes = KeccakAndAddress.keccak256(encodedPub.copyOfRange(1, 65)).copyOfRange(12, 32)
        val addrLower = "0x" + addressBytes.toHex()
        val checksum = KeccakAndAddress.toEip55ChecksumAddress(addrLower)

        return DerivedHdAccount(
            mnemonic = normalized,
            privateKeyBytes = key,
            addressLower = addrLower,
            checksumAddress = checksum
        )
    }

    private fun deriveChildKey(
        parentKey: ByteArray,
        parentChainCode: ByteArray,
        index: Int
    ): Pair<ByteArray, ByteArray> {
        val hardened = (index and 0x80000000.toInt()) != 0
        val data = ByteBuffer.allocate(37)
        if (hardened) {
            data.put(0.toByte())
            data.put(parentKey)
        } else {
            val pubCompressed = EC_DOMAIN.g.multiply(BigInteger(1, parentKey)).normalize().getEncoded(true)
            data.put(pubCompressed)
        }
        data.putInt(index)

        val (il, ir) = hmacSha512(parentChainCode, data.array())
        val ilInt = BigInteger(1, il)
        val parentInt = BigInteger(1, parentKey)
        val childInt = ilInt.add(parentInt).mod(EC_DOMAIN.n)
        return childInt.to32Bytes() to ir
    }

    private fun hmacSha512(key: ByteArray, data: ByteArray): Pair<ByteArray, ByteArray> {
        val hmac = HMac(SHA512Digest())
        hmac.init(KeyParameter(key))
        hmac.update(data, 0, data.size)
        val out = ByteArray(64)
        hmac.doFinal(out, 0)
        return out.copyOfRange(0, 32) to out.copyOfRange(32, 64)
    }

    fun signPersonalMessage(message: String, privateKeyBytes: ByteArray): String {
        val prefix = "\u0019Ethereum Signed Message:\n${message.encodeToByteArray().size}"
        val digest = KeccakAndAddress.keccak256(prefix.encodeToByteArray() + message.encodeToByteArray())
        return signDigest(digest, privateKeyBytes)
    }

    fun signDigest(digest: ByteArray, privateKeyBytes: ByteArray): String {
        val privInt = BigInteger(1, privateKeyBytes)
        val signer = ECDSASigner(HMacDSAKCalculator(SHA256Digest()))
        signer.init(true, ECPrivateKeyParameters(privInt, EC_DOMAIN))
        val sig = signer.generateSignature(digest)
        val r = sig[0]
        var s = sig[1]
        if (s > HALF_CURVE_ORDER) {
            s = EC_DOMAIN.n.subtract(s)
        }

        val expectedPub = EC_DOMAIN.g.multiply(privInt).normalize()
        var recId = -1
        for (i in 0..3) {
            val recovered = recoverFromSignature(i, r, s, digest)
            if (recovered != null && recovered == expectedPub) {
                recId = i
                break
            }
        }
        require(recId >= 0) { "Failed to compute ECDSA recovery ID" }

        val rBytes = r.to32Bytes()
        val sBytes = s.to32Bytes()
        val vByte = (recId + 27).toByte()
        return "0x" + (rBytes + sBytes + byteArrayOf(vByte)).toHex()
    }

    fun recoverMessageAddress(message: String, signatureHex: String): String? {
        return runCatching {
            val sigBytes = signatureHex.hexToBytes()
            require(sigBytes.size == 65) { "Invalid signature length" }
            val r = BigInteger(1, sigBytes.copyOfRange(0, 32))
            val s = BigInteger(1, sigBytes.copyOfRange(32, 64))
            var v = sigBytes[64].toInt() and 0xFF
            if (v >= 27) v -= 27
            require(v in 0..3) { "Invalid v recovery value" }

            val msgBytes = message.encodeToByteArray()
            val prefix = "\u0019Ethereum Signed Message:\n${msgBytes.size}".encodeToByteArray()
            val digest = KeccakAndAddress.keccak256(prefix + msgBytes)

            val point = recoverFromSignature(v, r, s, digest) ?: return null
            val encoded = point.normalize().getEncoded(false)
            val addrBytes = KeccakAndAddress.keccak256(encoded.copyOfRange(1, 65)).copyOfRange(12, 32)
            "0x" + addrBytes.toHex()
        }.getOrNull()
    }

    private fun recoverFromSignature(recId: Int, r: BigInteger, s: BigInteger, messageDigest: ByteArray): ECPoint? {
        val n = EC_DOMAIN.n
        val i = BigInteger.valueOf(recId.toLong() / 2)
        val x = r.add(i.multiply(n))
        val prime = SecP256K1Curve.q
        if (x >= prime) return null

        val rPoint = decompressKey(x, (recId and 1) == 1)
        if (!rPoint.multiply(n).isInfinity) return null

        val e = BigInteger(1, messageDigest)
        val eInv = BigInteger.ZERO.subtract(e).mod(n)
        val rInv = r.modInverse(n)
        val srInv = rInv.multiply(s).mod(n)
        val eInvrInv = rInv.multiply(eInv).mod(n)
        val q = ECAlgorithms.sumOfTwoMultiplies(EC_DOMAIN.g, eInvrInv, rPoint, srInv)
        return q.normalize()
    }

    private fun decompressKey(xBN: BigInteger, yBit: Boolean): ECPoint {
        val x9 = X9IntegerConverter()
        val compEnc = x9.integerToBytes(xBN, 1 + x9.getByteLength(EC_DOMAIN.curve))
        compEnc[0] = if (yBit) 0x03 else 0x02
        return EC_DOMAIN.curve.decodePoint(compEnc)
    }

    private fun BigInteger.to32Bytes(): ByteArray {
        val raw = toByteArray()
        val out = ByteArray(32)
        val srcPos = if (raw.size > 32) raw.size - 32 else 0
        val len = minOf(raw.size, 32)
        System.arraycopy(raw, srcPos, out, 32 - len, len)
        return out
    }
}

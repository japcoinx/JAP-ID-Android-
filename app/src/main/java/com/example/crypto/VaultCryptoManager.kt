package com.example.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import org.json.JSONObject
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

enum class VaultUnlockMethod(val wireName: String) {
    BIOMETRIC_KEYSTORE("biometric_keystore"),
    PASSCODE_PBKDF2("passcode_pbkdf2")
}

data class DidSeedEntry(
    val did: String,
    val address: String,
    val handle: String?,
    val mnemonic: String,
    val isCurrentDid: Boolean = false
)

data class EncryptedVaultEnvelope(
    val version: Int = 2,
    val method: VaultUnlockMethod,
    val ivB64: String,
    val ciphertextB64: String,
    val passcodeSaltB64: String? = null,
    val biometricWrapIvB64: String? = null,
    val biometricWrappedDekB64: String? = null,
    val passcodeWrapSaltB64: String? = null,
    val passcodeWrapIvB64: String? = null,
    val passcodeWrappedDekB64: String? = null,
    val enrolledAtEpochSeconds: Long = System.currentTimeMillis() / 1000L
)

data class VaultPlaintextPayload(
    val activeAddress: String? = null,
    val backupMnemonic: String? = null,
    val didMnemonics: Map<String, String> = emptyMap(), // did.lowercase() -> mnemonic
    val mailPrivateKeys: Map<String, String> = emptyMap() // address.lowercase() -> pkcs8B64
)

object VaultCryptoManager {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEYSTORE_ALIAS = "japid_vault_master_key_v2"
    private const val PBKDF2_ITERATIONS = 310_000
    private val secureRandom = SecureRandom()

    fun isBiometricAvailable(context: Context): Boolean {
        val bm = BiometricManager.from(context)
        val res = bm.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
        return res == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun promptBiometric(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onError(errString.toString())
            }

            override fun onAuthenticationFailed() {
                onError("Biometric authentication not recognized.")
            }
        }
        val prompt = BiometricPrompt(activity, executor, callback)
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()
        prompt.authenticate(promptInfo)
    }

    private fun getOrCreateKeystoreAesKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        kg.init(spec)
        return kg.generateKey()
    }

    fun deleteKeystoreKey() {
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(KEYSTORE_ALIAS)) {
                ks.deleteEntry(KEYSTORE_ALIAS)
            }
        }
    }

    fun encryptWithPasscode(
        payload: VaultPlaintextPayload,
        passcode: String
    ): Pair<EncryptedVaultEnvelope, ByteArray> {
        require(passcode.trim().length >= 6) { "Vault passcode must be at least 6 characters." }
        val dek = ByteArray(32).also { secureRandom.nextBytes(it) }
        return encryptWithExistingDekAndPasscode(payload, dek, passcode) to dek
    }

    fun encryptWithExistingDekAndPasscode(
        payload: VaultPlaintextPayload,
        dek: ByteArray,
        passcode: String
    ): EncryptedVaultEnvelope {
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val payloadBytes = serializePayload(payload).encodeToByteArray()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(dek, "AES"), GCMParameterSpec(128, iv))
        val ciphertext = cipher.doFinal(payloadBytes)

        val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
        val wrapIv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val kek = derivePasscodeKek(passcode, salt)
        val wrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
        wrapCipher.init(Cipher.ENCRYPT_MODE, kek, GCMParameterSpec(128, wrapIv))
        val wrappedDek = wrapCipher.doFinal(dek)

        return EncryptedVaultEnvelope(
            method = VaultUnlockMethod.PASSCODE_PBKDF2,
            ivB64 = Base64.getEncoder().encodeToString(iv),
            ciphertextB64 = Base64.getEncoder().encodeToString(ciphertext),
            passcodeWrapSaltB64 = Base64.getEncoder().encodeToString(salt),
            passcodeWrapIvB64 = Base64.getEncoder().encodeToString(wrapIv),
            passcodeWrappedDekB64 = Base64.getEncoder().encodeToString(wrappedDek)
        )
    }

    fun encryptWithBiometricKeystore(
        payload: VaultPlaintextPayload,
        optionalFallbackPasscode: String? = null
    ): Pair<EncryptedVaultEnvelope, ByteArray> {
        val dek = ByteArray(32).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val payloadBytes = serializePayload(payload).encodeToByteArray()

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(dek, "AES"), GCMParameterSpec(128, iv))
        val ciphertext = cipher.doFinal(payloadBytes)

        val masterKey = getOrCreateKeystoreAesKey()
        val bioWrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
        bioWrapCipher.init(Cipher.ENCRYPT_MODE, masterKey)
        val bioWrapIv = bioWrapCipher.iv
        val bioWrappedDek = bioWrapCipher.doFinal(dek)

        var pcSaltB64: String? = null
        var pcIvB64: String? = null
        var pcWrappedB64: String? = null
        if (!optionalFallbackPasscode.isNullOrBlank()) {
            require(optionalFallbackPasscode.trim().length >= 6) {
                "Backup passcode must be at least 6 characters."
            }
            val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
            val wrapIv = ByteArray(12).also { secureRandom.nextBytes(it) }
            val kek = derivePasscodeKek(optionalFallbackPasscode, salt)
            val wrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
            wrapCipher.init(Cipher.ENCRYPT_MODE, kek, GCMParameterSpec(128, wrapIv))
            val wrapped = wrapCipher.doFinal(dek)
            pcSaltB64 = Base64.getEncoder().encodeToString(salt)
            pcIvB64 = Base64.getEncoder().encodeToString(wrapIv)
            pcWrappedB64 = Base64.getEncoder().encodeToString(wrapped)
        }

        val envelope = EncryptedVaultEnvelope(
            method = VaultUnlockMethod.BIOMETRIC_KEYSTORE,
            ivB64 = Base64.getEncoder().encodeToString(iv),
            ciphertextB64 = Base64.getEncoder().encodeToString(ciphertext),
            biometricWrapIvB64 = Base64.getEncoder().encodeToString(bioWrapIv),
            biometricWrappedDekB64 = Base64.getEncoder().encodeToString(bioWrappedDek),
            passcodeWrapSaltB64 = pcSaltB64,
            passcodeWrapIvB64 = pcIvB64,
            passcodeWrappedDekB64 = pcWrappedB64
        )
        return envelope to dek
    }

    fun reencryptWithDek(
        existing: EncryptedVaultEnvelope,
        dek: ByteArray,
        payload: VaultPlaintextPayload
    ): EncryptedVaultEnvelope {
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(dek, "AES"), GCMParameterSpec(128, iv))
        val ciphertext = cipher.doFinal(serializePayload(payload).encodeToByteArray())
        return existing.copy(
            ivB64 = Base64.getEncoder().encodeToString(iv),
            ciphertextB64 = Base64.getEncoder().encodeToString(ciphertext)
        )
    }

    fun decryptWithPasscode(
        envelope: EncryptedVaultEnvelope,
        passcode: String
    ): Pair<VaultPlaintextPayload, ByteArray> {
        val saltB64 = envelope.passcodeWrapSaltB64
            ?: throw IllegalStateException("No passcode factor configured on this vault.")
        val ivB64 = envelope.passcodeWrapIvB64
            ?: throw IllegalStateException("No passcode factor configured on this vault.")
        val wrappedB64 = envelope.passcodeWrappedDekB64
            ?: throw IllegalStateException("No passcode factor configured on this vault.")

        return try {
            val kek = derivePasscodeKek(passcode, Base64.getDecoder().decode(saltB64))
            val unwrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
            unwrapCipher.init(
                Cipher.DECRYPT_MODE,
                kek,
                GCMParameterSpec(128, Base64.getDecoder().decode(ivB64))
            )
            val dek = unwrapCipher.doFinal(Base64.getDecoder().decode(wrappedB64))
            val payload = decryptWithDek(envelope, dek)
            payload to dek
        } catch (_: Exception) {
            throw IllegalArgumentException("Incorrect vault passcode.")
        }
    }

    fun decryptWithBiometricKeystore(
        envelope: EncryptedVaultEnvelope
    ): Pair<VaultPlaintextPayload, ByteArray> {
        val ivB64 = envelope.biometricWrapIvB64
            ?: throw IllegalStateException("No biometric keystore factor enrolled.")
        val wrappedB64 = envelope.biometricWrappedDekB64
            ?: throw IllegalStateException("No biometric keystore factor enrolled.")
        val masterKey = getOrCreateKeystoreAesKey()
        val unwrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
        unwrapCipher.init(
            Cipher.DECRYPT_MODE,
            masterKey,
            GCMParameterSpec(128, Base64.getDecoder().decode(ivB64))
        )
        val dek = unwrapCipher.doFinal(Base64.getDecoder().decode(wrappedB64))
        return decryptWithDek(envelope, dek) to dek
    }

    private fun decryptWithDek(envelope: EncryptedVaultEnvelope, dek: ByteArray): VaultPlaintextPayload {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(dek, "AES"),
            GCMParameterSpec(128, Base64.getDecoder().decode(envelope.ivB64))
        )
        val plaintext = cipher.doFinal(Base64.getDecoder().decode(envelope.ciphertextB64))
        return deserializePayload(String(plaintext, Charsets.UTF_8))
    }

    private fun derivePasscodeKek(passcode: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passcode.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }

    fun serializeEnvelope(env: EncryptedVaultEnvelope): String =
        JSONObject().apply {
            put("version", env.version)
            put("method", env.method.wireName)
            put("ivB64", env.ivB64)
            put("ciphertextB64", env.ciphertextB64)
            env.passcodeSaltB64?.let { put("passcodeSaltB64", it) }
            env.biometricWrapIvB64?.let { put("biometricWrapIvB64", it) }
            env.biometricWrappedDekB64?.let { put("biometricWrappedDekB64", it) }
            env.passcodeWrapSaltB64?.let { put("passcodeWrapSaltB64", it) }
            env.passcodeWrapIvB64?.let { put("passcodeWrapIvB64", it) }
            env.passcodeWrappedDekB64?.let { put("passcodeWrappedDekB64", it) }
            put("enrolledAtEpochSeconds", env.enrolledAtEpochSeconds)
        }.toString()

    fun deserializeEnvelope(json: String): EncryptedVaultEnvelope? = runCatching {
        val obj = JSONObject(json)
        val methodStr = obj.getString("method")
        val method = if (methodStr == VaultUnlockMethod.BIOMETRIC_KEYSTORE.wireName) {
            VaultUnlockMethod.BIOMETRIC_KEYSTORE
        } else {
            VaultUnlockMethod.PASSCODE_PBKDF2
        }
        EncryptedVaultEnvelope(
            version = obj.optInt("version", 2),
            method = method,
            ivB64 = obj.getString("ivB64"),
            ciphertextB64 = obj.getString("ciphertextB64"),
            passcodeSaltB64 = obj.optString("passcodeSaltB64").takeIf { it.isNotEmpty() },
            biometricWrapIvB64 = obj.optString("biometricWrapIvB64").takeIf { it.isNotEmpty() },
            biometricWrappedDekB64 = obj.optString("biometricWrappedDekB64").takeIf { it.isNotEmpty() },
            passcodeWrapSaltB64 = obj.optString("passcodeWrapSaltB64").takeIf { it.isNotEmpty() },
            passcodeWrapIvB64 = obj.optString("passcodeWrapIvB64").takeIf { it.isNotEmpty() },
            passcodeWrappedDekB64 = obj.optString("passcodeWrappedDekB64").takeIf { it.isNotEmpty() },
            enrolledAtEpochSeconds = obj.optLong("enrolledAtEpochSeconds", System.currentTimeMillis() / 1000L)
        )
    }.getOrNull()

    private fun serializePayload(p: VaultPlaintextPayload): String =
        JSONObject().apply {
            p.activeAddress?.let { put("activeAddress", it) }
            p.backupMnemonic?.let { put("backupMnemonic", it) }
            put("didMnemonics", JSONObject(p.didMnemonics))
            put("mailPrivateKeys", JSONObject(p.mailPrivateKeys))
        }.toString()

    private fun deserializePayload(json: String): VaultPlaintextPayload {
        val obj = JSONObject(json)
        val didMap = mutableMapOf<String, String>()
        obj.optJSONObject("didMnemonics")?.let { m ->
            m.keys().forEach { k -> didMap[k] = m.getString(k) }
        }
        val mailMap = mutableMapOf<String, String>()
        obj.optJSONObject("mailPrivateKeys")?.let { m ->
            m.keys().forEach { k -> mailMap[k] = m.getString(k) }
        }
        return VaultPlaintextPayload(
            activeAddress = obj.optString("activeAddress").takeIf { it.isNotEmpty() },
            backupMnemonic = obj.optString("backupMnemonic").takeIf { it.isNotEmpty() },
            didMnemonics = didMap,
            mailPrivateKeys = mailMap
        )
    }
}

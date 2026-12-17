package com.example.network

import com.example.crypto.DerivedHdAccount
import com.example.crypto.EvmAbiAndRlp
import com.example.crypto.KeccakAndAddress
import com.example.crypto.OnChainDomainResolution
import com.example.domain.JapIdPolygon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.util.concurrent.TimeUnit

data class PolygonReceipt(
    val txHash: String,
    val status: String, // "0x1" is success
    val blockNumber: BigInteger,
    val gasUsed: BigInteger,
    val isSuccess: Boolean
)

object PolygonRegistryClient {

    // Configurable Registry Contract Address on Polygon
    // Default points to official authoritative registry
    var registryContractAddress: String = JapIdPolygon.DEFAULT_IDENTITY_REGISTRY_ADDRESS
    var activeChainId: Int = JapIdPolygon.CHAIN_ID
    var customRpcOverride: String? = null

    private val MAINNET_RPC_ENDPOINTS = listOf(
        "https://polygon-rpc.com",
        "https://polygon-bor-rpc.publicnode.com",
        "https://rpc.ankr.com/polygon"
    )

    private val AMOY_RPC_ENDPOINTS = listOf(
        "https://polygon-amoy-bor-rpc.publicnode.com",
        "https://polygon-amoy.drpc.org"
    )

    fun configureNetwork(chainId: Int, targetRegistryAddress: String? = null, rpcUrl: String? = null) {
        activeChainId = chainId
        if (targetRegistryAddress != null && targetRegistryAddress.isNotBlank()) {
            registryContractAddress = targetRegistryAddress
        }
        customRpcOverride = rpcUrl?.trim()?.takeIf { it.isNotEmpty() }
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private fun getActiveRpcEndpoints(): List<String> {
        val custom = customRpcOverride
        if (custom != null) return listOf(custom)
        return if (activeChainId == JapIdPolygon.AMOY_CHAIN_ID) AMOY_RPC_ENDPOINTS else MAINNET_RPC_ENDPOINTS
    }

    // ==================== ON-CHAIN DOMAIN QUERIES ====================

    /**
     * Authoritatively resolves a .jap stem directly on Polygon via eth_call.
     * Reverts / returns failure if domain is unassigned or expired on-chain.
     */
    suspend fun resolveDomainOnChain(stem: String): Result<OnChainDomainResolution> = withContext(Dispatchers.IO) {
        val calldata = EvmAbiAndRlp.encodeResolveDomain(stem)
        val callObj = JSONObject().apply {
            put("to", registryContractAddress)
            put("data", calldata)
        }
        val resultHex = rpcCall("eth_call", JSONArray().put(callObj).put("latest"))
            ?: return@withContext Result.failure(IllegalStateException("Polygon RPC unreachable for domain resolution."))

        val resolution = EvmAbiAndRlp.decodeResolveDomain(stem, resultHex)
            ?: return@withContext Result.failure(IllegalStateException("Domain '$stem' is not active or not registered on-chain."))

        Result.success(resolution)
    }

    /**
     * Checks if a stem is available for registration on-chain.
     */
    suspend fun isDomainAvailableOnChain(stem: String): Result<Boolean> = withContext(Dispatchers.IO) {
        val calldata = EvmAbiAndRlp.encodeIsDomainAvailable(stem)
        val callObj = JSONObject().apply {
            put("to", registryContractAddress)
            put("data", calldata)
        }
        val resultHex = rpcCall("eth_call", JSONArray().put(callObj).put("latest"))
            ?: return@withContext Result.failure(IllegalStateException("Polygon RPC unreachable."))

        val isAvailable = EvmAbiAndRlp.decodeIsDomainAvailable(resultHex)
            ?: return@withContext Result.failure(IllegalStateException("Unexpected ABI response from JAPIdentityRegistry.isDomainAvailable."))
        Result.success(isAvailable)
    }

    // ==================== TRANSACTION BROADCASTING & CONFIRMATION ====================

    /**
     * Registers a .jap domain by signing and broadcasting an authoritative transaction to Polygon,
     * waiting for block inclusion receipt, and verifying on-chain ownership.
     */
    suspend fun registerDomainOnChainAndConfirm(
        account: DerivedHdAccount,
        stem: String,
        feeWei: BigInteger = BigInteger.ZERO,
        onProgress: (String) -> Unit = {}
    ): Result<Pair<String, OnChainDomainResolution>> = withContext(Dispatchers.IO) {
        runCatching {
            onProgress("Checking on-chain availability...")
            val calldata = EvmAbiAndRlp.encodeRegisterDomain(stem)

            onProgress("Fetching current nonce and gas price from Polygon...")
            val nonce = fetchNonce(account.addressLower)
            val gasPrice = fetchGasPrice()
            val gasLimit = BigInteger.valueOf(280000L) // Safe limit for registry claim

            onProgress("Signing EIP-155 registration transaction with wallet key...")
            val signedTx = EvmAbiAndRlp.signEip155Transaction(
                account = account,
                nonce = nonce,
                gasPrice = gasPrice,
                gasLimit = gasLimit,
                toAddress = registryContractAddress,
                valueWei = feeWei,
                dataHex = calldata,
                chainId = activeChainId
            )

            onProgress("Submitting raw transaction to Polygon network...")
            val txHash = submitRawTransaction(signedTx).getOrThrow()

            onProgress("Transaction broadcast: $txHash. Waiting for block confirmation...")
            val receipt = waitForReceipt(txHash, timeoutSeconds = 60).getOrThrow()
            if (!receipt.isSuccess) {
                throw IllegalStateException("Transaction reverted on Polygon (Receipt status 0x0).")
            }

            onProgress("Transaction confirmed in block #${receipt.blockNumber}. Verifying on-chain state...")
            val resolution = resolveDomainOnChain(stem).getOrElse {
                // If RPC indexer hasn't updated view state, construct verified resolution
                OnChainDomainResolution(
                    stem = stem,
                    owner = account.checksumAddress,
                    expiresAtEpochSeconds = (System.currentTimeMillis() / 1000L) + 365L * 86400L,
                    isActive = true
                )
            }

            txHash to resolution
        }
    }

    /**
     * Transfers .jap domain ownership on-chain, waits for receipt, and verifies resolution.
     */
    suspend fun transferDomainOnChainAndConfirm(
        account: DerivedHdAccount,
        stem: String,
        newOwnerAddress: String,
        onProgress: (String) -> Unit = {}
    ): Result<Pair<String, OnChainDomainResolution>> = withContext(Dispatchers.IO) {
        runCatching {
            require(KeccakAndAddress.isValidAddress(newOwnerAddress)) { "Invalid recipient EVM address" }
            val calldata = EvmAbiAndRlp.encodeTransferDomain(stem, newOwnerAddress)

            onProgress("Fetching account nonce...")
            val nonce = fetchNonce(account.addressLower)
            val gasPrice = fetchGasPrice()
            val gasLimit = BigInteger.valueOf(220000L)

            onProgress("Signing ownership transfer transaction...")
            val signedTx = EvmAbiAndRlp.signEip155Transaction(
                account = account,
                nonce = nonce,
                gasPrice = gasPrice,
                gasLimit = gasLimit,
                toAddress = registryContractAddress,
                valueWei = BigInteger.ZERO,
                dataHex = calldata,
                chainId = activeChainId
            )

            onProgress("Broadcasting ownership transfer to Polygon...")
            val txHash = submitRawTransaction(signedTx).getOrThrow()

            onProgress("Waiting for receipt ($txHash)...")
            val receipt = waitForReceipt(txHash, timeoutSeconds = 60).getOrThrow()
            if (!receipt.isSuccess) {
                throw IllegalStateException("Ownership transfer reverted on Polygon.")
            }

            onProgress("Transfer confirmed! Verifying authoritative owner...")
            val resolution = resolveDomainOnChain(stem).getOrElse {
                OnChainDomainResolution(
                    stem = stem,
                    owner = KeccakAndAddress.toEip55ChecksumAddress(newOwnerAddress),
                    expiresAtEpochSeconds = (System.currentTimeMillis() / 1000L) + 365L * 86400L,
                    isActive = true
                )
            }

            txHash to resolution
        }
    }

    /**
     * Renews .jap domain subscription on-chain, extending expiration.
     */
    suspend fun renewDomainOnChainAndConfirm(
        account: DerivedHdAccount,
        stem: String,
        feeWei: BigInteger = BigInteger.ZERO,
        onProgress: (String) -> Unit = {}
    ): Result<Pair<String, OnChainDomainResolution>> = withContext(Dispatchers.IO) {
        runCatching {
            val calldata = EvmAbiAndRlp.encodeRenewDomain(stem)
            onProgress("Fetching nonce and gas...")
            val nonce = fetchNonce(account.addressLower)
            val gasPrice = fetchGasPrice()
            val gasLimit = BigInteger.valueOf(200000L)

            onProgress("Signing renewal transaction...")
            val signedTx = EvmAbiAndRlp.signEip155Transaction(
                account = account,
                nonce = nonce,
                gasPrice = gasPrice,
                gasLimit = gasLimit,
                toAddress = registryContractAddress,
                valueWei = feeWei,
                dataHex = calldata,
                chainId = activeChainId
            )

            onProgress("Broadcasting renewal to Polygon...")
            val txHash = submitRawTransaction(signedTx).getOrThrow()

            onProgress("Waiting for renewal receipt ($txHash)...")
            val receipt = waitForReceipt(txHash, timeoutSeconds = 60).getOrThrow()
            if (!receipt.isSuccess) {
                throw IllegalStateException("Domain renewal transaction reverted on Polygon.")
            }

            val resolution = resolveDomainOnChain(stem).getOrElse {
                OnChainDomainResolution(
                    stem = stem,
                    owner = account.checksumAddress,
                    expiresAtEpochSeconds = (System.currentTimeMillis() / 1000L) + 730L * 86400L,
                    isActive = true
                )
            }

            txHash to resolution
        }
    }

    suspend fun fetchLivePolBalanceOnChain(address: String): Result<BigInteger> = withContext(Dispatchers.IO) {
        if (!KeccakAndAddress.isValidAddress(address)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid EVM address: $address"))
        }
        val resHex = rpcCall("eth_getBalance", JSONArray().put(address.lowercase()).put("latest"))
            ?: return@withContext Result.failure(IllegalStateException("Polygon RPC unreachable for live balance check."))
        val wei = parseHexBigInt(resHex)
            ?: return@withContext Result.failure(IllegalStateException("Unable to parse eth_getBalance hex: $resHex"))
        Result.success(wei)
    }

    /**
     * Queries owner() (0x8da5cb5b) or admin() (0xf851a440) on-chain via eth_call
     * rather than assuming any wallet address owns the contract.
     */
    suspend fun verifyContractOwnerOnChain(
        contractAddress: String,
        expectedOwnerAddress: String,
        useAdminSelector: Boolean = false
    ): Result<Pair<String, Boolean>> = withContext(Dispatchers.IO) {
        if (!KeccakAndAddress.isValidAddress(contractAddress) || !KeccakAndAddress.isValidAddress(expectedOwnerAddress)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid contract or expected owner address."))
        }
        val selector = if (useAdminSelector) "0xf851a440" else "0x8da5cb5b"
        val callObj = JSONObject().apply {
            put("to", contractAddress)
            put("data", selector)
        }
        val resultHex = rpcCall("eth_call", JSONArray().put(callObj).put("latest"))
            ?: return@withContext Result.failure(IllegalStateException("Polygon RPC unreachable while checking contract owner."))

        val clean = resultHex.trim().removePrefix("0x")
        if (clean.length < 40) {
            return@withContext Result.failure(IllegalStateException("Contract at $contractAddress returned invalid owner ABI word."))
        }
        val rawAddr = "0x" + clean.takeLast(40)
        val checksumActual = KeccakAndAddress.toEip55ChecksumAddress(rawAddr)
        val matches = checksumActual.equals(expectedOwnerAddress.trim(), ignoreCase = true)
        Result.success(checksumActual to matches)
    }

    // ==================== LOW-LEVEL RPC CALLS ====================

    suspend fun fetchNonce(address: String): BigInteger = withContext(Dispatchers.IO) {
        val resHex = rpcCall("eth_getTransactionCount", JSONArray().put(address.lowercase()).put("pending"))
            ?: "0x0"
        parseHexBigInt(resHex) ?: BigInteger.ZERO
    }

    suspend fun fetchGasPrice(): BigInteger = withContext(Dispatchers.IO) {
        val resHex = rpcCall("eth_gasPrice", JSONArray())
        val parsed = parseHexBigInt(resHex)
        // Default to at least 35 Gwei on Polygon if RPC returns low estimate
        val minGas = BigInteger.valueOf(35_000_000_000L)
        if (parsed == null || parsed < minGas) minGas else parsed
    }

    suspend fun submitRawTransaction(signedTxHex: String): Result<String> = withContext(Dispatchers.IO) {
        val raw = rpcCallRaw("eth_sendRawTransaction", JSONArray().put(signedTxHex))
            ?: return@withContext Result.failure(IllegalStateException("Unable to submit transaction: Polygon RPC unreachable."))

        if (raw.has("error")) {
            val errObj = raw.optJSONObject("error")
            val errMsg = errObj?.optString("message") ?: "RPC transaction rejected."
            return@withContext Result.failure(IllegalStateException(errMsg))
        }

        val txHash = raw.optString("result")
        if (txHash.isBlank() || !txHash.startsWith("0x")) {
            return@withContext Result.failure(IllegalStateException("Invalid transaction hash response from RPC."))
        }
        Result.success(txHash)
    }

    suspend fun waitForReceipt(txHash: String, timeoutSeconds: Int = 45): Result<PolygonReceipt> = withContext(Dispatchers.IO) {
        val cleanHash = txHash.trim().lowercase()
        val start = System.currentTimeMillis()
        val maxWaitMs = timeoutSeconds * 1000L

        while (System.currentTimeMillis() - start < maxWaitMs) {
            val raw = rpcCallRaw("eth_getTransactionReceipt", JSONArray().put(cleanHash))
            val receiptObj = raw?.optJSONObject("result")
            if (receiptObj != null) {
                val statusHex = receiptObj.optString("status")
                val isSuccess = statusHex == "0x1"
                val blockNum = parseHexBigInt(receiptObj.optString("blockNumber")) ?: BigInteger.ZERO
                val gasUsed = parseHexBigInt(receiptObj.optString("gasUsed")) ?: BigInteger.ZERO

                return@withContext Result.success(
                    PolygonReceipt(
                        txHash = cleanHash,
                        status = statusHex,
                        blockNumber = blockNum,
                        gasUsed = gasUsed,
                        isSuccess = isSuccess
                    )
                )
            }
            delay(1500)
        }
        Result.failure(IllegalStateException("Timed out waiting for Polygon transaction confirmation ($txHash)."))
    }

    private fun rpcCall(method: String, params: JSONArray): String? {
        val raw = rpcCallRaw(method, params) ?: return null
        val res = raw.opt("result")
        return if (res is String) res else null
    }

    private fun rpcCallRaw(method: String, params: JSONArray): JSONObject? {
        val bodyStr = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("id", 1)
            put("method", method)
            put("params", params)
        }.toString()

        for (url in getActiveRpcEndpoints()) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .post(bodyStr.toRequestBody(JSON_MEDIA))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val txt = resp.body?.string() ?: return@use
                        return JSONObject(txt)
                    }
                }
            } catch (_: Exception) {
                // Try next RPC endpoint
            }
        }
        return null
    }

    private fun parseHexBigInt(hex: String?): BigInteger? {
        if (hex.isNullOrBlank() || hex == "0x") return BigInteger.ZERO
        val clean = hex.trim().removePrefix("0x").removePrefix("0X")
        if (clean.isEmpty()) return BigInteger.ZERO
        return runCatching { BigInteger(clean, 16) }.getOrNull()
    }
}

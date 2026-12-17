package com.example.network

import com.example.BuildConfig
import com.example.crypto.KeccakAndAddress
import com.example.domain.JapIdPolygon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.math.BigDecimal
import java.math.BigInteger
import java.util.concurrent.TimeUnit

data class EtherscanBalanceResult(
    val chainId: Int,
    val address: String,
    val balanceWei: BigInteger,
    val balanceNative: BigDecimal
)

data class EtherscanTxReceiptStatus(
    val chainId: Int,
    val txHash: String,
    val isError: Boolean,
    val statusCode: String
)

data class EtherscanContractSourceStatus(
    val chainId: Int,
    val contractAddress: String,
    val contractName: String?,
    val isVerified: Boolean
)

/**
 * Unified Etherscan V2 Multi-Chain API Client (`https://api.etherscan.io/v2/api`).
 * Supports Polygon Mainnet (137), Polygon Amoy (80002), Ethereum (1), Base (8453), Arbitrum (42161), etc.
 * Reads API key securely from BuildConfig.ETHERSCAN_API_KEY (configured in AI Studio Secrets).
 */
class EtherscanV2Client(
    private val apiKeyProvider: () -> String = { "" },
    private val baseUrl: String = JapIdPolygon.ETHERSCAN_V2_BASE_URL
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    fun isApiKeyConfigured(): Boolean {
        val key = apiKeyProvider().trim()
        return key.isNotEmpty() && key != "MY_ETHERSCAN_API_KEY"
    }

    fun buildAccountBalanceUrl(chainId: Int, address: String, apiKey: String): String {
        val cleanAddr = address.trim()
        return "$baseUrl?chainid=$chainId&module=account&action=balance&address=$cleanAddr&tag=latest&apikey=$apiKey"
    }

    fun buildTxStatusUrl(chainId: Int, txHash: String, apiKey: String): String {
        val cleanTx = txHash.trim()
        return "$baseUrl?chainid=$chainId&module=transaction&action=gettxreceiptstatus&txhash=$cleanTx&apikey=$apiKey"
    }

    fun buildSourceCodeUrl(chainId: Int, contractAddress: String, apiKey: String): String {
        val cleanContract = contractAddress.trim()
        return "$baseUrl?chainid=$chainId&module=contract&action=getsourcecode&address=$cleanContract&apikey=$apiKey"
    }

    suspend fun getNativeBalance(
        chainId: Int,
        address: String
    ): Result<EtherscanBalanceResult> = withContext(Dispatchers.IO) {
        if (!KeccakAndAddress.isValidAddress(address)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid EVM address: $address"))
        }
        val key = requireConfiguredKey().getOrElse { return@withContext Result.failure(it) }
        val url = buildAccountBalanceUrl(chainId, address, key)
        executeEtherscanGet(url).mapCatching { json ->
            val status = json.optString("status")
            if (status != "1") {
                val msg = json.optString("result").ifBlank { json.optString("message") }
                throw IllegalStateException("Etherscan V2 error (chain $chainId): $msg")
            }
            val wei = BigInteger(json.optString("result", "0"))
            val native = wei.toBigDecimal().movePointLeft(18)
            EtherscanBalanceResult(
                chainId = chainId,
                address = KeccakAndAddress.toEip55ChecksumAddress(address),
                balanceWei = wei,
                balanceNative = native
            )
        }
    }

    suspend fun getTransactionReceiptStatus(
        chainId: Int,
        txHash: String
    ): Result<EtherscanTxReceiptStatus> = withContext(Dispatchers.IO) {
        val key = requireConfiguredKey().getOrElse { return@withContext Result.failure(it) }
        val url = buildTxStatusUrl(chainId, txHash, key)
        executeEtherscanGet(url).mapCatching { json ->
            val res = json.optJSONObject("result")
            val code = res?.optString("status") ?: json.optString("status", "")
            EtherscanTxReceiptStatus(
                chainId = chainId,
                txHash = txHash.trim().lowercase(),
                isError = code != "1",
                statusCode = code
            )
        }
    }

    suspend fun getContractVerificationStatus(
        chainId: Int,
        contractAddress: String
    ): Result<EtherscanContractSourceStatus> = withContext(Dispatchers.IO) {
        if (!KeccakAndAddress.isValidAddress(contractAddress)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid contract address: $contractAddress"))
        }
        val key = requireConfiguredKey().getOrElse { return@withContext Result.failure(it) }
        val url = buildSourceCodeUrl(chainId, contractAddress, key)
        executeEtherscanGet(url).mapCatching { json ->
            val arr = json.optJSONArray("result")
            val first = arr?.optJSONObject(0)
            val sourceCode = first?.optString("SourceCode").orEmpty()
            val name = first?.optString("ContractName").orEmpty().takeIf { it.isNotBlank() }
            EtherscanContractSourceStatus(
                chainId = chainId,
                contractAddress = KeccakAndAddress.toEip55ChecksumAddress(contractAddress),
                contractName = name,
                isVerified = sourceCode.isNotBlank()
            )
        }
    }

    private fun requireConfiguredKey(): Result<String> {
        val key = apiKeyProvider().trim()
        if (key.isEmpty() || key == "MY_ETHERSCAN_API_KEY") {
            return Result.failure(
                IllegalStateException("ETHERSCAN_API_KEY is not configured. Add it in the AI Studio Secrets panel.")
            )
        }
        return Result.success(key)
    }

    private fun executeEtherscanGet(url: String): Result<JSONObject> = runCatching {
        val req = Request.Builder().url(url).get().build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Etherscan V2 HTTP ${resp.code}")
            }
            val body = resp.body?.string() ?: throw IllegalStateException("Empty Etherscan V2 response")
            JSONObject(body)
        }
    }
}

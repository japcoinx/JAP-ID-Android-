package com.example.network

import com.example.crypto.KeccakAndAddress
import com.example.domain.JapDomainSubscription
import com.example.domain.JapIdPolygon
import com.example.domain.NftAssetItem
import com.example.domain.PortfolioAssetsResponse
import com.example.domain.PortfolioAssetsTotals
import com.example.domain.SubscriptionStatus
import com.example.domain.TokenAssetItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.util.Locale
import java.util.concurrent.TimeUnit

object PolygonPortfolioClient {
    private val RPC_ENDPOINTS = listOf(
        "https://polygon-rpc.com",
        "https://polygon-bor-rpc.publicnode.com"
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .build()

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private data class KnownToken(
        val symbol: String,
        val name: String,
        val contract: String?,
        val decimals: Int,
        val coingeckoId: String,
        val isStable: Boolean = false
    )

    private val KNOWN_TOKENS = listOf(
        KnownToken("POL", "Polygon Ecosystem Token", null, 18, "matic-network"),
        KnownToken("USDC", "USD Coin", "0x3c499c542cef5e3811e1192ce70d8cc03d5c3359", 6, "usd-coin", true),
        KnownToken("USDC.e", "Bridged USDC", "0x2791bca1f2de4661ed88a30c99a7a9449aa84174", 6, "usd-coin", true),
        KnownToken("USDT", "Tether USD", "0xc2132d05d31c914a87c6611c10748aeb04b58e8f", 6, "tether", true),
        KnownToken("WETH", "Wrapped Ether", "0x7ceb23fd6bc0add59e62ac25578270cff1b9f619", 18, "ethereum"),
        KnownToken("WBTC", "Wrapped Bitcoin", "0x1bfd67037b42cf73acf2047067bd4f2c47d9bfd6", 8, "bitcoin"),
        KnownToken("DAI", "Dai Stablecoin", "0x8f3cf7ad23cd3cadbd9735aff958023239c6a063", 18, "dai", true)
    )

    suspend fun fetchLivePolBalance(address: String): String? = withContext(Dispatchers.IO) {
        if (!KeccakAndAddress.isValidAddress(address)) return@withContext null
        val resultHex = rpcCall("eth_getBalance", JSONArray().put(address.lowercase()).put("latest"))
            ?: return@withContext null
        val wei = parseHexBigInt(resultHex) ?: return@withContext null
        val pol = toDecimal(wei, 18)
        String.format(Locale.US, "%.4f", pol)
    }

    suspend fun fetchPolygonPortfolio(
        address: String,
        subscriptions: List<JapDomainSubscription>
    ): PortfolioAssetsResponse = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis() / 1000L
        val lower = address.trim().lowercase()
        val checksum = runCatching { KeccakAndAddress.toEip55ChecksumAddress(lower) }.getOrDefault(lower)

        val prices = fetchCoinGeckoPrices()
        val tokenHoldings = mutableListOf<TokenAssetItem>()
        val nftItems = mutableListOf<NftAssetItem>()
        var rpcError: String? = null

        // Active .jap domain NFTs owned by this address
        subscriptions.filter {
            it.ownerAddress.equals(lower, ignoreCase = true) &&
                it.paymentVerificationStatus == "verified" &&
                it.status == SubscriptionStatus.ACTIVE &&
                it.renewsAtEpochSeconds > now
        }.forEach { sub ->
            nftItems.add(
                NftAssetItem(
                    id = "jap_nft_${sub.stem}",
                    kind = "jap_domain",
                    name = sub.handle,
                    collectionName = "JAP ID .jap Domains",
                    tokenId = KeccakAndAddress.deriveDomainTokenId(sub.stem),
                    contractAddress = null,
                    quantity = 1,
                    estimatedUsdValue = (sub.priceUsd * 100).toLong() / 100.0,
                    tierLabel = sub.tierName,
                    explorerUrl = sub.txHash?.let { "https://polygonscan.com/tx/$it" },
                    verified = true
                )
            )
        }

        if (KeccakAndAddress.isValidAddress(lower)) {
            val nativeHex = rpcCall("eth_getBalance", JSONArray().put(lower).put("latest"))
            if (nativeHex == null) {
                rpcError = "Polygon RPC unreachable right now; showing cached / on-device domain assets."
            }

            KNOWN_TOKENS.forEach { tok ->
                val rawWei = if (tok.contract == null) {
                    parseHexBigInt(nativeHex) ?: BigInteger.ZERO
                } else {
                    val callData = "0x70a08231000000000000000000000000${lower.removePrefix("0x")}"
                    val callObj = JSONObject().put("to", tok.contract).put("data", callData)
                    val hex = rpcCall("eth_call", JSONArray().put(callObj).put("latest"))
                    parseHexBigInt(hex) ?: BigInteger.ZERO
                }
                val num = toDecimal(rawWei, tok.decimals)
                val price = prices[tok.coingeckoId] ?: if (tok.isStable) 1.0 else null
                val usdVal = if (price != null) ((num * price) * 100.0).toLong() / 100.0 else 0.0
                tokenHoldings.add(
                    TokenAssetItem(
                        id = tok.contract ?: "native_pol",
                        symbol = tok.symbol,
                        name = tok.name,
                        contractAddress = tok.contract,
                        decimals = tok.decimals,
                        balanceRaw = rawWei.toString(),
                        balanceFormatted = formatTokenAmount(num),
                        balanceNumeric = num,
                        usdPrice = price,
                        usdValue = usdVal,
                        priceSource = when {
                            prices[tok.coingeckoId] != null -> "live_market"
                            tok.isStable -> "pegged_stable"
                            else -> "unavailable"
                        }
                    )
                )
            }

            // Optional Blockscout ERC-20/721 enrichment
            fetchBlockscoutNfts(lower).forEach { nftItems.add(it) }
        }

        val cryptoUsd = ((tokenHoldings.sumOf { it.usdValue }) * 100.0).toLong() / 100.0
        val nftUsd = ((nftItems.sumOf { it.estimatedUsdValue }) * 100.0).toLong() / 100.0
        val totals = PortfolioAssetsTotals(
            cryptoUsd = cryptoUsd,
            nftUsd = nftUsd,
            totalUsd = ((cryptoUsd + nftUsd) * 100.0).toLong() / 100.0,
            cryptoAssetCount = tokenHoldings.size,
            nonZeroCryptoCount = tokenHoldings.count { it.balanceNumeric > 0.0 },
            nftCount = nftItems.size
        )

        PortfolioAssetsResponse(
            address = lower,
            checksumAddress = checksum,
            updatedAtEpochSeconds = now,
            cryptoTokens = tokenHoldings,
            nfts = nftItems,
            totals = totals,
            rpcError = rpcError
        )
    }

    suspend fun verifyTransactionOnPolygon(txHash: String): Result<Int> = withContext(Dispatchers.IO) {
        if (!Regex("^0x[0-9a-fA-F]{64}$").matches(txHash.trim())) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid 0x Polygon transaction hash (66 chars)."))
        }
        val cleanHash = txHash.trim().lowercase()
        val receiptHex = rpcCallRaw("eth_getTransactionReceipt", JSONArray().put(cleanHash))
            ?: return@withContext Result.failure(IllegalStateException("Unable to reach Polygon RPC."))
        val receipt = receiptHex.optJSONObject("result")
            ?: return@withContext Result.failure(IllegalStateException("Transaction not yet mined or unknown on Polygon Mainnet."))
        if (receipt.optString("status") != "0x1") {
            return@withContext Result.failure(IllegalStateException("Transaction reverted on Polygon Mainnet."))
        }
        val txBlock = parseHexBigInt(receipt.optString("blockNumber")) ?: BigInteger.ZERO
        val latestHex = rpcCall("eth_blockNumber", JSONArray())
        val latestBlock = parseHexBigInt(latestHex) ?: txBlock
        val confirmations = (latestBlock - txBlock + BigInteger.ONE).coerceAtLeast(BigInteger.ONE).toInt()
        Result.success(confirmations)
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
        for (url in RPC_ENDPOINTS) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .post(bodyStr.toRequestBody(JSON_MEDIA))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val txt = resp.body?.string() ?: continue
                        val json = JSONObject(txt)
                        if (!json.has("error")) return json
                    }
                }
            } catch (_: Exception) {
                // fallback to next Polygon RPC
            }
        }
        return null
    }

    private fun fetchCoinGeckoPrices(): Map<String, Double> {
        val map = mutableMapOf<String, Double>()
        runCatching {
            val req = Request.Builder()
                .url("https://api.coingecko.com/api/v3/simple/price?ids=matic-network,usd-coin,tether,ethereum,bitcoin,dai&vs_currencies=usd")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val txt = resp.body?.string() ?: return@use
                    val json = JSONObject(txt)
                    json.keys().forEach { id ->
                        val usd = json.optJSONObject(id)?.optDouble("usd", Double.NaN)
                        if (usd != null && !usd.isNaN()) map[id] = usd
                    }
                }
            }
        }
        return map
    }

    private fun fetchBlockscoutNfts(addressLower: String): List<NftAssetItem> {
        val items = mutableListOf<NftAssetItem>()
        runCatching {
            val req = Request.Builder()
                .url("https://polygon.blockscout.com/api/v2/addresses/$addressLower/tokens?type=ERC-721,ERC-1155")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val txt = resp.body?.string() ?: return@use
                    val json = JSONObject(txt)
                    val arr = json.optJSONArray("items") ?: return@use
                    for (i in 0 until minOf(arr.length(), 15)) {
                        val item = arr.optJSONObject(i) ?: continue
                        val token = item.optJSONObject("token") ?: continue
                        val type = token.optString("type").lowercase()
                        val contract = token.optString("address")
                        val qty = item.optString("value", "1").toIntOrNull() ?: 1
                        items.add(
                            NftAssetItem(
                                id = "blockscout_${contract}_$i",
                                kind = if (type.contains("1155")) "erc1155" else "erc721",
                                name = token.optString("name").ifBlank { "Polygon NFT" },
                                collectionName = token.optString("symbol").ifBlank { "Polygon Collectible" },
                                tokenId = "#$qty",
                                contractAddress = contract,
                                quantity = qty,
                                estimatedUsdValue = 0.0,
                                tierLabel = type.uppercase(),
                                explorerUrl = "https://polygonscan.com/token/$contract?a=$addressLower",
                                verified = true
                            )
                        )
                    }
                }
            }
        }
        return items
    }

    private fun parseHexBigInt(hex: String?): BigInteger? {
        if (hex.isNullOrBlank() || hex == "0x") return BigInteger.ZERO
        val clean = hex.trim().removePrefix("0x").removePrefix("0X")
        if (clean.isEmpty()) return BigInteger.ZERO
        return runCatching { BigInteger(clean, 16) }.getOrNull()
    }

    private fun toDecimal(raw: BigInteger, decimals: Int): Double {
        if (raw == BigInteger.ZERO) return 0.0
        val divisor = BigDecimal.TEN.pow(decimals)
        return BigDecimal(raw).divide(divisor, MathContext.DECIMAL64).toDouble()
    }

    fun formatTokenAmount(value: Double): String {
        if (!value.isFinite() || value <= 0.0) return "0.00"
        if (value < 0.0001) return String.format(Locale.US, "%.6f", value)
        if (value < 1.0) return String.format(Locale.US, "%.4f", value)
        return String.format(Locale.US, "%,.2f", value)
    }
}

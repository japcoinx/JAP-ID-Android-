package com.example.network

import com.example.crypto.EvmAbiAndRlp
import com.example.crypto.KeccakAndAddress
import com.example.domain.JapIdPolygon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class PublicJapResolution(
    val domain: String,
    val stem: String,
    val ownerAddress: String,
    val chainId: Int,
    val did: String,
    val expiresAtEpochSeconds: Long,
    val active: Boolean,
    val resolvedAtEpochSeconds: Long,
    val fromCache: Boolean = false
)

sealed class JapResolverException(message: String) : Exception(message) {
    class InvalidDomain(message: String) : JapResolverException(message)
    class ExpiredDomain(val expiresAt: Long, message: String) : JapResolverException(message)
    class UnregisteredDomain(message: String) : JapResolverException(message)
    class RateLimited(val retryAfterSeconds: Long, message: String) : JapResolverException(message)
    class RpcUnavailable(message: String) : JapResolverException(message)
}

interface PolygonEthCallTransport {
    suspend fun ethCall(rpcUrls: List<String>, toContract: String, calldataHex: String): Result<String>
}

object OkHttpPolygonEthCallTransport : PolygonEthCallTransport {
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    override suspend fun ethCall(
        rpcUrls: List<String>,
        toContract: String,
        calldataHex: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val callObj = JSONObject().apply {
            put("to", toContract)
            put("data", calldataHex)
        }
        val bodyStr = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("id", 1)
            put("method", "eth_call")
            put("params", JSONArray().put(callObj).put("latest"))
        }.toString()

        var lastError: String? = null
        for (url in rpcUrls) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .post(bodyStr.toRequestBody(JSON_MEDIA))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val txt = resp.body?.string() ?: return@use
                        val json = JSONObject(txt)
                        if (json.has("error")) {
                            val errMsg = json.optJSONObject("error")?.optString("message") ?: "Execution reverted"
                            // EVM revert means contract rejected (e.g., domain expired/inactive)
                            return@withContext Result.failure(JapResolverException.UnregisteredDomain(errMsg))
                        }
                        val res = json.optString("result", "")
                        return@withContext Result.success(res)
                    } else {
                        lastError = "HTTP ${resp.code}"
                    }
                }
            } catch (e: Exception) {
                lastError = e.message ?: "Network error"
            }
        }
        Result.failure(JapResolverException.RpcUnavailable("All configured Polygon RPC providers failed ($lastError)."))
    }
}

/**
 * Authoritative, read-only public .jap identity resolution service.
 * Resolves strictly against Polygon on-chain JAPIdentityRegistry via eth_call;
 * never consults local device JSON state. Independent of any third-party brand.
 */
class PublicJapResolver(
    private val chainId: Int = JapIdPolygon.AMOY_CHAIN_ID,
    private val registryAddress: String = JapIdPolygon.DEFAULT_IDENTITY_REGISTRY_ADDRESS,
    private val rpcUrls: List<String> = if (chainId == JapIdPolygon.AMOY_CHAIN_ID) {
        listOf("https://polygon-amoy-bor-rpc.publicnode.com", "https://polygon-amoy.drpc.org")
    } else {
        listOf("https://polygon-bor-rpc.publicnode.com", "https://polygon-rpc.com")
    },
    private val cacheTtlSeconds: Long = 60L,
    private val rateLimitMaxRequests: Int = 30,
    private val rateLimitWindowMillis: Long = 10_000L,
    private val transport: PolygonEthCallTransport = OkHttpPolygonEthCallTransport,
    private val clockSeconds: () -> Long = { System.currentTimeMillis() / 1000L },
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {
    private data class CacheEntry(
        val resolution: PublicJapResolution,
        val cacheExpiresAtEpochSeconds: Long
    )

    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val requestTimestamps = ConcurrentHashMap<String, ArrayDeque<Long>>()

    companion object {
        private val VALID_STEM_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,30}[a-z0-9])?$")

        fun normalizeAndValidateStem(rawInput: String): String {
            val stem = rawInput.trim().lowercase().removeSuffix(".jap")
            if (stem.length < 2 || stem.length > 32 || !VALID_STEM_REGEX.matches(stem)) {
                throw JapResolverException.InvalidDomain(
                    "Invalid .jap domain '$rawInput'. Use 2-32 lowercase [a-z0-9-] with no leading/trailing hyphen."
                )
            }
            return stem
        }
    }

    suspend fun resolve(
        rawHandle: String,
        callerKey: String = "global",
        bypassCache: Boolean = false
    ): Result<PublicJapResolution> {
        val stem = try {
            normalizeAndValidateStem(rawHandle)
        } catch (e: JapResolverException.InvalidDomain) {
            return Result.failure(e)
        }

        val nowSec = clockSeconds()

        // 1. Check cache (valid only if within TTL AND domain itself has not expired)
        if (!bypassCache) {
            val cached = cache[stem]
            if (cached != null) {
                val effectiveExpiry = minOf(cached.cacheExpiresAtEpochSeconds, cached.resolution.expiresAtEpochSeconds)
                if (nowSec < effectiveExpiry && cached.resolution.active) {
                    return Result.success(cached.resolution.copy(fromCache = true))
                } else {
                    cache.remove(stem)
                }
            }
        }

        // 2. Enforce sliding-window rate limiting before RPC call
        val retryAfter = checkAndRecordRateLimit(callerKey, clockMillis())
        if (retryAfter > 0L) {
            return Result.failure(
                JapResolverException.RateLimited(
                    retryAfterSeconds = retryAfter,
                    message = "Resolver rate limit exceeded. Retry in ${retryAfter}s."
                )
            )
        }

        // 3. Authoritative on-chain eth_call to JAPIdentityRegistry.resolveDomain(string)
        val calldata = EvmAbiAndRlp.encodeResolveDomain(stem)
        val rpcRes = transport.ethCall(rpcUrls, registryAddress, calldata)
        if (rpcRes.isFailure) {
            return Result.failure(rpcRes.exceptionOrNull() ?: JapResolverException.RpcUnavailable("RPC call failed"))
        }

        val decoded = EvmAbiAndRlp.decodeResolveDomain(stem, rpcRes.getOrNull())
            ?: return Result.failure(
                JapResolverException.UnregisteredDomain("Domain '$stem.jap' is not active or unregistered on chain $chainId.")
            )

        if (!decoded.isActive) {
            return Result.failure(
                JapResolverException.UnregisteredDomain("Domain '$stem.jap' is inactive or revoked.")
            )
        }
        if (nowSec > decoded.expiresAtEpochSeconds) {
            return Result.failure(
                JapResolverException.ExpiredDomain(
                    decoded.expiresAtEpochSeconds,
                    "Domain '$stem.jap' expired at epoch ${decoded.expiresAtEpochSeconds}."
                )
            )
        }

        val checksumOwner = runCatching {
            KeccakAndAddress.toEip55ChecksumAddress(decoded.owner)
        }.getOrDefault(decoded.owner)

        val resolution = PublicJapResolution(
            domain = "$stem.jap",
            stem = stem,
            ownerAddress = checksumOwner,
            chainId = chainId,
            did = "did:pkh:eip155:$chainId:${checksumOwner.lowercase()}",
            expiresAtEpochSeconds = decoded.expiresAtEpochSeconds,
            active = decoded.isActive,
            resolvedAtEpochSeconds = nowSec,
            fromCache = false
        )

        val cacheExpiry = minOf(nowSec + cacheTtlSeconds, decoded.expiresAtEpochSeconds)
        if (cacheExpiry > nowSec) {
            cache[stem] = CacheEntry(resolution, cacheExpiry)
        }
        return Result.success(resolution)
    }

    fun invalidate(rawHandle: String) {
        val stem = rawHandle.trim().lowercase().removeSuffix(".jap")
        cache.remove(stem)
    }

    fun clearCache() {
        cache.clear()
    }

    private fun checkAndRecordRateLimit(callerKey: String, nowMs: Long): Long {
        val windowStart = nowMs - rateLimitWindowMillis
        val queue = requestTimestamps.computeIfAbsent(callerKey) { ArrayDeque() }
        synchronized(queue) {
            while (queue.isNotEmpty() && queue.first() <= windowStart) {
                queue.removeFirst()
            }
            if (queue.size >= rateLimitMaxRequests) {
                val oldest = queue.first()
                val waitMs = (oldest + rateLimitWindowMillis) - nowMs
                return maxOf(1L, (waitMs + 999L) / 1000L)
            }
            queue.addLast(nowMs)
            return 0L
        }
    }
}

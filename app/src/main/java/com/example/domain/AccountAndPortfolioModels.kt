package com.example.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class AccountCategory(val wireName: String) {
    INDIVIDUAL("individual"),
    BUSINESS("business")
}

data class IndividualProfileDetails(
    val fullName: String = "",
    val preferredRole: String = "Sovereign Holder",
    val jurisdiction: String = "",
    val bio: String = "",
    val privacyTier: String = "selective_disclosure",
    val personalEmail: String = ""
)

data class BusinessProfileDetails(
    val organizationName: String = "",
    val legalEntityName: String = "",
    val registrationId: String = "",
    val industrySector: String = "Payments & Merchant Settlement",
    val jurisdiction: String = "",
    val websiteUrl: String = "",
    val supportEmail: String = "",
    val authorizedSignersCount: Int = 1,
    val complianceTier: String = "kyb_verified_merchant"
)

data class JapAccountProfile(
    val id: String,
    val category: AccountCategory,
    val address: String? = null,
    val did: String? = null,
    val japHandle: String? = null,
    val verifiedOwner: Boolean = false,
    val createdAtEpochSeconds: Long = System.currentTimeMillis() / 1000L,
    val updatedAtEpochSeconds: Long = System.currentTimeMillis() / 1000L,
    val individual: IndividualProfileDetails = IndividualProfileDetails(),
    val business: BusinessProfileDetails = BusinessProfileDetails()
) {
    fun getDisplayName(): String = when (category) {
        AccountCategory.BUSINESS -> business.organizationName.trim().ifEmpty {
            business.legalEntityName.trim().ifEmpty { japHandle ?: "Business Account" }
        }
        AccountCategory.INDIVIDUAL -> individual.fullName.trim().ifEmpty {
            japHandle ?: "Individual Account"
        }
    }

    fun getInitials(): String {
        val name = getDisplayName()
        val words = name.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return if (words.size >= 2) {
            "${words[0].first()}${words[1].first()}".uppercase()
        } else {
            name.take(2).uppercase().ifEmpty { "JP" }
        }
    }
}

val INDIVIDUAL_ROLE_OPTIONS = listOf(
    "Sovereign Holder",
    "Creator & Publisher",
    "Liquidity & Exchange Trader",
    "Web3 Developer",
    "Contributor / DAO Member"
)

val BUSINESS_SECTOR_OPTIONS = listOf(
    "Payments & Merchant Settlement",
    "Exchange & Liquidity Desk",
    "Web3 SaaS & Infrastructure",
    "Institutional Treasury / DAO",
    "Digital Media & Commerce"
)

data class TokenAssetItem(
    val id: String,
    val symbol: String,
    val name: String,
    val contractAddress: String?,
    val decimals: Int,
    val balanceRaw: String,
    val balanceFormatted: String,
    val balanceNumeric: Double,
    val usdPrice: Double?,
    val usdValue: Double,
    val priceSource: String // "live_market" | "pegged_stable" | "unavailable"
)

data class NftAssetItem(
    val id: String,
    val kind: String, // "jap_domain" | "erc721" | "erc1155"
    val name: String,
    val collectionName: String,
    val tokenId: String,
    val contractAddress: String?,
    val quantity: Int,
    val estimatedUsdValue: Double,
    val tierLabel: String?,
    val explorerUrl: String?,
    val verified: Boolean
)

data class PortfolioAssetsTotals(
    val cryptoUsd: Double,
    val nftUsd: Double,
    val totalUsd: Double,
    val cryptoAssetCount: Int,
    val nonZeroCryptoCount: Int,
    val nftCount: Int
)

data class PortfolioAssetsResponse(
    val address: String,
    val checksumAddress: String,
    val network: String = "Polygon Mainnet",
    val chainId: Int = JapIdPolygon.CHAIN_ID,
    val updatedAtEpochSeconds: Long,
    val cryptoTokens: List<TokenAssetItem>,
    val nfts: List<NftAssetItem>,
    val totals: PortfolioAssetsTotals,
    val rpcError: String? = null
)

enum class ActivityCategory {
    CREDENTIAL,
    DOMAIN
}

enum class ActivityFilter {
    ALL,
    CREDENTIAL,
    DOMAIN
}

data class JapActivityEvent(
    val id: String,
    val category: ActivityCategory,
    val action: String,
    val detail: String,
    val timestampEpochSeconds: Long
)

data class DailyActivityBucket(
    val dateKey: String,
    val date: LocalDate,
    val weekIndex: Int,
    val dayOfWeek: Int, // 0=Sun..6=Sat
    val totalCount: Int,
    val credentialCount: Int,
    val domainCount: Int,
    val visibleCount: Int,
    val events: List<JapActivityEvent>
)

data class ActivityHeatmapSummary(
    val totalEvents: Int,
    val credentialEvents: Int,
    val domainEvents: Int,
    val activeDays: Int,
    val maxDailyVisible: Int,
    val longestStreakDays: Int
)

data class ActivityHeatmapSeries(
    val days: List<DailyActivityBucket>,
    val totalWeeks: Int,
    val summary: ActivityHeatmapSummary
)

object ActivityHeatmapBuilder {
    private val DATE_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE

    fun collectUserActivityEvents(
        identity: JapIdIdentity?,
        credentials: List<VerifiableCredentialDocument>,
        subscriptions: List<JapDomainSubscription>,
        transfers: List<CryptoTransferRecord>,
        recordedEvents: List<JapActivityEvent>
    ): List<JapActivityEvent> {
        val byId = linkedMapOf<String, JapActivityEvent>()
        fun add(ev: JapActivityEvent) {
            if (ev.timestampEpochSeconds > 0 && !byId.containsKey(ev.id)) {
                byId[ev.id] = ev
            }
        }
        recordedEvents.forEach(::add)

        if (identity != null) {
            add(
                JapActivityEvent(
                    id = "id_connected_${identity.address}_${identity.connectedAtEpochSeconds}",
                    category = ActivityCategory.CREDENTIAL,
                    action = "Polygon DID Connected",
                    detail = identity.did,
                    timestampEpochSeconds = identity.connectedAtEpochSeconds
                )
            )
            val proof = identity.proof
            if (proof != null && proof.isVerified && proof.verifiedAtEpochSeconds > 0) {
                add(
                    JapActivityEvent(
                        id = "id_proof_${proof.challengeId}",
                        category = ActivityCategory.CREDENTIAL,
                        action = "Wallet Ownership Proof Signed",
                        detail = "${identity.checksumAddress.take(10)}... verified",
                        timestampEpochSeconds = proof.verifiedAtEpochSeconds
                    )
                )
            }
        }

        for (cred in credentials) {
            val credType = cred.type.firstOrNull { it != "VerifiableCredential" } ?: "VerifiableCredential"
            add(
                JapActivityEvent(
                    id = "vc_issued_${cred.id}",
                    category = ActivityCategory.CREDENTIAL,
                    action = "$credType Added",
                    detail = "Issuer: ${cred.issuer.name}",
                    timestampEpochSeconds = cred.issuedAtEpochSeconds
                )
            )
        }

        for (sub in subscriptions) {
            add(
                JapActivityEvent(
                    id = "sub_claim_${sub.id}_${sub.claimedAtEpochSeconds}",
                    category = ActivityCategory.DOMAIN,
                    action = if (sub.paymentVerificationStatus == "verified") "Claimed ${sub.handle}" else "Domain Record ${sub.handle}",
                    detail = "${sub.tierName} · ${sub.freeMailEmail.ifBlank { "${sub.stem}@jap" }}",
                    timestampEpochSeconds = sub.claimedAtEpochSeconds
                )
            )
        }

        for (tx in transfers) {
            val counterparty = if (tx.direction == "sent") {
                tx.toHandle ?: tx.toAddress.take(10)
            } else {
                tx.fromHandle ?: tx.fromAddress.take(10)
            }
            add(
                JapActivityEvent(
                    id = "tx_${tx.id}",
                    category = ActivityCategory.DOMAIN,
                    action = if (tx.direction == "sent") "Sent .jap Crypto" else "Received .jap Crypto",
                    detail = "${tx.amount} ${tx.asset} · $counterparty",
                    timestampEpochSeconds = tx.createdAtEpochSeconds
                )
            )
        }

        return byId.values.sortedByDescending { it.timestampEpochSeconds }
    }

    fun buildDailyActivitySeries(
        identity: JapIdIdentity?,
        credentials: List<VerifiableCredentialDocument>,
        subscriptions: List<JapDomainSubscription>,
        transfers: List<CryptoTransferRecord>,
        recordedEvents: List<JapActivityEvent>,
        daysWindow: Int,
        filter: ActivityFilter,
        endDate: LocalDate = LocalDate.now()
    ): ActivityHeatmapSeries {
        val windowLength = daysWindow.coerceAtLeast(7)
        val startDate = endDate.minusDays((windowLength - 1).toLong())
        val startDow = startDate.dayOfWeek.value % 7 // Sun=0..Sat=6
        val gridStart = startDate.minusDays(startDow.toLong())

        val events = collectUserActivityEvents(identity, credentials, subscriptions, transfers, recordedEvents)
        val zone = ZoneId.systemDefault()
        val eventsByDay = events.groupBy {
            Instant.ofEpochSecond(it.timestampEpochSeconds).atZone(zone).toLocalDate().format(DATE_FORMATTER)
        }

        val days = mutableListOf<DailyActivityBucket>()
        var totalEvents = 0
        var credentialEvents = 0
        var domainEvents = 0
        var activeDays = 0
        var maxDailyVisible = 0
        var currentStreak = 0
        var longestStreakDays = 0

        var cursor = startDate
        while (!cursor.isAfter(endDate)) {
            val key = cursor.format(DATE_FORMATTER)
            val allDayEvents = eventsByDay[key].orEmpty()
            val credCount = allDayEvents.count { it.category == ActivityCategory.CREDENTIAL }
            val domCount = allDayEvents.count { it.category == ActivityCategory.DOMAIN }
            val visibleEvents = when (filter) {
                ActivityFilter.ALL -> allDayEvents
                ActivityFilter.CREDENTIAL -> allDayEvents.filter { it.category == ActivityCategory.CREDENTIAL }
                ActivityFilter.DOMAIN -> allDayEvents.filter { it.category == ActivityCategory.DOMAIN }
            }
            val visibleCount = visibleEvents.size
            val diffDays = java.time.temporal.ChronoUnit.DAYS.between(gridStart, cursor).toInt()
            val weekIndex = diffDays / 7
            val dow = cursor.dayOfWeek.value % 7

            days.add(
                DailyActivityBucket(
                    dateKey = key,
                    date = cursor,
                    weekIndex = weekIndex,
                    dayOfWeek = dow,
                    totalCount = allDayEvents.size,
                    credentialCount = credCount,
                    domainCount = domCount,
                    visibleCount = visibleCount,
                    events = visibleEvents
                )
            )

            totalEvents += allDayEvents.size
            credentialEvents += credCount
            domainEvents += domCount
            if (visibleCount > 0) {
                activeDays++
                currentStreak++
                if (currentStreak > longestStreakDays) longestStreakDays = currentStreak
                if (visibleCount > maxDailyVisible) maxDailyVisible = visibleCount
            } else {
                currentStreak = 0
            }
            cursor = cursor.plusDays(1)
        }

        val totalWeeks = if (days.isNotEmpty()) days.last().weekIndex + 1 else 0
        return ActivityHeatmapSeries(
            days = days,
            totalWeeks = totalWeeks,
            summary = ActivityHeatmapSummary(
                totalEvents = totalEvents,
                credentialEvents = credentialEvents,
                domainEvents = domainEvents,
                activeDays = activeDays,
                maxDailyVisible = maxDailyVisible,
                longestStreakDays = longestStreakDays
            )
        )
    }

    fun formatUsd(amount: Double, masked: Boolean = false): String {
        if (masked) return "$•••••"
        return String.format(Locale.US, "$%,.2f", if (amount.isFinite()) amount else 0.0)
    }
}

package com.example.domain

import java.time.Instant
import kotlin.math.ceil
import kotlin.math.floor

enum class RenewalLifecycleState {
    ACTIVE,
    EXPIRING_SOON,
    EXPIRED,
    CANCELLED,
    LEGACY_UNVERIFIED
}

data class DomainRenewalItem(
    val subscription: JapDomainSubscription,
    val quote: JapDomainQuote,
    val renewalState: RenewalLifecycleState,
    val daysRemaining: Int,
    val projectedAnnualExpiryEpochSeconds: Long,
    val projectedMonthlyExpiryEpochSeconds: Long
)

data class DomainRenewalsSummary(
    val totalDomains: Int,
    val activeCount: Int,
    val expiringSoonCount: Int,
    val expiredOrCancelledCount: Int,
    val autoRenewEnabledCount: Int
)

data class DomainRenewalsResponse(
    val address: String,
    val serverTimeEpochSeconds: Long,
    val summary: DomainRenewalsSummary,
    val renewals: List<DomainRenewalItem>
)

enum class SubscriptionAlertSeverity {
    INFO,
    WARNING,
    CRITICAL
}

enum class SubscriptionAlertReason {
    EXPIRED_OR_UNVERIFIED,
    EXPIRING_SOON,
    WALLET_SWITCHED_ACTIVE,
    WALLET_SWITCHED_EMPTY
}

data class SubscriptionAlert(
    val id: String,
    val severity: SubscriptionAlertSeverity,
    val reason: SubscriptionAlertReason,
    val title: String,
    val message: String,
    val address: String,
    val previousAddress: String?,
    val totalDomains: Int,
    val activeHandles: List<String>,
    val expiringSoonHandles: List<String>,
    val expiredHandles: List<String>,
    val soonestRenewal: DomainRenewalItem?,
    val primaryActionLabel: String,
    val targetDomainTab: String // "discover" | "renewals"
)

data class WalletSubscriptionSnapshot(
    val address: String,
    val totalDomains: Int,
    val activeCount: Int,
    val expiringSoonCount: Int,
    val expiredOrCancelledCount: Int,
    val autoRenewEnabledCount: Int,
    val activeHandles: List<String>,
    val expiringSoonHandles: List<String>,
    val expiredHandles: List<String>,
    val soonestRenewal: DomainRenewalItem?,
    val alert: SubscriptionAlert?
)

object DomainRenewalsAndAlerts {
    const val EXPIRING_SOON_WINDOW_SECONDS = 30L * 86400L

    private fun priorityOrder(state: RenewalLifecycleState): Int = when (state) {
        RenewalLifecycleState.EXPIRED -> 0
        RenewalLifecycleState.EXPIRING_SOON -> 1
        RenewalLifecycleState.LEGACY_UNVERIFIED -> 2
        RenewalLifecycleState.CANCELLED -> 3
        RenewalLifecycleState.ACTIVE -> 4
    }

    fun classifyDomainRenewalState(
        sub: JapDomainSubscription,
        nowEpochSeconds: Long
    ): RenewalLifecycleState {
        if (sub.paymentVerificationStatus == "legacy_unverified") return RenewalLifecycleState.LEGACY_UNVERIFIED
        if (sub.status == SubscriptionStatus.CANCELLED) return RenewalLifecycleState.CANCELLED
        if (sub.status == SubscriptionStatus.EXPIRED || sub.renewsAtEpochSeconds <= nowEpochSeconds) {
            return RenewalLifecycleState.EXPIRED
        }
        if (sub.renewsAtEpochSeconds - nowEpochSeconds <= EXPIRING_SOON_WINDOW_SECONDS) {
            return RenewalLifecycleState.EXPIRING_SOON
        }
        return RenewalLifecycleState.ACTIVE
    }

    fun buildDomainRenewalsResponse(
        ownerAddress: String,
        allSubscriptions: List<JapDomainSubscription>,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L
    ): DomainRenewalsResponse {
        val canonical = ownerAddress.trim().lowercase()
        val owned = allSubscriptions.filter { it.ownerAddress.equals(canonical, ignoreCase = true) }

        val renewals = owned.map { sub ->
            val quote = JapDomainPricing.calculateJapDomainQuote(sub.stem)
            val state = classifyDomainRenewalState(sub, nowEpochSeconds)
            val delta = sub.renewsAtEpochSeconds - nowEpochSeconds
            val daysRemaining = if (delta >= 0) {
                ceil(delta.toDouble() / 86400.0).toInt()
            } else {
                floor(delta.toDouble() / 86400.0).toInt()
            }
            val baseAnchor = if (sub.paymentVerificationStatus == "verified" && sub.renewsAtEpochSeconds > nowEpochSeconds) {
                sub.renewsAtEpochSeconds
            } else {
                nowEpochSeconds
            }
            DomainRenewalItem(
                subscription = sub,
                quote = quote,
                renewalState = state,
                daysRemaining = daysRemaining,
                projectedAnnualExpiryEpochSeconds = baseAnchor + 365L * 86400L,
                projectedMonthlyExpiryEpochSeconds = baseAnchor + 30L * 86400L
            )
        }.sortedWith(
            compareBy<DomainRenewalItem> { priorityOrder(it.renewalState) }
                .thenBy { it.subscription.renewsAtEpochSeconds }
        )

        val summary = DomainRenewalsSummary(
            totalDomains = renewals.size,
            activeCount = renewals.count { it.renewalState == RenewalLifecycleState.ACTIVE },
            expiringSoonCount = renewals.count { it.renewalState == RenewalLifecycleState.EXPIRING_SOON },
            expiredOrCancelledCount = renewals.count {
                it.renewalState == RenewalLifecycleState.EXPIRED ||
                    it.renewalState == RenewalLifecycleState.CANCELLED ||
                    it.renewalState == RenewalLifecycleState.LEGACY_UNVERIFIED
            },
            autoRenewEnabledCount = renewals.count {
                it.subscription.autoRenew && it.renewalState != RenewalLifecycleState.LEGACY_UNVERIFIED
            }
        )

        return DomainRenewalsResponse(
            address = canonical,
            serverTimeEpochSeconds = nowEpochSeconds,
            summary = summary,
            renewals = renewals
        )
    }

    private fun shortAddr(address: String): String {
        val clean = address.trim()
        return if (clean.length <= 12) clean else "${clean.take(6)}...${clean.takeLast(4)}"
    }

    private fun formatHandleList(handles: List<String>, maxItems: Int = 3): String {
        if (handles.isEmpty()) return ""
        if (handles.size <= maxItems) return handles.joinToString(", ")
        return "${handles.take(maxItems).joinToString(", ")} +${handles.size - maxItems} more"
    }

    fun evaluateSubscriptionAlerts(
        address: String,
        subscriptions: List<JapDomainSubscription>,
        switchedFromAddress: String? = null,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L
    ): SubscriptionAlert? {
        val canonical = address.trim().lowercase()
        if (canonical.isEmpty()) return null

        val previousAddress = switchedFromAddress?.trim()?.takeIf {
            it.isNotEmpty() && !it.equals(canonical, ignoreCase = true)
        }

        val renewalsData = buildDomainRenewalsResponse(canonical, subscriptions, nowEpochSeconds)
        val activeItems = renewalsData.renewals.filter { it.renewalState == RenewalLifecycleState.ACTIVE }
        val expiringSoonItems = renewalsData.renewals.filter { it.renewalState == RenewalLifecycleState.EXPIRING_SOON }
        val expiredOrUnverifiedItems = renewalsData.renewals.filter {
            it.renewalState == RenewalLifecycleState.EXPIRED || it.renewalState == RenewalLifecycleState.LEGACY_UNVERIFIED
        }

        val activeHandles = activeItems.map { it.subscription.handle }
        val expiringSoonHandles = expiringSoonItems.map { it.subscription.handle }
        val expiredHandles = expiredOrUnverifiedItems.map { it.subscription.handle }
        val soonestRenewal = expiringSoonItems.firstOrNull()
            ?: expiredOrUnverifiedItems.firstOrNull()
            ?: activeItems.firstOrNull()

        val switchPrefix = if (previousAddress != null) "Wallet synced to ${shortAddr(address)}. " else ""

        if (expiredOrUnverifiedItems.isNotEmpty()) {
            val labelList = formatHandleList(expiredHandles)
            return SubscriptionAlert(
                id = "$canonical:expired:${expiredHandles.joinToString(",")}:${previousAddress ?: "steady"}",
                severity = SubscriptionAlertSeverity.CRITICAL,
                reason = SubscriptionAlertReason.EXPIRED_OR_UNVERIFIED,
                title = if (previousAddress != null) {
                    "Subscriptions Alert · Synced Wallet Needs Renewal"
                } else {
                    "Subscriptions Alert · Renewal Required"
                },
                message = "$switchPrefix${expiredOrUnverifiedItems.size} .jap subscription" +
                    "${if (expiredOrUnverifiedItems.size == 1) "" else "s"} ($labelList) require Polygon renewal or verification.",
                address = canonical,
                previousAddress = previousAddress,
                totalDomains = renewalsData.summary.totalDomains,
                activeHandles = activeHandles,
                expiringSoonHandles = expiringSoonHandles,
                expiredHandles = expiredHandles,
                soonestRenewal = soonestRenewal,
                primaryActionLabel = "Open Renewal Center",
                targetDomainTab = "renewals"
            )
        }

        if (expiringSoonItems.isNotEmpty()) {
            val first = expiringSoonItems.first()
            val daysText = if (first.daysRemaining <= 1) "less than 1 day" else "${first.daysRemaining} days"
            val extra = if (expiringSoonItems.size > 1) " (+${expiringSoonItems.size - 1} more approaching renewal)" else ""
            return SubscriptionAlert(
                id = "$canonical:expiring:${expiringSoonHandles.joinToString(",")}:${previousAddress ?: "steady"}",
                severity = SubscriptionAlertSeverity.WARNING,
                reason = SubscriptionAlertReason.EXPIRING_SOON,
                title = if (previousAddress != null) {
                    "Subscriptions Alert · Expiring .jap Domain on Synced Wallet"
                } else {
                    "Subscriptions Alert · Renewal Approaching"
                },
                message = "$switchPrefix${first.subscription.handle} expires in $daysText$extra.",
                address = canonical,
                previousAddress = previousAddress,
                totalDomains = renewalsData.summary.totalDomains,
                activeHandles = activeHandles,
                expiringSoonHandles = expiringSoonHandles,
                expiredHandles = expiredHandles,
                soonestRenewal = soonestRenewal,
                primaryActionLabel = "Renew in Renewal Center",
                targetDomainTab = "renewals"
            )
        }

        if (previousAddress != null) {
            return if (activeItems.isNotEmpty()) {
                val labelList = formatHandleList(activeHandles)
                SubscriptionAlert(
                    id = "$canonical:switched_active:${activeHandles.joinToString(",")}:$previousAddress",
                    severity = SubscriptionAlertSeverity.INFO,
                    reason = SubscriptionAlertReason.WALLET_SWITCHED_ACTIVE,
                    title = "Subscriptions Alert · Wallet Address Synced",
                    message = "Switched from ${shortAddr(previousAddress)} to ${shortAddr(address)}. " +
                        "${activeItems.size} active .jap subscription${if (activeItems.size == 1) "" else "s"} loaded ($labelList).",
                    address = canonical,
                    previousAddress = previousAddress,
                    totalDomains = renewalsData.summary.totalDomains,
                    activeHandles = activeHandles,
                    expiringSoonHandles = expiringSoonHandles,
                    expiredHandles = expiredHandles,
                    soonestRenewal = soonestRenewal,
                    primaryActionLabel = "Manage .jap Domains",
                    targetDomainTab = "renewals"
                )
            } else {
                SubscriptionAlert(
                    id = "$canonical:switched_empty:$previousAddress",
                    severity = SubscriptionAlertSeverity.WARNING,
                    reason = SubscriptionAlertReason.WALLET_SWITCHED_EMPTY,
                    title = "Subscriptions Alert · No .jap Subscription on Synced Wallet",
                    message = "Switched from ${shortAddr(previousAddress)} to ${shortAddr(address)}. This address has no active .jap domain subscriptions yet.",
                    address = canonical,
                    previousAddress = previousAddress,
                    totalDomains = renewalsData.summary.totalDomains,
                    activeHandles = activeHandles,
                    expiringSoonHandles = expiringSoonHandles,
                    expiredHandles = expiredHandles,
                    soonestRenewal = soonestRenewal,
                    primaryActionLabel = "Claim .jap Domain",
                    targetDomainTab = "discover"
                )
            }
        }
        return null
    }

    fun summarizeAddressSubscriptions(
        address: String,
        subscriptions: List<JapDomainSubscription>,
        switchedFromAddress: String? = null,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L
    ): WalletSubscriptionSnapshot {
        val renewalsData = buildDomainRenewalsResponse(address, subscriptions, nowEpochSeconds)
        val activeItems = renewalsData.renewals.filter { it.renewalState == RenewalLifecycleState.ACTIVE }
        val expiringSoonItems = renewalsData.renewals.filter { it.renewalState == RenewalLifecycleState.EXPIRING_SOON }
        val expiredItems = renewalsData.renewals.filter {
            it.renewalState == RenewalLifecycleState.EXPIRED || it.renewalState == RenewalLifecycleState.LEGACY_UNVERIFIED
        }
        return WalletSubscriptionSnapshot(
            address = renewalsData.address,
            totalDomains = renewalsData.summary.totalDomains,
            activeCount = renewalsData.summary.activeCount,
            expiringSoonCount = renewalsData.summary.expiringSoonCount,
            expiredOrCancelledCount = renewalsData.summary.expiredOrCancelledCount,
            autoRenewEnabledCount = renewalsData.summary.autoRenewEnabledCount,
            activeHandles = activeItems.map { it.subscription.handle },
            expiringSoonHandles = expiringSoonItems.map { it.subscription.handle },
            expiredHandles = expiredItems.map { it.subscription.handle },
            soonestRenewal = expiringSoonItems.firstOrNull()
                ?: expiredItems.firstOrNull()
                ?: activeItems.firstOrNull(),
            alert = evaluateSubscriptionAlerts(address, subscriptions, switchedFromAddress, nowEpochSeconds)
        )
    }

    fun buildDomainTransferAuthMessage(
        handle: String,
        fromAddress: String,
        toAddress: String,
        challengeId: String,
        nonce: String,
        expiresAtEpochSeconds: Long
    ): String = listOf(
        "JAP ID — .jap Domain Ownership Transfer Authorization",
        "Domain: ${handle.trim().lowercase()}",
        "From Owner: ${fromAddress.trim().lowercase()}",
        "To Recipient: ${toAddress.trim().lowercase()}",
        "Network: Polygon Mainnet (eip155:137)",
        "Challenge ID: $challengeId",
        "Nonce: $nonce",
        "Expires At: ${Instant.ofEpochSecond(expiresAtEpochSeconds)}"
    ).joinToString("\n")

    fun buildDomainTransferCalldataHex(handle: String, challengeId: String): String {
        val payload = "JAP-DOMAIN-TRANSFER:${handle.trim().lowercase()}:${challengeId.trim()}"
        val hex = payload.encodeToByteArray().joinToString("") { "%02x".format(it) }
        return "0x$hex"
    }
}

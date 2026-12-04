package com.example.domain

import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.roundToInt

data class IdentityThemePreset(
    val id: String,
    val label: String,
    val accentHex: String
)

val IDENTITY_THEME_PRESETS = listOf(
    IdentityThemePreset("gold", "Sovereign Gold", "#F5B700"),
    IdentityThemePreset("emerald", "Polygon Emerald", "#10B981"),
    IdentityThemePreset("sky", "Cobalt Sky", "#38BDF8"),
    IdentityThemePreset("violet", "Royal Violet", "#A78BFA"),
    IdentityThemePreset("rose", "Crimson Rose", "#FB7185")
)

data class ResolvedIdentityTheme(
    val selection: String,
    val label: String,
    val accentHex: String,
    val accentColor: Color,
    val qrLightColor: Color,
    val qrFrameBgColor: Color
)

object IdentityThemeHelper {
    private val HEX6 = Regex("^#[0-9a-fA-F]{6}$")
    private val HEX3 = Regex("^#[0-9a-fA-F]{3}$")

    fun normalizeHex(raw: String): String? {
        val trimmed = raw.trim()
        if (HEX6.matches(trimmed)) return trimmed.uppercase()
        if (HEX3.matches(trimmed)) {
            val r = trimmed[1]
            val g = trimmed[2]
            val b = trimmed[3]
            return "#$r$r$g$g$b$b".uppercase()
        }
        return null
    }

    private fun parseRgb(hex: String): Triple<Int, Int, Int> {
        val clean = hex.removePrefix("#")
        return Triple(
            clean.substring(0, 2).toInt(16),
            clean.substring(2, 4).toInt(16),
            clean.substring(4, 6).toInt(16)
        )
    }

    private fun mixColor(baseHex: String, tintHex: String, tintWeight: Double): Color {
        val (br, bg, bb) = parseRgb(baseHex)
        val (tr, tg, tb) = parseRgb(tintHex)
        val w = tintWeight.coerceIn(0.0, 1.0)
        val r = (br * (1.0 - w) + tr * w).roundToInt().coerceIn(0, 255)
        val g = (bg * (1.0 - w) + tg * w).roundToInt().coerceIn(0, 255)
        val b = (bb * (1.0 - w) + tb * w).roundToInt().coerceIn(0, 255)
        return Color(r, g, b)
    }

    fun resolveIdentityTheme(selection: String?): ResolvedIdentityTheme {
        val trimmed = (selection ?: "").trim()
        val preset = IDENTITY_THEME_PRESETS.find { it.id.equals(trimmed, ignoreCase = true) }
            ?: IDENTITY_THEME_PRESETS.find { it.accentHex.equals(normalizeHex(trimmed), ignoreCase = true) }
        val customHex = preset?.accentHex ?: normalizeHex(trimmed)
        val accentHex = customHex ?: IDENTITY_THEME_PRESETS.first().accentHex
        val label = preset?.label ?: if (customHex != null) "Custom ($accentHex)" else IDENTITY_THEME_PRESETS.first().label
        val resolvedSelection = preset?.id ?: customHex ?: IDENTITY_THEME_PRESETS.first().id
        val (r, g, b) = parseRgb(accentHex)
        return ResolvedIdentityTheme(
            selection = resolvedSelection,
            label = label,
            accentHex = accentHex,
            accentColor = Color(r, g, b),
            qrLightColor = mixColor("#FFFFFF", accentHex, 0.11),
            qrFrameBgColor = mixColor("#0E1016", accentHex, 0.12)
        )
    }
}

enum class SeedBackupReminderReason {
    NO_IDENTITY,
    NEVER_BACKED_UP,
    STALE_BACKUP,
    UP_TO_DATE
}

data class SeedBackupReminderStatus(
    val shouldShowAlert: Boolean,
    val reason: SeedBackupReminderReason,
    val lastBackupAtMs: Long?,
    val daysSinceBackup: Int?
)

object SeedBackupReminderEvaluator {
    const val SEED_BACKUP_THRESHOLD_DAYS = 30
    const val DAY_IN_MS = 24L * 60L * 60L * 1000L

    fun evaluate(
        hasIdentity: Boolean,
        lastBackupAtMs: Long?,
        nowMs: Long = System.currentTimeMillis(),
        maxAgeDays: Int = SEED_BACKUP_THRESHOLD_DAYS
    ): SeedBackupReminderStatus {
        if (!hasIdentity) {
            return SeedBackupReminderStatus(
                shouldShowAlert = false,
                reason = SeedBackupReminderReason.NO_IDENTITY,
                lastBackupAtMs = null,
                daysSinceBackup = null
            )
        }
        if (lastBackupAtMs == null || lastBackupAtMs <= 0L) {
            return SeedBackupReminderStatus(
                shouldShowAlert = true,
                reason = SeedBackupReminderReason.NEVER_BACKED_UP,
                lastBackupAtMs = null,
                daysSinceBackup = null
            )
        }
        val elapsedMs = max(0L, nowMs - lastBackupAtMs)
        val thresholdMs = max(1, maxAgeDays) * DAY_IN_MS
        val daysSince = (elapsedMs / DAY_IN_MS).toInt()
        val overdue = elapsedMs > thresholdMs
        return SeedBackupReminderStatus(
            shouldShowAlert = overdue,
            reason = if (overdue) SeedBackupReminderReason.STALE_BACKUP else SeedBackupReminderReason.UP_TO_DATE,
            lastBackupAtMs = lastBackupAtMs,
            daysSinceBackup = daysSince
        )
    }
}

package com.example.domain

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

object JapDomainPricing {
    const val POL_REFERENCE_USD: Double = 0.45

    private val HIGH_RECALL_ROOTS = setOf(
        "ai", "go", "ok", "up", "fx", "vip", "pay", "dex", "dao", "pro",
        "max", "zen", "neo", "ace", "leo", "sky", "sun", "one", "lux",
        "coin", "cash", "bank", "link", "swap", "mint", "gold", "moon",
        "alex", "defi", "node", "web3", "zero", "king", "star", "vault",
        "alpha", "prime", "jap", "japx"
    )

    private val SEQUENTIAL_PATTERNS = listOf(
        "012", "123", "234", "345", "456", "567", "678", "789", "abc", "xyz"
    )

    private val VOWELS = setOf('a', 'e', 'i', 'o', 'u', 'y')
    private val REPEATING_REGEX = Regex("(.)\\1{1,}")
    private val ALPHA_ONLY_REGEX = Regex("^[a-z]+$")
    private val NUMERIC_ONLY_REGEX = Regex("^[0-9]+$")

    val SAMPLE_DOMAIN_SHOWCASE = listOf(
        "ai.jap", "pay.jap", "alex.jap", "vault.jap", "satoshi.jap", "my-node-24.jap"
    )

    private fun fnv1aHash(str: String): Long {
        var hash = 0x811c9dc5L
        for (ch in str) {
            hash = hash xor ch.code.toLong()
            hash = (hash * 0x01000193L) and 0xFFFFFFFFL
        }
        return hash
    }

    private fun roundCents(value: Double): Double =
        (value * 100.0).roundToLong() / 100.0

    private fun isPalindrome(str: String): Boolean =
        str.length >= 2 && str == str.reversed()

    private data class PhoneticsResult(
        val isAlphaOnly: Boolean,
        val isNumericOnly: Boolean,
        val hasHyphen: Boolean,
        val smoothFlow: Boolean,
        val clunkyFlow: Boolean
    )

    private fun analyzePhonetics(stem: String): PhoneticsResult {
        val isAlphaOnly = ALPHA_ONLY_REGEX.matches(stem)
        val isNumericOnly = NUMERIC_ONLY_REGEX.matches(stem)
        val hasHyphen = stem.contains('-')

        if (!isAlphaOnly) {
            return PhoneticsResult(isAlphaOnly, isNumericOnly, hasHyphen, smoothFlow = false, clunkyFlow = false)
        }

        var vowelCount = 0
        var consecutiveConsonants = 0
        var maxConsonants = 0
        var alternations = 0

        for (i in stem.indices) {
            val isV = stem[i] in VOWELS
            if (isV) {
                vowelCount++
                consecutiveConsonants = 0
            } else {
                consecutiveConsonants++
                if (consecutiveConsonants > maxConsonants) maxConsonants = consecutiveConsonants
            }
            if (i > 0 && (stem[i - 1] in VOWELS) != isV) {
                alternations++
            }
        }

        val vowelRatio = vowelCount.toDouble() / stem.length.toDouble()
        val smoothFlow = vowelCount >= 1 &&
            vowelRatio in 0.25..0.75 &&
            maxConsonants <= 2 &&
            (stem.length == 2 || alternations >= floor(stem.length * 0.45).toInt())
        val clunkyFlow = vowelCount == 0 || maxConsonants >= 4

        return PhoneticsResult(isAlphaOnly, isNumericOnly, hasHyphen, smoothFlow, clunkyFlow)
    }

    fun calculateJapDomainQuote(rawHandle: String): JapDomainQuote {
        val stem = normalizeJapHandle(rawHandle)
        require(isValidJapHandle(stem)) {
            "Domain name must be 2–32 lowercase letters, numbers, or hyphens."
        }

        val length = stem.length
        val (baseUsd, tierName) = when {
            length == 2 -> 240.0 to "2-Char Ultra Rare"
            length == 3 -> 120.0 to "3-Char Prime"
            length == 4 -> 58.0 to "4-Char Signature"
            length == 5 -> 28.0 to "5-Char Core"
            length <= 8 -> 14.0 to "Standard Handle"
            else -> 7.0 to "Extended Handle"
        }

        val factors = mutableListOf("$length characters ($tierName)")
        var multiplier = 1.0
        var memorability = max(15, 72 - min(length, 16) * 3)

        val phonetics = analyzePhonetics(stem)
        if (phonetics.isAlphaOnly) {
            multiplier += 0.22
            memorability += 10
            factors.add("Pure alphabetic letters")
        } else if (phonetics.isNumericOnly) {
            multiplier += if (length <= 4) 0.30 else 0.12
            memorability += if (length <= 4) 12 else 4
            factors.add("Clean numeric sequence")
        }

        if (phonetics.hasHyphen) {
            multiplier -= 0.22
            memorability -= 14
            factors.add("Hyphen separator discount")
        }

        if (phonetics.smoothFlow) {
            multiplier += 0.24
            memorability += 11
            factors.add("Pronounceable phonetic cadence")
        } else if (phonetics.clunkyFlow) {
            multiplier -= 0.16
            memorability -= 10
            factors.add("Consonant-heavy spelling discount")
        }

        if (isPalindrome(stem)) {
            multiplier += 0.35
            memorability += 12
            factors.add("Symmetric palindrome")
        }

        if (REPEATING_REGEX.containsMatchIn(stem)) {
            multiplier += 0.20
            memorability += 8
            factors.add("Repeating character anchor")
        }

        if (SEQUENTIAL_PATTERNS.any { stem.contains(it) }) {
            multiplier += 0.24
            memorability += 9
            factors.add("Sequential pattern")
        }

        if (stem in HIGH_RECALL_ROOTS) {
            multiplier += 0.45
            memorability += 15
            factors.add("High-demand ecosystem word")
        } else {
            val matchedRoot = HIGH_RECALL_ROOTS.firstOrNull { root ->
                root.length >= 3 && (stem.startsWith(root) || stem.endsWith(root))
            }
            if (matchedRoot != null) {
                multiplier += 0.18
                memorability += 7
                factors.add("Memorable \"$matchedRoot\" root")
            }
        }

        val hash = fnv1aHash(stem)
        val microSpread = ((hash % 1401L) - 450L) / 10000.0
        val adjustedMultiplier = max(0.55, multiplier + microSpread)

        val annualUsd = max(4.5, roundCents(baseUsd * adjustedMultiplier))
        val monthlyUsd = max(0.5, roundCents((annualUsd / 12.0) * 1.15))

        return JapDomainQuote(
            handle = formatJapHandle(stem),
            stem = stem,
            length = length,
            tierName = tierName,
            memorabilityScore = memorability.coerceIn(10, 99),
            memorabilityFactors = factors,
            annualUsd = annualUsd,
            monthlyUsd = monthlyUsd,
            annualPol = roundCents(annualUsd / POL_REFERENCE_USD),
            monthlyPol = roundCents(monthlyUsd / POL_REFERENCE_USD),
            polReferenceUsd = POL_REFERENCE_USD
        )
    }
}

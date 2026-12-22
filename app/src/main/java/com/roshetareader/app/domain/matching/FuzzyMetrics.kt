package com.roshetareader.app.domain.matching

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Handwriting & OCR-aware similarity metrics for Egyptian drug name matching:
 * - Jaro-Winkler similarity
 * - Weighted Damerau-Levenshtein similarity with cursive handwriting confusion sets
 * - Trigram Dice coefficient
 * - Consonant-skeleton & phonetic similarity bonus for messy doctor cursive
 */
object FuzzyMetrics {

    private val CONFUSION_PAIRS: Set<Pair<Char, Char>> = setOf(
        // Digits & vertical strokes
        '0' to 'o', '1' to 'l', '1' to 'i', 'l' to 'i', 'l' to 't',
        '5' to 's', '8' to 'b', '2' to 'z',
        // Cursive English handwriting confusions
        'u' to 'v', 'u' to 'n', 'm' to 'n', 'r' to 'n', 'r' to 'v',
        'c' to 'e', 'a' to 'o', 'a' to 'e', 'o' to 'e',
        'p' to 'b', 'h' to 'b', 'f' to 'v', 'g' to 'q', 'g' to 'y',
        'c' to 'k', 's' to 'c', 's' to 'z', 'i' to 'y', 'e' to 'i', 'd' to 't',
        // Arabic dot & tooth confusion pairs
        'ب' to 'ت', 'ب' to 'ث', 'ب' to 'ن', 'ب' to 'ي', 'ت' to 'ث', 'ت' to 'ن', 'ن' to 'ي',
        'ج' to 'ح', 'ج' to 'خ', 'ح' to 'خ',
        'د' to 'ذ', 'ر' to 'ز', 'س' to 'ش', 'ص' to 'ض',
        'ط' to 'ظ', 'ع' to 'غ', 'ف' to 'ق', 'ك' to 'ل', 'ة' to 'ه', 'ى' to 'ي'
    ).flatMap { listOf(it, it.second to it.first) }.toSet()

    fun maxAllowedEdits(length: Int): Double = when {
        length <= 4 -> 1.5
        length <= 7 -> 2.5
        length <= 11 -> 3.5
        else -> 4.5
    }

    fun jaroWinkler(s1: String, s2: String): Double {
        if (s1 == s2) return 1.0
        if (s1.isEmpty() || s2.isEmpty()) return 0.0

        val matchDist = max(0, max(s1.length, s2.length) / 2 - 1)
        val s1Matches = BooleanArray(s1.length)
        val s2Matches = BooleanArray(s2.length)
        var matches = 0

        for (i in s1.indices) {
            val start = max(0, i - matchDist)
            val end = min(i + matchDist + 1, s2.length)
            for (j in start until end) {
                if (s2Matches[j] || s1[i] != s2[j]) continue
                s1Matches[i] = true
                s2Matches[j] = true
                matches++
                break
            }
        }
        if (matches == 0) return 0.0

        var transpositions = 0
        var k = 0
        for (i in s1.indices) {
            if (!s1Matches[i]) continue
            while (!s2Matches[k]) k++
            if (s1[i] != s2[k]) transpositions++
            k++
        }

        val m = matches.toDouble()
        val jaro = (m / s1.length + m / s2.length + (m - transpositions / 2.0) / m) / 3.0

        var prefix = 0
        val maxPrefix = min(4, min(s1.length, s2.length))
        while (prefix < maxPrefix && s1[prefix] == s2[prefix]) prefix++

        return jaro + prefix * 0.1 * (1.0 - jaro)
    }

    fun weightedEditDistance(a: String, b: String): Double {
        if (a == b) return 0.0
        if (a.isEmpty()) return b.length.toDouble()
        if (b.isEmpty()) return a.length.toDouble()

        val m = a.length
        val n = b.length
        val dp = Array(m + 1) { DoubleArray(n + 1) }

        for (i in 0..m) dp[i][0] = i.toDouble()
        for (j in 0..n) dp[0][j] = j.toDouble()

        for (i in 1..m) {
            for (j in 1..n) {
                val ca = a[i - 1]
                val cb = b[j - 1]
                val subCost = when {
                    ca == cb -> 0.0
                    (ca to cb) in CONFUSION_PAIRS -> 0.38
                    else -> 1.0
                }
                var best = min(
                    min(dp[i - 1][j] + 1.0, dp[i][j - 1] + 1.0),
                    dp[i - 1][j - 1] + subCost
                )
                if (i > 1 && j > 1 && ca == b[j - 2] && a[i - 2] == cb) {
                    best = min(best, dp[i - 2][j - 2] + 0.65)
                }
                dp[i][j] = best
            }
        }
        return dp[m][n]
    }

    fun weightedLevenshteinSimilarity(a: String, b: String): Double {
        if (a.isEmpty() && b.isEmpty()) return 1.0
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1.0
        val dist = weightedEditDistance(a, b)
        return (1.0 - dist / maxLen.toDouble()).coerceIn(0.0, 1.0)
    }

    fun trigramDice(a: String, b: String): Double {
        if (a == b) return 1.0
        val ta = trigrams(a)
        val tb = trigrams(b)
        if (ta.isEmpty() || tb.isEmpty()) return 0.0
        val intersection = ta.intersect(tb).size
        return (2.0 * intersection) / (ta.size + tb.size)
    }

    private fun trigrams(s: String): Set<String> {
        val padded = "  $s  "
        val set = HashSet<String>()
        for (i in 0..padded.length - 3) {
            set.add(padded.substring(i, i + 3))
        }
        return set
    }

    fun tokenOverlapRatio(a: String, b: String): Double {
        val ta = a.split(" ").filter { it.isNotBlank() }.toSet()
        val tb = b.split(" ").filter { it.isNotBlank() }.toSet()
        if (ta.isEmpty() || tb.isEmpty()) return 0.0
        val inter = ta.intersect(tb).size
        return (2.0 * inter) / (ta.size + tb.size)
    }

    /**
     * Combined name score incorporating surface similarity, doctor abbreviation prefix bonus,
     * consonant skeleton similarity (resilient to elided cursive vowels), and phonetic similarity.
     */
    fun combinedNameScore(query: String, candidate: String): Double {
        if (query.isBlank() || candidate.isBlank()) return 0.0
        if (query == candidate) return 1.0

        // Multi-character cursive ligature normalization ("rn" <-> "m", "cl" <-> "d", "vv" <-> "w")
        val qLig = normalizeCursiveLigatures(query)
        val cLig = normalizeCursiveLigatures(candidate)
        val ligatureBonus = if (qLig == cLig && qLig.length >= 4) 0.96 else 0.0

        // Prefix bonus for doctors who abbreviate long brand names (e.g., "dolip" -> "doliprane")
        val prefixBonus = if (query.length >= 4 && candidate.startsWith(query)) {
            0.94
        } else {
            0.0
        }

        val jw = jaroWinkler(query, candidate)
        val wLev = weightedLevenshteinSimilarity(query, candidate)
        val tri = trigramDice(query, candidate)
        val tok = tokenOverlapRatio(query, candidate)
        val surfaceFormula = 0.40 * jw + 0.30 * wLev + 0.20 * tri + 0.10 * tok

        // Check consonant skeleton & phonetic similarity for English terms >= 4 chars
        var skelPhonBonus = 0.0
        val qSkel = TextNormalizer.consonantSkeletonEn(query)
        val cSkel = TextNormalizer.consonantSkeletonEn(candidate)
        if (qSkel.length >= 4 && cSkel.length >= 4) {
            val skelSim = if (qSkel == cSkel) 0.93 else weightedLevenshteinSimilarity(qSkel, cSkel) * 0.90
            val qPhon = TextNormalizer.ocrPhoneticEn(query)
            val cPhon = TextNormalizer.ocrPhoneticEn(candidate)
            val phonSim = if (qPhon == cPhon && qPhon.length >= 4) 0.95 else weightedLevenshteinSimilarity(qPhon, cPhon) * 0.91
            skelPhonBonus = max(skelSim, phonSim)
        }

        return max(max(surfaceFormula, prefixBonus), max(ligatureBonus, skelPhonBonus)).coerceIn(0.0, 0.99)
    }

    private fun normalizeCursiveLigatures(s: String): String =
        s.replace("rn", "m").replace("cl", "d").replace("vv", "w")

    fun isShortDangerousDifference(a: String, b: String): Boolean {
        val minLen = min(a.length, b.length)
        return minLen <= 5 && a != b && abs(a.length - b.length) <= 1
    }
}

package com.roshetareader.app.domain.matching

import java.text.Normalizer

/**
 * Comprehensive Arabic & English prescription text normalizer:
 * - Unicode NFKC + Eastern Arabic/Persian digit normalization + fractions
 * - Attached strength splitting (e.g. "Doliprane1000" -> "Doliprane 1000", "Concor5" -> "Concor 5")
 * - Strict & Folded Arabic keys
 * - English Consonant Skeleton (`consonantSkeletonEn`) & OCR/Phonetic key (`ocrPhoneticEn`)
 *   matching the pre-indexed columns in `egyptian_prescription_drugs.sqlite`
 * - Cross-script Arabic <-> Latin phonetic key for transliterated drug names
 */
object TextNormalizer {

    private val ARABIC_DIACRITICS = Regex("[\u064B-\u065F\u0670\u0640]")
    private val MULTI_SPACE = Regex("\\s+")
    private val DECIMAL_COMMA = Regex("(\\d),(\\d)\\s*(mg|mcg|g|gm|ml|%)")
    private val ATTACHED_UNIT = Regex(
        "(\\d+(?:\\.\\d+)?)(mg|mcg|ug|gm|g|ml|iu|%|مجم|ملجم|جم|مل)\\b",
        RegexOption.IGNORE_CASE
    )
    private val ATTACHED_BRAND_STRENGTH = Regex(
        "([a-zA-Z\u0600-\u06FF]{3,})(1000|875|625|500|400|300|250|200|150|125|100|80|75|60|50|40|30|25|20|15|10|5)\\b"
    )
    private val REPEATED_ALNUM = Regex("([a-z0-9])\\1+")

    fun normalizeGeneral(input: String): String {
        var s = Normalizer.normalize(input, Normalizer.Form.NFKC)
        val sb = StringBuilder(s.length)
        for (ch in s) {
            when (ch) {
                in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
                '×', '✕', '＊', '*' -> sb.append('x')
                '\u2044' -> sb.append('/')
                '½' -> sb.append("1/2")
                '¼' -> sb.append("1/4")
                '¾' -> sb.append("3/4")
                'µ', 'μ' -> sb.append("mc")
                else -> sb.append(ch)
            }
        }
        s = sb.toString()
        s = DECIMAL_COMMA.replace(s, "$1.$2 $3")
        s = ATTACHED_UNIT.replace(s, "$1 $2")
        s = ATTACHED_BRAND_STRENGTH.replace(s, "$1 $2")
        return MULTI_SPACE.replace(s.trim(), " ")
    }

    /** Strict key: preserves Arabic ة/ه and ى/ي distinctions */
    fun strictKey(input: String): String {
        val general = normalizeGeneral(input).lowercase()
        val noDiacritics = ARABIC_DIACRITICS.replace(general, "")
        val cleaned = noDiacritics.replace(Regex("[^a-z0-9\u0600-\u06FF./%+\\-\\s]"), " ")
        return MULTI_SPACE.replace(cleaned.trim(), " ")
    }

    /** Folded key: unifies Arabic alef/teh marbuta/yaa for high-recall candidate generation */
    fun foldedKey(input: String): String {
        val strict = strictKey(input)
        val sb = StringBuilder(strict.length)
        for (ch in strict) {
            when (ch) {
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                'ى' -> sb.append('ي')
                'ة' -> sb.append('ه')
                'ؤ' -> sb.append('و')
                'ئ' -> sb.append('ي')
                else -> sb.append(ch)
            }
        }
        val cleaned = sb.toString().replace(Regex("[^a-z0-9\u0600-\u06FF\\s]"), " ")
        return MULTI_SPACE.replace(cleaned.trim(), " ")
    }

    fun compactKey(input: String): String =
        foldedKey(input).replace(" ", "")

    /**
     * Generates the English consonant skeleton matching `consonant_skeleton_brand_en`
     * in `egyptian_prescription_drugs.sqlite` (e.g. "augmentin" -> "agmntn", "farcocin" -> "frccn").
     */
    fun consonantSkeletonEn(input: String): String {
        val compact = input.lowercase().replace(Regex("[^a-z0-9]"), "")
        if (compact.length <= 3) return compact
        val collapsedStart = if (compact.length >= 2 && compact[0] == compact[1] && compact[0] in "aeiou") {
            compact.substring(1)
        } else {
            compact
        }
        val head = collapsedStart[0]
        val tail = collapsedStart.substring(1).replace(Regex("[aeiou]"), "")
        return "$head$tail"
    }

    /**
     * Generates the English OCR/phonetic key matching `ocr_phonetic_brand_en`
     * in `egyptian_prescription_drugs.sqlite` (e.g. "farcocin" -> "farkokin", "cefotaxime" -> "kefotaksime").
     */
    fun ocrPhoneticEn(input: String): String {
        var s = input.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(MULTI_SPACE, " ")
            .trim()
        if (s.isEmpty()) return ""
        s = s
            .replace("ph", "f")
            .replace("x", "ks")
            .replace("c", "k")
            .replace("q", "k")
            .replace("y", "i")
        s = REPEATED_ALNUM.replace(s, "$1")
        return s
    }

    /**
     * Approximate Arabic -> Latin phonetic transliteration so drug names written in Arabic letters
     * (e.g. "اوجمنتين", "كونكور", "كتافلام") can also match English phonetic aliases.
     */
    fun arabicToLatinPhonetic(input: String): String {
        val folded = foldedKey(input)
        if (!folded.any { it in '\u0600'..'\u06FF' }) return ""
        val sb = StringBuilder()
        for (ch in folded) {
            when (ch) {
                'ا' -> sb.append('a')
                'ب' -> sb.append('b')
                'ت', 'ط' -> sb.append('t')
                'ث', 'س', 'ص' -> sb.append('s')
                'ج', 'غ' -> sb.append('g')
                'ح', 'ه' -> sb.append('h')
                'خ', 'ك', 'ق' -> sb.append('k')
                'د', 'ض' -> sb.append('d')
                'ذ', 'ز', 'ظ' -> sb.append('z')
                'ر' -> sb.append('r')
                'ش' -> sb.append("sh")
                'ع' -> sb.append('a')
                'ف' -> sb.append('f')
                'ل' -> sb.append('l')
                'م' -> sb.append('m')
                'ن' -> sb.append('n')
                'و' -> sb.append('o')
                'ي' -> sb.append('i')
                ' ' -> sb.append(' ')
                in 'a'..'z', in '0'..'9' -> sb.append(ch)
            }
        }
        return ocrPhoneticEn(sb.toString())
    }

    /** Strips common Rx prefixes like R/, Rx/, ℞, 1-, 2), •, B- at start of prescription lines */
    fun stripRxPrefix(line: String): String {
        return line
            .replace("℞", " ")
            .trim()
            .replace(
                Regex("^(?:r[x/\\-.:\\s]+|b[\\-.\\s]+|\\d+[).\\-:\\s]+|[•*\\-]+\\s*)+", RegexOption.IGNORE_CASE),
                ""
            )
            .trim()
    }
}

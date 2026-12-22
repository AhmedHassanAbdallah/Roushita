package com.roshetareader.app.domain.matching

import com.roshetareader.app.data.db.DrugDataSource
import com.roshetareader.app.data.model.DrugCandidate
import com.roshetareader.app.data.model.DrugProduct
import com.roshetareader.app.data.model.MatchConfidenceLevel
import com.roshetareader.app.data.model.ParsedPrescriptionLine
import com.roshetareader.app.data.model.ParsedStrength
import com.roshetareader.app.data.model.PrescriptionItemResult
import com.roshetareader.app.domain.ocr.AiExtractedItem
import com.roshetareader.app.domain.ocr.AiPass2Response
import kotlin.math.abs
import kotlin.math.max

/**
 * High-precision Egyptian Prescription Parsing, Multi-Hypothesis AI Grounding,
 * and Pass-2 Verification Engine over the 31,497-drug SQLite database.
 */
class PrescriptionMatcher(private val dbSource: DrugDataSource) {

    companion object {
        private val STRENGTH_REGEX = Regex(
            "(?i)\\b(\\d+(?:\\.\\d+)?)\\s*(mg|mcg|ug|gm|g|ml|iu|units?|%|مجم|ملجم|جم|مل|وحدة|وحدات)\\b"
        )
        private val COMPOUND_STRENGTH_REGEX = Regex(
            "(?i)\\b(\\d+(?:\\.\\d+)?)\\s*/\\s*(\\d+(?:\\.\\d+)?)\\s*(mg|mcg|gm|g|ml|مجم|جم|مل)?\\b"
        )
        private val STANDALONE_STRENGTH_NUM = Regex(
            "\\b(1000|875|625|500|400|300|250|200|150|125|100|80|75|60|50|40|30|25|20|15|10|5)\\b"
        )
        private val RELEASE_TYPE_REGEX = Regex("\\b(sr|er|xr|cr|mr|xl|retard|dr|la)\\b", RegexOption.IGNORE_CASE)

        private val LASA_PAIRS = listOf(
            "prednisone" to "prednisolone",
            "hydroxyzine" to "hydralazine",
            "clonidine" to "clonazepam",
            "tramadol" to "trazodone",
            "cefotax" to "ceftriaxone",
            "augmentin" to "amoxil",
            "ciprobay" to "ceporex",
            "concor" to "corasore",
            "lasix" to "losec",
            "amaryl" to "amoxil",
            "zantac" to "zyrtec"
        )

        private val FORM_EQUIVALENCE_GROUPS: List<List<String>> = listOf(
            listOf("tab", "tablet", "f.c.t", "قرص", "أقراص", "اقراص"),
            listOf("cap", "capsule", "كبسول", "كبسولة", "كبسولات"),
            listOf("syp", "syrup", "شراب"),
            listOf("susp", "suspension", "معلق", "شراب"),
            listOf("drop", "drops", "نقط", "قطرة", "قطره"),
            listOf("amp", "ampoule", "ampule", "أمبول", "امبول", "حقن"),
            listOf("vial", "فيال", "حقن"),
            listOf("cream", "cr", "كريم"),
            listOf("oint", "ointment", "مرهم"),
            listOf("gel", "جل", "جيل"),
            listOf("lotion", "لوشن", "مس"),
            listOf("sachet", "eff", "effervescent", "كيس", "أكياس", "اكياس", "فوار"),
            listOf("mouth", "wash", "gargle", "مضمضة", "مضمضه", "غسول"),
            listOf("spray", "nasal", "بخاخ", "سبراي"),
            listOf("supp", "suppository", "لبوس", "تحاميل")
        )
    }

    fun parseLine(rawLine: String): ParsedPrescriptionLine {
        val lexicon = dbSource.getAllLexiconEntries()
        val stripped = TextNormalizer.stripRxPrefix(rawLine)
        val strict = TextNormalizer.strictKey(stripped)

        val strengths = mutableListOf<ParsedStrength>()
        val ambiguityWarnings = mutableListOf<String>()

        var remaining = strict

        // 1a. Extract compound strengths first (e.g. "875/125 mg", "125/5 ml")
        COMPOUND_STRENGTH_REGEX.findAll(remaining).forEach { match ->
            val v1 = match.groupValues[1].toDoubleOrNull() ?: return@forEach
            val v2 = match.groupValues[2].toDoubleOrNull() ?: return@forEach
            // Ignore fractions like 1/2, 1/4, 3/4 which are dose quantities, not drug strengths
            if ((v1 == 1.0 && (v2 == 2.0 || v2 == 3.0 || v2 == 4.0)) || (v1 == 3.0 && v2 == 4.0)) {
                return@forEach
            }
            val unitRaw = match.groupValues[3].lowercase().ifBlank { "mg" }
            val unit = normalizeUnit(unitRaw, ambiguityWarnings)
            val mgVal = if (unit == "g") v1 * 1000.0 else if (unit == "mg") v1 else null
            strengths.add(ParsedStrength(v1, unit, match.value.trim(), mgVal))
        }

        // 1b. Extract explicit strengths
        STRENGTH_REGEX.findAll(remaining).forEach { match ->
            val value = match.groupValues[1].toDoubleOrNull() ?: return@forEach
            val unitRaw = match.groupValues[2].lowercase()
            val normalizedUnit = normalizeUnit(unitRaw, ambiguityWarnings)
            val mgVal = when (normalizedUnit) {
                "g" -> value * 1000.0
                "mg" -> value
                else -> null
            }
            if (strengths.none { abs(it.value - value) < 0.01 && it.unit == normalizedUnit }) {
                strengths.add(ParsedStrength(value, normalizedUnit, match.value.trim(), mgVal))
            }
        }
        remaining = STRENGTH_REGEX.replace(remaining, " ")

        // 1c. Detect standalone common strength number (e.g., "Dolip 1000", "Concor 5")
        if (strengths.isEmpty()) {
            STANDALONE_STRENGTH_NUM.find(remaining)?.let { m ->
                val v = m.groupValues[1].toDoubleOrNull()
                if (v != null) {
                    val inferredUnit = if (v == 1000.0) "mg" else "mg"
                    strengths.add(ParsedStrength(v, inferredUnit, m.value, v))
                    remaining = remaining.replaceFirst(m.value, " ")
                }
            }
        }

        // 2. Extract release type (SR / XR / ER / Retard)
        val releaseType = RELEASE_TYPE_REGEX.find(remaining)?.groupValues?.get(1)?.uppercase()
        if (releaseType != null) {
            remaining = RELEASE_TYPE_REGEX.replace(remaining, " ")
        }

        // 3. Longest-match lexicon extraction from SQLite prescription_lexicon
        val dosageForms = mutableListOf<String>()
        val frequencies = mutableListOf<String>()
        val timings = mutableListOf<String>()
        val routes = mutableListOf<String>()
        val instructions = mutableListOf<String>()
        val durations = mutableListOf<String>()

        var working = " $remaining "
        for (entry in lexicon) {
            val tok = entry.normalizedToken.trim()
            if (tok.length < 2) continue
            val pattern = Regex("(?<=^|[\\s.,;:/\\-])" + Regex.escape(tok) + "(?=$|[\\s.,;:/\\-])")
            if (pattern.containsMatchIn(working)) {
                when (entry.category.lowercase()) {
                    "dosage_form" -> dosageForms.add(entry.meaningAr.ifBlank { entry.meaningEn })
                    "frequency" -> frequencies.add(entry.meaningAr.ifBlank { entry.meaningEn })
                    "timing" -> timings.add(entry.meaningAr.ifBlank { entry.meaningEn })
                    "route" -> routes.add(entry.meaningAr.ifBlank { entry.meaningEn })
                    "instruction" -> instructions.add(entry.meaningAr.ifBlank { entry.meaningEn })
                    "duration" -> durations.add(entry.meaningAr.ifBlank { entry.meaningEn })
                }
                if (entry.ambiguityWarning.isNotBlank()) {
                    ambiguityWarnings.add("تنبيه اختصار (${entry.token}): ${entry.ambiguityWarning}")
                }
                working = pattern.replace(working, " ")
            }
        }

        val cleanedName = working.replace(Regex("\\s+"), " ").trim()
        val notesParts = buildList {
            if (strengths.isNotEmpty()) add("التركيز: ${strengths.joinToString(" / ") { it.rawText }}")
            if (dosageForms.isNotEmpty()) add("الشكل: ${dosageForms.distinct().joinToString("، ")}")
            if (frequencies.isNotEmpty()) add("التكرار: ${frequencies.distinct().joinToString("، ")}")
            if (timings.isNotEmpty()) add("التوقيت: ${timings.distinct().joinToString("، ")}")
            if (routes.isNotEmpty()) add("الاستعمال: ${routes.distinct().joinToString("، ")}")
            if (instructions.isNotEmpty()) add("تعليمات: ${instructions.distinct().joinToString("، ")}")
            if (durations.isNotEmpty()) add("المدة: ${durations.distinct().joinToString("، ")}")
        }

        return ParsedPrescriptionLine(
            rawLine = rawLine,
            cleanedNameQuery = cleanedName.ifBlank { strict },
            strengths = strengths,
            dosageForms = dosageForms.distinct(),
            frequencies = frequencies.distinct(),
            timings = timings.distinct(),
            routes = routes.distinct(),
            instructions = instructions.distinct(),
            durations = durations.distinct(),
            releaseType = releaseType,
            ambiguityWarnings = ambiguityWarnings.distinct(),
            doctorNotesSummaryAr = notesParts.joinToString(" • ")
        )
    }

    /**
     * Multi-Hypothesis Gemini AI Item Grounding:
     * Searches & scores candidates across Gemini's primary brand guess, alternative handwriting guesses,
     * raw transcription, and active ingredient guess against the 31,497 Egyptian drugs database.
     */
    fun matchAiExtractedItem(item: AiExtractedItem): PrescriptionItemResult {
        val structuredLine = listOf(
            item.primaryBrandGuess,
            item.strength,
            item.releaseType,
            item.dosageForm
        ).filter { it.isNotBlank() }.joinToString(" ")

        val baseParsed = parseLine(structuredLine.ifBlank { item.rawTranscription })
        val mergedRelease = item.releaseType.trim().uppercase().takeIf { it.isNotEmpty() } ?: baseParsed.releaseType
        val mergedForms = (baseParsed.dosageForms + listOfNotNull(item.dosageForm.takeIf { it.isNotBlank() })).distinct()
        val doctorNotes = item.combinedDoctorInstructionsAr.ifBlank { baseParsed.doctorNotesSummaryAr }

        val parsed = baseParsed.copy(
            rawLine = item.rawTranscription.ifBlank { structuredLine },
            dosageForms = mergedForms,
            releaseType = mergedRelease,
            doctorNotesSummaryAr = doctorNotes
        )

        // Build weighted search hypotheses: primary brand (1.0), raw cleaned (0.97), alternatives (0.95..0.86)
        val hypotheses = LinkedHashMap<String, Double>()
        fun addHypothesis(raw: String, weight: Double) {
            val clean = parseLine(raw).cleanedNameQuery.trim()
            val key = TextNormalizer.foldedKey(clean)
            if (key.length >= 2) {
                val existing = hypotheses[key]
                if (existing == null || weight > existing) {
                    hypotheses[key] = weight
                }
            }
        }

        addHypothesis(item.primaryBrandGuess, 1.00)
        addHypothesis(item.rawTranscription, 0.97)
        item.alternativeGuesses.forEachIndexed { idx, alt ->
            val w = (0.95 - idx * 0.03).coerceAtLeast(0.84)
            addHypothesis(alt, w)
        }

        if (hypotheses.isEmpty()) {
            return PrescriptionItemResult(
                lineNumber = item.lineNumber,
                parsedLine = parsed,
                confidenceLevel = MatchConfidenceLevel.UNCERTAIN,
                candidates = emptyList(),
                globalFlags = parsed.ambiguityWarnings + "تعذر قراءة اسم دواء كافٍ في هذا السطر.",
                fromOnlineAi = true,
                aiReasoningAr = item.pharmacistReasoningAr,
                aiAlternativeReads = item.alternativeGuesses,
                aiVisualConfidence = item.visualConfidence
            )
        }

        // Union candidate pool from all hypotheses + optional active ingredient channel
        val candidatePool = LinkedHashMap<Int, Pair<DrugProduct, String>>()
        for ((hypKey, _) in hypotheses) {
            val compact = hypKey.replace(" ", "")
            val firstWord = hypKey.split(" ").firstOrNull { it.length >= 2 } ?: hypKey
            val skel = TextNormalizer.consonantSkeletonEn(firstWord)
            val phon = TextNormalizer.ocrPhoneticEn(hypKey)
            val arPhon = TextNormalizer.arabicToLatinPhonetic(hypKey)

            val retrieved = dbSource.retrieveCandidateProducts(
                normalizedQuery = hypKey,
                compactQuery = compact,
                firstWord = firstWord,
                skeletonQuery = skel,
                phoneticQuery = phon,
                arabicLatinPhoneticQuery = arPhon,
                limitPerChannel = 40
            )
            for ((pid, pair) in retrieved) {
                candidatePool.putIfAbsent(pid, pair)
            }
        }

        if (item.activeIngredientGuess.isNotBlank()) {
            val byIng = dbSource.retrieveByActiveIngredient(item.activeIngredientGuess, limit = 25)
            for (prod in byIng) {
                candidatePool.putIfAbsent(prod.productId, prod to prod.brandNameEn)
            }
        }

        val activeGuessNorm = TextNormalizer.foldedKey(item.activeIngredientGuess)
        val scored = mutableListOf<DrugCandidate>()

        for ((_, pair) in candidatePool) {
            val (product, matchedAlias) = pair
            var bestWeightedNameScore = 0.0
            var winningHypothesis = ""

            for ((hypKey, hypWeight) in hypotheses) {
                val compact = hypKey.replace(" ", "")
                val firstWord = hypKey.split(" ").firstOrNull { it.length >= 2 } ?: hypKey
                val rawScore = bestProductNameScore(hypKey, compact, firstWord, product, matchedAlias)
                val weighted = rawScore * hypWeight
                if (weighted > bestWeightedNameScore) {
                    bestWeightedNameScore = weighted
                    winningHypothesis = hypKey
                }
            }

            // Check active ingredient alignment bonus
            val ingAligned = activeGuessNorm.length >= 4 &&
                product.activeIngredientsNormalized.lowercase().let { prodIng ->
                    activeGuessNorm.split(" ").filter { it.length >= 4 }.any { prodIng.contains(it) }
                }

            if (bestWeightedNameScore < 0.44 && !ingAligned) continue

            val reasons = mutableListOf<String>()
            val flags = mutableListOf<String>()

            val primaryFolded = TextNormalizer.foldedKey(parseLine(item.primaryBrandGuess).cleanedNameQuery)
            when {
                bestWeightedNameScore >= 0.94 -> reasons.add("تطابق قوي مع الاسم التجاري المصري")
                winningHypothesis != primaryFolded && winningHypothesis.isNotBlank() ->
                    reasons.add("تطابق مع القراءة البديلة لخط اليد ($winningHypothesis)")
                bestWeightedNameScore >= 0.78 -> reasons.add("تشابه عالٍ مع رسم الحروف")
                else -> reasons.add("مرشح محتمل من قاعدة البيانات")
            }

            if (ingAligned) {
                reasons.add("تطابق المادة الفعالة المتوقعة (${product.activeIngredients})")
            }

            val strengthScore = evaluateStrengthMatch(parsed, product, reasons, flags)
            val formScore = evaluateFormMatch(parsed, product, reasons, flags)
            val routeScore = evaluateRouteMatch(parsed, product, reasons)
            val ingBonus = if (ingAligned) 0.05 else 0.0

            if (parsed.releaseType != null) {
                val prodUpper = product.tradeNameEn.uppercase()
                if (prodUpper.contains(parsed.releaseType)) {
                    reasons.add("تطابق نوع الإطلاق الممتد (${parsed.releaseType})")
                } else {
                    flags.add("تعارض نوع الإطلاق: الروشتة تحدد (${parsed.releaseType}) بينما هذا الصنف قد يكون فوري المفعول.")
                }
            }

            if (product.isControlled) {
                flags.add("دواء جدول / خاضع للرقابة — يتطلب مراجعة دقيقة للوصفة الأصلية.")
            }

            val finalScore = (
                0.68 * bestWeightedNameScore +
                    0.16 * strengthScore +
                    0.11 * formScore +
                    0.05 * routeScore +
                    ingBonus
                ).coerceIn(0.0, 0.99)

            scored.add(
                DrugCandidate(
                    product = product,
                    finalScore = finalScore,
                    nameScore = bestWeightedNameScore,
                    matchedAlias = matchedAlias,
                    matchReasons = reasons,
                    safetyFlags = flags
                )
            )
        }

        val topCandidates = deduplicateAndRankCandidates(scored, maxCount = 8)
        return buildPrescriptionItemResult(
            lineNumber = item.lineNumber,
            parsed = parsed,
            topCandidates = topCandidates,
            fromOnlineAi = true,
            aiReasoningAr = item.pharmacistReasoningAr,
            aiAlternativeReads = item.alternativeGuesses,
            aiVisualConfidence = item.visualConfidence
        )
    }

    /**
     * Merges Pass-2 Gemini Database-Grounded Verification decisions into the matched items.
     */
    fun applyPass2Verification(
        initialResults: List<PrescriptionItemResult>,
        pass2: AiPass2Response
    ): List<PrescriptionItemResult> {
        val decisionsByLine = pass2.decisions.associateBy { it.lineNumber }
        return initialResults.map { res ->
            val decision = decisionsByLine[res.lineNumber] ?: return@map res

            if (decision.selectedProductId <= 0) {
                // Gemini visually confirmed none of the DB candidates match what was written
                val note = decision.verificationNoteAr.ifBlank {
                    "لم يؤكد التدقيق البصري تطابق أي صنف في القائمة مع خط اليد المكتوب — راجع الصيدلي."
                }
                return@map res.copy(
                    confidenceLevel = MatchConfidenceLevel.UNCERTAIN,
                    globalFlags = (listOf(note) + res.globalFlags).distinct(),
                    aiReasoningAr = listOf(res.aiReasoningAr, decision.verificationNoteAr)
                        .filter { it.isNotBlank() }
                        .distinct()
                        .joinToString(" — "),
                    pass2Verified = true
                )
            }

            val existingIdx = res.candidates.indexOfFirst { it.product.productId == decision.selectedProductId }
            val verifiedCandidates = if (existingIdx >= 0) {
                val chosen = res.candidates[existingIdx]
                val boostedScore = max(chosen.finalScore, (0.55 * chosen.finalScore + 0.45 * decision.verifiedConfidence))
                    .coerceIn(0.0, 0.99)
                val upgradedChosen = chosen.copy(
                    finalScore = boostedScore,
                    matchReasons = (listOf("تم التحقق البصري المزدوج بـ Gemini مع قاعدة الأدوية المصرية") + chosen.matchReasons).distinct(),
                    aiVerified = true
                )
                listOf(upgradedChosen) + res.candidates.filterIndexed { idx, _ -> idx != existingIdx }
            } else {
                val dbProd = dbSource.getProductById(decision.selectedProductId)
                if (dbProd != null) {
                    val safety = mutableListOf<String>()
                    if (dbProd.isControlled) {
                        safety.add("دواء جدول / خاضع للرقابة — يتطلب مراجعة دقيقة للوصفة الأصلية.")
                    }
                    val injected = DrugCandidate(
                        product = dbProd,
                        finalScore = decision.verifiedConfidence.coerceIn(0.75, 0.98),
                        nameScore = decision.verifiedConfidence.coerceIn(0.75, 0.98),
                        matchedAlias = dbProd.tradeNameEn,
                        matchReasons = listOf("تم اختياره بالتحقق البصري المزدوج من قاعدة الأدوية المصرية"),
                        safetyFlags = safety,
                        aiVerified = true
                    )
                    (listOf(injected) + res.candidates).take(8)
                } else {
                    res.candidates
                }
            }

            val top1 = verifiedCandidates.firstOrNull()
            val top2 = verifiedCandidates.getOrNull(1)
            val newConfidence = when {
                top1 == null || top1.finalScore < 0.72 -> MatchConfidenceLevel.UNCERTAIN
                res.globalFlags.isNotEmpty() || top1.safetyFlags.isNotEmpty() -> MatchConfidenceLevel.REVIEW_REQUIRED
                top1.aiVerified && top1.finalScore >= 0.84 && decision.verifiedConfidence >= 0.82 ->
                    MatchConfidenceLevel.CLEAR_SUGGESTION
                top1.finalScore >= 0.88 && (top2 == null || (top1.finalScore - top2.finalScore) >= 0.05) ->
                    MatchConfidenceLevel.CLEAR_SUGGESTION
                else -> MatchConfidenceLevel.REVIEW_REQUIRED
            }

            val combinedReason = listOf(res.aiReasoningAr, decision.verificationNoteAr)
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(" • ")

            res.copy(
                candidates = verifiedCandidates,
                selectedCandidateIndex = 0,
                confidenceLevel = newConfidence,
                aiReasoningAr = combinedReason,
                pass2Verified = true
            )
        }
    }

    /**
     * Deterministic local clinical safety check across all matched items in a prescription:
     * detects duplicate active ingredients and controlled substances.
     */
    fun detectLocalPrescriptionSafetyAlerts(results: List<PrescriptionItemResult>): List<String> {
        val alerts = mutableListOf<String>()
        val ingredientToDrugs = LinkedHashMap<String, MutableList<String>>()

        for (item in results) {
            val drug = item.bestMatch?.product ?: continue
            if (drug.isControlled) {
                alerts.add("تحتوي الروشتة على صنف خاضع للرقابة/الجدول (${drug.displayTitleAr}) — لا يُصرف إلا بوصفة طبية معتمدة ومراجعة صيدلي.")
            }
            val ingredients = drug.activeIngredientsNormalized
                .split(Regex("[+,;/]"))
                .map { it.trim().lowercase() }
                .filter { it.length >= 4 }
            for (ing in ingredients) {
                ingredientToDrugs.getOrPut(ing) { mutableListOf() }.add(drug.displayTitleAr)
            }
        }

        for ((ing, drugs) in ingredientToDrugs) {
            val distinctDrugs = drugs.distinct()
            if (distinctDrugs.size >= 2) {
                alerts.add(
                    "تنبيه تكرار مادة فعالة ($ing): موجودة في أكثر من صنف بالروشتة (${distinctDrugs.joinToString(" + ")}) — راجع الطبيب أو الصيدلي لتجنب الجرعة الزائدة."
                )
            }
        }
        return alerts.distinct()
    }

    /**
     * Single-line text matcher (used for manual drug line matching and emergency offline OCR fallback).
     */
    fun matchLine(
        rawLine: String,
        overrideDoctorNotes: String? = null,
        fromOnlineAi: Boolean = false
    ): PrescriptionItemResult {
        val baseParsed = parseLine(rawLine)
        val parsed = if (!overrideDoctorNotes.isNullOrBlank()) {
            baseParsed.copy(doctorNotesSummaryAr = overrideDoctorNotes)
        } else {
            baseParsed
        }

        val foldedName = TextNormalizer.foldedKey(parsed.cleanedNameQuery)
        val compactName = TextNormalizer.compactKey(parsed.cleanedNameQuery)
        val firstWord = foldedName.split(" ").firstOrNull { it.length >= 2 } ?: foldedName

        if (firstWord.length < 2) {
            return PrescriptionItemResult(
                parsedLine = parsed,
                confidenceLevel = MatchConfidenceLevel.UNCERTAIN,
                candidates = emptyList(),
                globalFlags = parsed.ambiguityWarnings + "النص المقروء قصير جدًا ولا يكفي لتحديد اسم الدواء.",
                fromOnlineAi = fromOnlineAi
            )
        }

        val rawCandidates = dbSource.retrieveCandidateProducts(
            normalizedQuery = foldedName,
            compactQuery = compactName,
            firstWord = firstWord,
            skeletonQuery = TextNormalizer.consonantSkeletonEn(firstWord),
            phoneticQuery = TextNormalizer.ocrPhoneticEn(foldedName),
            arabicLatinPhoneticQuery = TextNormalizer.arabicToLatinPhonetic(foldedName)
        )

        val scored = mutableListOf<DrugCandidate>()

        for ((_, pair) in rawCandidates) {
            val (product, matchedAlias) = pair
            val nameScore = bestProductNameScore(foldedName, compactName, firstWord, product, matchedAlias)
            if (nameScore < 0.45) continue

            val reasons = mutableListOf<String>()
            val flags = mutableListOf<String>()

            if (nameScore >= 0.94) reasons.add("تطابق قوي للاسم التجاري")
            else if (nameScore >= 0.80) reasons.add("تشابه عالٍ في الاسم")
            else reasons.add("تشابه تقريبي في الاسم")

            val strengthScore = evaluateStrengthMatch(parsed, product, reasons, flags)
            val formScore = evaluateFormMatch(parsed, product, reasons, flags)
            val routeScore = evaluateRouteMatch(parsed, product, reasons)

            if (parsed.releaseType != null) {
                val prodUpper = product.tradeNameEn.uppercase()
                if (prodUpper.contains(parsed.releaseType)) {
                    reasons.add("تطابق نوع الإطلاق (${parsed.releaseType})")
                } else {
                    flags.add("تعارض نوع الإطلاق: الروشتة تحتوي على ${parsed.releaseType} بينما المنتج قد يكون فوري المفعول.")
                }
            }

            if (product.isControlled) {
                flags.add("دواء جدول / خاضع للرقابة — يتطلب مراجعة دقيقة.")
            }

            val finalScore = (
                0.70 * nameScore +
                    0.15 * strengthScore +
                    0.10 * formScore +
                    0.05 * routeScore
                ).coerceIn(0.0, 1.0)

            scored.add(
                DrugCandidate(
                    product = product,
                    finalScore = finalScore,
                    nameScore = nameScore,
                    matchedAlias = matchedAlias,
                    matchReasons = reasons,
                    safetyFlags = flags
                )
            )
        }

        val topCandidates = deduplicateAndRankCandidates(scored, maxCount = 6)
        return buildPrescriptionItemResult(
            lineNumber = 0,
            parsed = parsed,
            topCandidates = topCandidates,
            fromOnlineAi = fromOnlineAi
        )
    }

    private fun deduplicateAndRankCandidates(
        scored: List<DrugCandidate>,
        maxCount: Int
    ): List<DrugCandidate> {
        return scored
            .sortedWith(
                compareByDescending<DrugCandidate> { it.finalScore }
                    .thenByDescending { it.nameScore }
                    .thenBy { if (it.product.numericPriceEgp != null) 0 else 1 }
            )
            .distinctBy {
                "${it.product.brandNameEn.lowercase().ifBlank { it.product.tradeNameEn.lowercase() }}|" +
                    "${it.product.strengthText.lowercase()}|${it.product.dosageFormEn.lowercase()}"
            }
            .take(maxCount)
    }

    private fun buildPrescriptionItemResult(
        lineNumber: Int,
        parsed: ParsedPrescriptionLine,
        topCandidates: List<DrugCandidate>,
        fromOnlineAi: Boolean,
        aiReasoningAr: String = "",
        aiAlternativeReads: List<String> = emptyList(),
        aiVisualConfidence: Double? = null
    ): PrescriptionItemResult {
        val globalFlags = parsed.ambiguityWarnings.toMutableList()
        val top1 = topCandidates.getOrNull(0)
        val top2 = topCandidates.getOrNull(1)

        if (top1 != null && top2 != null) {
            val n1 = top1.product.brandNameEn.lowercase()
            val n2 = top2.product.brandNameEn.lowercase()
            val isLasa = LASA_PAIRS.any { (a, b) ->
                (n1.contains(a) && n2.contains(b)) || (n1.contains(b) && n2.contains(a))
            }
            if (isLasa) {
                globalFlags.add("تحذير تشابه أسماء خطر (LASA) بين المرشح الأول والثاني — تأكد حرفًا بحرف.")
            }
        }

        val confidenceLevel = when {
            top1 == null || top1.finalScore < 0.72 -> MatchConfidenceLevel.UNCERTAIN
            globalFlags.isNotEmpty() || top1.safetyFlags.isNotEmpty() -> MatchConfidenceLevel.REVIEW_REQUIRED
            aiVisualConfidence != null && aiVisualConfidence < 0.65 -> MatchConfidenceLevel.REVIEW_REQUIRED
            top1.finalScore >= 0.87 && (top2 == null || (top1.finalScore - top2.finalScore) >= 0.05) ->
                MatchConfidenceLevel.CLEAR_SUGGESTION
            else -> MatchConfidenceLevel.REVIEW_REQUIRED
        }

        return PrescriptionItemResult(
            lineNumber = lineNumber,
            parsedLine = parsed,
            confidenceLevel = confidenceLevel,
            candidates = topCandidates,
            selectedCandidateIndex = 0,
            globalFlags = globalFlags.distinct(),
            fromOnlineAi = fromOnlineAi,
            aiReasoningAr = aiReasoningAr,
            aiAlternativeReads = aiAlternativeReads,
            aiVisualConfidence = aiVisualConfidence
        )
    }

    private fun normalizeUnit(unitRaw: String, ambiguityWarnings: MutableList<String>): String {
        return when (unitRaw.lowercase()) {
            "gm", "g", "جم" -> "g"
            "mg", "مجم", "ملجم" -> "mg"
            "mcg", "ug" -> {
                ambiguityWarnings.add("تنبيه وحدة تركيز: تم رصد ميكروجرام (mcg) — تأكد من عدم الخلط مع مجم (mg).")
                "mcg"
            }
            "ml", "مل" -> "ml"
            "iu", "unit", "units", "وحدة", "وحدات" -> "iu"
            "%" -> "%"
            else -> unitRaw.lowercase()
        }
    }

    private fun bestProductNameScore(
        foldedQuery: String,
        compactQuery: String,
        firstWord: String,
        product: DrugProduct,
        matchedAlias: String
    ): Double {
        val forms = listOf(
            TextNormalizer.foldedKey(product.brandNameEn),
            TextNormalizer.foldedKey(product.brandNameAr),
            TextNormalizer.foldedKey(product.tradeNameEn),
            TextNormalizer.foldedKey(product.tradeNameAr),
            TextNormalizer.foldedKey(matchedAlias)
        ).filter { it.isNotBlank() }

        var best = 0.0
        val arLatQuery = TextNormalizer.arabicToLatinPhonetic(foldedQuery)
        for (form in forms) {
            val s1 = FuzzyMetrics.combinedNameScore(foldedQuery, form)
            val s2 = FuzzyMetrics.combinedNameScore(firstWord, form.split(" ").firstOrNull() ?: form)
            val s3 = FuzzyMetrics.combinedNameScore(compactQuery, form.replace(" ", ""))
            val s4 = if (arLatQuery.length >= 3) {
                FuzzyMetrics.combinedNameScore(arLatQuery, TextNormalizer.ocrPhoneticEn(form)) * 0.94
            } else {
                0.0
            }
            best = max(best, max(max(s1, s2 * 0.98), max(s3, s4)))
        }
        return best
    }

    private fun evaluateStrengthMatch(
        parsed: ParsedPrescriptionLine,
        product: DrugProduct,
        reasons: MutableList<String>,
        flags: MutableList<String>
    ): Double {
        if (parsed.strengths.isEmpty()) return 0.52
        val prodStrengthNorm = TextNormalizer.strictKey("${product.strengthText} ${product.tradeNameEn}")

        val prodMatches = mutableListOf<Triple<Double, String, Double?>>()
        STRENGTH_REGEX.findAll(prodStrengthNorm).forEach { m ->
            val v = m.groupValues[1].toDoubleOrNull() ?: return@forEach
            val u = when (m.groupValues[2].lowercase()) {
                "gm", "g", "جم" -> "g"
                "mg", "مجم", "ملجم" -> "mg"
                "mcg", "ug" -> "mcg"
                "ml", "مل" -> "ml"
                else -> m.groupValues[2].lowercase()
            }
            val mg = when (u) {
                "g" -> v * 1000.0
                "mg" -> v
                else -> null
            }
            prodMatches.add(Triple(v, u, mg))
        }

        // Also check standalone numbers in product tradeName/strength (e.g., "Concor 5", "Controloc 40")
        if (prodMatches.isEmpty()) {
            STANDALONE_STRENGTH_NUM.findAll(prodStrengthNorm).forEach { m ->
                val v = m.groupValues[1].toDoubleOrNull() ?: return@forEach
                prodMatches.add(Triple(v, "mg", v))
            }
        }

        if (prodMatches.isEmpty()) return 0.45

        for (ps in parsed.strengths) {
            for ((pv, pu, pmg) in prodMatches) {
                if (ps.normalizedMg != null && pmg != null && abs(ps.normalizedMg - pmg) < 0.01) {
                    reasons.add("تطابق التركيز (${ps.rawText})")
                    return 1.0
                }
                if (ps.unit == pu && abs(ps.value - pv) < 0.01) {
                    reasons.add("تطابق التركيز (${ps.rawText})")
                    return 1.0
                }
                // Handle compound penicillin strengths where doctor writes "1 gm" for "875/125 mg" (= 1000 mg) or "625 mg" for "500/125 mg"
                if (ps.normalizedMg != null && prodMatches.size >= 2) {
                    val sumMg = prodMatches.mapNotNull { it.third }.sum()
                    if (sumMg > 0 && abs(ps.normalizedMg - sumMg) < 1.0) {
                        reasons.add("تطابق مجموع التركيز المركب (${ps.rawText})")
                        return 1.0
                    }
                }
            }
        }
        flags.add(
            "التركيز في الروشتة (${parsed.strengths.first().rawText}) يختلف عن تركيز هذا الصنف (${product.strengthText.ifBlank { "غير محدد" }})."
        )
        return 0.12
    }

    private fun evaluateFormMatch(
        parsed: ParsedPrescriptionLine,
        product: DrugProduct,
        reasons: MutableList<String>,
        flags: MutableList<String>
    ): Double {
        if (parsed.dosageForms.isEmpty()) return 0.52
        val prodForm = "${product.dosageFormAr} ${product.dosageFormEn} ${product.tradeNameEn} ${product.tradeNameAr}".lowercase()
        if (prodForm.isBlank()) return 0.50

        val matched = parsed.dosageForms.any { writtenForm ->
            val fl = writtenForm.lowercase()
            prodForm.contains(fl) || FORM_EQUIVALENCE_GROUPS.any { group ->
                group.any { fl.contains(it) } && group.any { prodForm.contains(it) }
            }
        }
        return if (matched) {
            reasons.add("تطابق الشكل الدوائي (${product.dosageFormAr.ifBlank { product.dosageFormEn }})")
            1.0
        } else {
            flags.add("تحقق من الشكل الدوائي: المنتج (${product.dosageFormAr.ifBlank { product.dosageFormEn }}).")
            0.18
        }
    }

    private fun evaluateRouteMatch(
        parsed: ParsedPrescriptionLine,
        product: DrugProduct,
        reasons: MutableList<String>
    ): Double {
        if (parsed.routes.isEmpty() || product.route.isBlank()) return 0.5
        val rProd = product.route.lowercase()
        val hit = parsed.routes.any { rProd.contains(it.lowercase()) }
        if (hit) reasons.add("تطابق طريقة الاستعمال")
        return if (hit) 1.0 else 0.3
    }
}

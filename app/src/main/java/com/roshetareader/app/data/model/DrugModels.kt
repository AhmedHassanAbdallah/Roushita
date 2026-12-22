package com.roshetareader.app.data.model

data class DrugProduct(
    val productId: Int,
    val tradeNameEn: String,
    val tradeNameAr: String,
    val brandNameEn: String,
    val brandNameAr: String,
    val strengthText: String,
    val dosageFormEn: String,
    val dosageFormAr: String,
    val packText: String,
    val activeIngredients: String,
    val activeIngredientsNormalized: String,
    val manufacturer: String,
    val drugClass: String,
    val route: String,
    val priceEgp: String,
    val oldPriceEgp: String,
    val altSourcePriceEgp: String,
    val barcode: String,
    val barcodeValid: String,
    val units: String,
    val usesAr: String,
    val controlledFlag: Int,
    val controlledReviewRequired: Int,
    val controlledCategories: String,
    val controlledDetails: String,
    val searchNameEn: String,
    val searchNameAr: String,
    val searchBrandEn: String,
    val searchBrandAr: String,
    val compactSearchEn: String,
    val compactSearchAr: String,
    val sourceNames: String,
    val dataQualityFlags: String
) {
    val isControlled: Boolean get() = controlledFlag == 1
    val displayTitleAr: String get() = tradeNameAr.ifBlank { tradeNameEn }
    val numericPriceEgp: Double?
        get() = priceEgp.trim().toDoubleOrNull()?.takeIf { it > 0.0 }
    val displayPrice: String
        get() {
            val p = priceEgp.trim()
            return if (p.isNotEmpty() && p != "0" && p != "0.0") "$p ج.م" else "غير متوفر"
        }
}

data class ControlledMatchInfo(
    val matchedIngredient: String,
    val legalSource: String,
    val schedule: String,
    val section: String,
    val substanceEn: String,
    val conditionAr: String,
    val confidence: String
)

data class LexiconEntry(
    val token: String,
    val normalizedToken: String,
    val language: String,
    val category: String,
    val meaningAr: String,
    val meaningEn: String,
    val examples: String,
    val ambiguityWarning: String,
    val confidence: String
)

data class ParsedStrength(
    val value: Double,
    val unit: String,
    val rawText: String,
    val normalizedMg: Double? = null
)

data class ParsedPrescriptionLine(
    val rawLine: String,
    val cleanedNameQuery: String,
    val strengths: List<ParsedStrength>,
    val dosageForms: List<String>,
    val frequencies: List<String>,
    val timings: List<String>,
    val routes: List<String>,
    val instructions: List<String>,
    val durations: List<String>,
    val releaseType: String?,
    val ambiguityWarnings: List<String>,
    val doctorNotesSummaryAr: String
)

enum class MatchConfidenceLevel {
    CLEAR_SUGGESTION,   // High confidence verified match with no safety flags
    REVIEW_REQUIRED,    // Moderate confidence, narrow margin, or safety/LASA/controlled flag
    UNCERTAIN           // Low confidence (manual pharmacist confirmation required)
}

enum class AiReadingMode(
    val id: String,
    val titleAr: String,
    val subtitleAr: String,
    val preferredModels: List<String>
) {
    BALANCED(
        id = "balanced",
        titleAr = "الوضع الذكي المتوازن (موصى به)",
        subtitleAr = "سرعة عالية ودقة ممتازة مع تحقق مزدوج تلقائي (Gemini Helium / 3.8 Flash)",
        preferredModels = listOf(
            "gemini-helium",
            "gemini-3.8-flash",
            "gemini-3.6-flash",
            "gemini-3.5-flash-lite",
            "gemini-2.5-flash-lite"
        )
    ),
    ULTRA_DEEP(
        id = "ultra_deep",
        titleAr = "وضع الخطوط المستعصية الفائق",
        subtitleAr = "أعمق استنتاج بصري وصيدلي + صورة مزدوجة محسنة التباين (Gemini 4 Neon / Carbon)",
        preferredModels = listOf(
            "gemini-4-neon",
            "gemini-4-carbon",
            "gemini-helium",
            "gemini-3.8-flash",
            "gemini-3.6-flash",
            "gemini-3.5-flash-lite"
        )
    ),
    FAST(
        id = "fast",
        titleAr = "وضع السرعة الفائقة والاقتصادي",
        subtitleAr = "استهلاك أقل للباقة واستجابة سريعة (Gemini 3.5 Flash-Lite)",
        preferredModels = listOf(
            "gemini-3.5-flash-lite",
            "gemini-3.6-flash",
            "gemini-helium",
            "gemini-2.5-flash-lite"
        )
    ),
    CUSTOM(
        id = "custom",
        titleAr = "موديل مخصص",
        subtitleAr = "استخدام اسم موديل Gemini محدد يدويًا مع بديل تلقائي عند الطوارئ",
        preferredModels = listOf(
            "gemini-helium",
            "gemini-3.8-flash",
            "gemini-3.5-flash-lite"
        )
    );

    companion object {
        fun fromId(id: String): AiReadingMode =
            entries.firstOrNull { it.id == id } ?: BALANCED
    }
}

data class PrescriptionContextInfo(
    val doctorSpecialtyAr: String = "",
    val doctorOrClinicName: String = "",
    val patientInfoAr: String = "",
    val inferredConditionAr: String = "",
    val interactionAndSafetyAlertsAr: List<String> = emptyList(),
    val imageQualityAssessmentAr: String = "",
    val modelUsed: String = "",
    val secondPassVerifiedCount: Int = 0
)

data class DrugCandidate(
    val product: DrugProduct,
    val finalScore: Double,
    val nameScore: Double,
    val matchedAlias: String,
    val matchReasons: List<String>,
    val safetyFlags: List<String>,
    val aiVerified: Boolean = false
)

data class PrescriptionItemResult(
    val lineNumber: Int = 0,
    val parsedLine: ParsedPrescriptionLine,
    val confidenceLevel: MatchConfidenceLevel,
    val candidates: List<DrugCandidate>,
    val selectedCandidateIndex: Int = 0,
    val globalFlags: List<String>,
    val fromOnlineAi: Boolean = true,
    val aiReasoningAr: String = "",
    val aiAlternativeReads: List<String> = emptyList(),
    val aiVisualConfidence: Double? = null,
    val pass2Verified: Boolean = false
) {
    val bestMatch: DrugCandidate?
        get() = candidates.getOrNull(selectedCandidateIndex) ?: candidates.firstOrNull()
}

data class DatabaseStats(
    val productsCount: Int,
    val aliasesCount: Int,
    val lexiconCount: Int,
    val controlledCount: Int
)

data class SavedPrescriptionDrugSummary(
    val productId: Int,
    val displayNameAr: String,
    val tradeNameEn: String,
    val activeIngredients: String,
    val priceEgp: String,
    val doctorNotesAr: String,
    val rawLine: String,
    val isControlled: Boolean
)

data class SavedPrescriptionRecord(
    val id: String,
    val timestampMillis: Long,
    val specialtyAr: String,
    val inferredConditionAr: String,
    val modelUsed: String,
    val items: List<SavedPrescriptionDrugSummary>,
    val clinicalAlertsAr: List<String>,
    val totalEstimatedPriceEgp: Double
)

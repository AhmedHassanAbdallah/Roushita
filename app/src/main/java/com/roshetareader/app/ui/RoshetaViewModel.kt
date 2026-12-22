package com.roshetareader.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.roshetareader.app.data.AppPreferences
import com.roshetareader.app.data.PrescriptionHistoryStore
import com.roshetareader.app.data.db.DrugDatabaseHelper
import com.roshetareader.app.data.model.AiReadingMode
import com.roshetareader.app.data.model.ControlledMatchInfo
import com.roshetareader.app.data.model.DatabaseStats
import com.roshetareader.app.data.model.DrugProduct
import com.roshetareader.app.data.model.MatchConfidenceLevel
import com.roshetareader.app.data.model.PrescriptionContextInfo
import com.roshetareader.app.data.model.PrescriptionItemResult
import com.roshetareader.app.data.model.SavedPrescriptionRecord
import com.roshetareader.app.domain.matching.PrescriptionMatcher
import com.roshetareader.app.domain.ocr.AiLineCandidateBundle
import com.roshetareader.app.domain.ocr.ImagePreprocessor
import com.roshetareader.app.domain.ocr.OfflineOcrEngine
import com.roshetareader.app.domain.ocr.OnlineAiVisionClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

data class RoshetaUiState(
    val isDbReady: Boolean = false,
    val dbCopyProgress: Float = 0f,
    val dbError: String? = null,
    val dbStats: DatabaseStats? = null,
    val showDisclaimerDialog: Boolean = true,
    // Analysis state
    val isAnalyzing: Boolean = false,
    val analysisStepProgress: Float = 0f,
    val analysisStatusMessage: String = "",
    val needsApiKeyPrompt: Boolean = false,
    val lastCapturedBitmap: Bitmap? = null,
    val lastRawOcrLines: List<String> = emptyList(),
    val prescriptionContext: PrescriptionContextInfo? = null,
    val prescriptionResults: List<PrescriptionItemResult> = emptyList(),
    val analysisError: String? = null,
    val canRunOfflineEmergencyFallback: Boolean = false,
    // Drug search & details
    val searchQuery: String = "",
    val searchOnlyControlled: Boolean = false,
    val searchResults: List<DrugProduct> = emptyList(),
    val selectedDrug: DrugProduct? = null,
    val selectedDrugControlledInfo: List<ControlledMatchInfo> = emptyList(),
    val selectedDrugAlternatives: List<DrugProduct> = emptyList(),
    // History
    val historyRecords: List<SavedPrescriptionRecord> = emptyList(),
    // Gemini AI configuration & testing
    val savedApiKey: String = "",
    val hasBuiltInKey: Boolean = false,
    val aiReadingMode: AiReadingMode = AiReadingMode.BALANCED,
    val customModelId: String = "gemini-helium",
    val dualEnhancedVision: Boolean = true,
    val enablePass2Verification: Boolean = true,
    val isTestingApiKey: Boolean = false,
    val apiKeyTestMessage: String? = null,
    val apiKeyTestSuccess: Boolean? = null,
    val discoveredModels: List<String> = emptyList()
) {
    val isGeminiConfigured: Boolean
        get() = savedApiKey.isNotBlank()

    val totalEstimatedPriceEgp: Double
        get() = prescriptionResults.sumOf { it.bestMatch?.product?.numericPriceEgp ?: 0.0 }
}

class RoshetaViewModel(application: Application) : AndroidViewModel(application) {

    private val dbHelper = DrugDatabaseHelper(application)
    private val matcher = PrescriptionMatcher(dbHelper)
    private val onlineAiClient = OnlineAiVisionClient()
    private val offlineOcr = OfflineOcrEngine()
    private val prefs = AppPreferences(application)
    private val historyStore = PrescriptionHistoryStore(application)

    private val _uiState = MutableStateFlow(
        RoshetaUiState(
            showDisclaimerDialog = !prefs.disclaimerAccepted,
            savedApiKey = prefs.geminiApiKey,
            hasBuiltInKey = prefs.hasBuiltInApiKey,
            aiReadingMode = prefs.aiReadingMode,
            customModelId = prefs.customModelId,
            dualEnhancedVision = prefs.dualEnhancedVision,
            enablePass2Verification = prefs.enablePass2Verification,
            historyRecords = historyStore.loadHistory()
        )
    )
    val uiState: StateFlow<RoshetaUiState> = _uiState.asStateFlow()

    init {
        initializeDatabase()
    }

    fun initializeDatabase() {
        viewModelScope.launch {
            _uiState.update { it.copy(dbError = null, dbCopyProgress = 0.05f) }
            val result = dbHelper.ensureDatabaseCopied { p ->
                _uiState.update { it.copy(dbCopyProgress = p) }
            }
            result.onSuccess {
                val stats = withContext(Dispatchers.IO) { dbHelper.getDatabaseStats() }
                val initialSearch = withContext(Dispatchers.IO) { dbHelper.manualSearch("", false, 30) }
                _uiState.update {
                    it.copy(
                        isDbReady = true,
                        dbCopyProgress = 1f,
                        dbStats = stats,
                        searchResults = initialSearch
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(dbError = err.message ?: "حدث خطأ أثناء تجهيز قاعدة البيانات.")
                }
            }
        }
    }

    fun acceptDisclaimer() {
        prefs.disclaimerAccepted = true
        _uiState.update { it.copy(showDisclaimerDialog = false) }
    }

    fun saveApiKey(key: String, autoRetryPendingBitmap: Boolean = false) {
        val cleaned = onlineAiClient.sanitizeApiKey(key)
        prefs.geminiApiKey = cleaned
        _uiState.update {
            it.copy(
                savedApiKey = prefs.geminiApiKey,
                needsApiKeyPrompt = false,
                apiKeyTestMessage = null,
                apiKeyTestSuccess = null
            )
        }
        if (autoRetryPendingBitmap && _uiState.value.lastCapturedBitmap != null && prefs.geminiApiKey.isNotBlank()) {
            reanalyzeCurrentBitmapWithGemini()
        }
    }

    fun updateAiReadingMode(mode: AiReadingMode) {
        prefs.aiReadingMode = mode
        _uiState.update { it.copy(aiReadingMode = mode) }
    }

    fun updateCustomModelId(modelId: String) {
        prefs.customModelId = modelId
        _uiState.update { it.copy(customModelId = modelId.trim()) }
    }

    fun updateDualEnhancedVision(enabled: Boolean) {
        prefs.dualEnhancedVision = enabled
        _uiState.update { it.copy(dualEnhancedVision = enabled) }
    }

    fun updateEnablePass2Verification(enabled: Boolean) {
        prefs.enablePass2Verification = enabled
        _uiState.update { it.copy(enablePass2Verification = enabled) }
    }

    fun testApiKeyConnection(candidateKey: String = _uiState.value.savedApiKey) {
        val keyToTest = onlineAiClient.sanitizeApiKey(candidateKey)
        if (keyToTest.isBlank()) {
            _uiState.update {
                it.copy(
                    apiKeyTestSuccess = false,
                    apiKeyTestMessage = "يرجى إدخال مفتاح Gemini API أولاً."
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isTestingApiKey = true,
                    apiKeyTestMessage = "جاري اختبار الاتصال بخوادم Gemini واكتشاف الموديلات...",
                    apiKeyTestSuccess = null
                )
            }
            val state = _uiState.value
            val testRes = onlineAiClient.testApiKeyConnection(
                apiKey = keyToTest,
                readingMode = state.aiReadingMode,
                customModelId = state.customModelId
            )
            testRes.onSuccess { info ->
                // Save automatically on successful test
                prefs.geminiApiKey = keyToTest
                val models = onlineAiClient.fetchAvailableVisionModels(keyToTest).getOrDefault(emptyList())
                _uiState.update {
                    it.copy(
                        isTestingApiKey = false,
                        savedApiKey = keyToTest,
                        needsApiKeyPrompt = false,
                        discoveredModels = models,
                        apiKeyTestSuccess = true,
                        apiKeyTestMessage = "متصل بنجاح! الموديل النشط: ${info.workingModel} • زمن الاستجابة: ${info.latencyMs}ms • الموديلات المتاحة: ${info.availableModelsCount}"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isTestingApiKey = false,
                        apiKeyTestSuccess = false,
                        apiKeyTestMessage = err.message ?: "فشل اختبار الاتصال."
                    )
                }
            }
        }
    }

    fun refreshAvailableModels() {
        val key = _uiState.value.savedApiKey
        if (key.isBlank()) return
        viewModelScope.launch {
            onlineAiClient.fetchAvailableVisionModels(key).onSuccess { models ->
                _uiState.update { it.copy(discoveredModels = models) }
            }
        }
    }

    /**
     * Primary Gemini AI-First Prescription Analysis when a photo is captured or selected from Gallery.
     */
    fun analyzePrescriptionImage(uri: Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isAnalyzing = true,
                    analysisStepProgress = 0.12f,
                    analysisError = null,
                    needsApiKeyPrompt = false,
                    canRunOfflineEmergencyFallback = false,
                    analysisStatusMessage = "جاري تجهيز صورة الروشتة بأعلى دقة (2560px)...",
                    prescriptionContext = null,
                    prescriptionResults = emptyList(),
                    lastRawOcrLines = emptyList()
                )
            }

            // Ensure DB is ready before matching
            if (!_uiState.value.isDbReady) {
                dbHelper.ensureDatabaseCopied()
            }

            val bitmap = withContext(Dispatchers.IO) {
                ImagePreprocessor.loadOrientedBitmap(getApplication(), uri, maxDimension = 2560)
            }
            if (bitmap == null) {
                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        analysisError = "تعذر قراءة ملف الصورة. يرجى التقاط صورة جديدة أو اختيار صورة واضحة."
                    )
                }
                return@launch
            }

            _uiState.update { it.copy(lastCapturedBitmap = bitmap) }
            runGeminiTwoPassPipeline(
                bitmap = bitmap,
                forceUltraDeep = false,
                userHintAr = ""
            )
        }
    }

    /**
     * Re-runs Gemini Vision on the currently loaded prescription photo
     * (optionally in Ultra-Deep Handwriting mode with user hint).
     */
    fun reanalyzeCurrentBitmapWithGemini(
        forceUltraDeep: Boolean = false,
        userHintAr: String = ""
    ) {
        val bitmap = _uiState.value.lastCapturedBitmap ?: return
        viewModelScope.launch {
            runGeminiTwoPassPipeline(
                bitmap = bitmap,
                forceUltraDeep = forceUltraDeep,
                userHintAr = userHintAr
            )
        }
    }

    /**
     * Rotates the current prescription photo 90 degrees clockwise and re-runs Gemini Vision.
     */
    fun rotateCurrentImage90AndReanalyze() {
        val current = _uiState.value.lastCapturedBitmap ?: return
        viewModelScope.launch {
            val rotated = withContext(Dispatchers.Default) {
                ImagePreprocessor.rotateBitmap(current, 90f)
            }
            _uiState.update { it.copy(lastCapturedBitmap = rotated) }
            runGeminiTwoPassPipeline(
                bitmap = rotated,
                forceUltraDeep = false,
                userHintAr = ""
            )
        }
    }

    private suspend fun runGeminiTwoPassPipeline(
        bitmap: Bitmap,
        forceUltraDeep: Boolean,
        userHintAr: String
    ) {
        val state = _uiState.value
        val apiKey = state.savedApiKey
        if (apiKey.isBlank()) {
            _uiState.update {
                it.copy(
                    isAnalyzing = false,
                    needsApiKeyPrompt = true,
                    canRunOfflineEmergencyFallback = true,
                    analysisError = "أدخل مفتاح Gemini API لتفعيل قراءة الروشتة بالذكاء الاصطناعي فوراً."
                )
            }
            return
        }

        val activeMode = if (forceUltraDeep) AiReadingMode.ULTRA_DEEP else state.aiReadingMode
        val useDualImage = forceUltraDeep || state.dualEnhancedVision

        _uiState.update {
            it.copy(
                isAnalyzing = true,
                needsApiKeyPrompt = false,
                analysisError = null,
                canRunOfflineEmergencyFallback = false,
                analysisStepProgress = 0.28f,
                analysisStatusMessage = if (forceUltraDeep) {
                    "المرحلة 1/2: فحص فائق العمق لخط اليد المتشابك بصورة مزدوجة التباين عبر Gemini..."
                } else {
                    "المرحلة 1/2: جاري فك خط الطبيب وتحديد التخصص والجرعات عبر Gemini Vision..."
                }
            )
        }

        var enhancedBitmap: Bitmap? = null
        try {
            if (useDualImage) {
                enhancedBitmap = withContext(Dispatchers.Default) {
                    ImagePreprocessor.enhanceForOcr(bitmap)
                }
            }

            val pass1Result = onlineAiClient.extractPrescriptionPass1(
                originalBitmap = bitmap,
                enhancedBitmap = enhancedBitmap,
                apiKey = apiKey,
                readingMode = activeMode,
                customModelId = state.customModelId,
                userHintAr = userHintAr
            )

            pass1Result.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        canRunOfflineEmergencyFallback = true,
                        analysisError = err.message ?: "تعذر تحليل الروشتة عبر Gemini."
                    )
                }
                return
            }

            val pass1 = pass1Result.getOrThrow()
            if (pass1.items.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        prescriptionContext = pass1.contextInfo,
                        prescriptionResults = emptyList(),
                        analysisError = "لم يتم رصد أصناف دوائية واضحة في هذه الصورة. تأكد من أن الصورة تشمل جزء الأدوية المكتوبة أو جرّب تدوير الصورة 90° أو الفحص الفائق."
                    )
                }
                return
            }

            _uiState.update {
                it.copy(
                    analysisStepProgress = 0.62f,
                    analysisStatusMessage = "جاري مطابقة ${pass1.items.size} صنف وبدائل الخط مع 31,497 دواء مصري..."
                )
            }

            var matchedResults = withContext(Dispatchers.Default) {
                pass1.items.map { item -> matcher.matchAiExtractedItem(item) }
            }

            // Decide if Pass 2 DB-Grounded Visual Verification should run
            val needsPass2 = (forceUltraDeep || state.enablePass2Verification) &&
                matchedResults.any { res ->
                    res.candidates.isNotEmpty() && (
                        forceUltraDeep ||
                            res.confidenceLevel != MatchConfidenceLevel.CLEAR_SUGGESTION ||
                            (res.aiVisualConfidence ?: 1.0) < 0.88 ||
                            res.candidates.size >= 2
                        )
                }

            var finalContext = pass1.contextInfo
            if (needsPass2) {
                _uiState.update {
                    it.copy(
                        analysisStepProgress = 0.84f,
                        analysisStatusMessage = "المرحلة 2/2: تدقيق بصري مزدوج مع الأصناف المصرية المسجلة وفحص التداخلات..."
                    )
                }

                val bundles = matchedResults.mapIndexedNotNull { idx, res ->
                    if (res.candidates.isEmpty()) return@mapIndexedNotNull null
                    val srcItem = pass1.items.getOrNull(idx)
                    AiLineCandidateBundle(
                        lineNumber = res.lineNumber,
                        rawTranscription = res.parsedLine.rawLine,
                        primaryGuess = srcItem?.primaryBrandGuess ?: res.parsedLine.cleanedNameQuery,
                        strength = srcItem?.strength ?: res.parsedLine.strengths.joinToString(" ") { it.rawText },
                        dosageForm = srcItem?.dosageForm ?: res.parsedLine.dosageForms.joinToString(" "),
                        candidates = res.candidates
                    )
                }

                val pass2Res = onlineAiClient.verifyWithDatabaseCandidatesPass2(
                    originalBitmap = bitmap,
                    apiKey = apiKey,
                    contextInfo = pass1.contextInfo,
                    lineBundles = bundles,
                    readingMode = activeMode,
                    customModelId = state.customModelId
                )

                pass2Res.onSuccess { pass2 ->
                    matchedResults = withContext(Dispatchers.Default) {
                        matcher.applyPass2Verification(matchedResults, pass2)
                    }
                    val mergedAlerts = (
                        pass1.contextInfo.interactionAndSafetyAlertsAr +
                            pass2.clinicalSafetyAlertsAr
                        ).map { it.trim() }.filter { it.isNotEmpty() }.distinct()

                    finalContext = pass1.contextInfo.copy(
                        interactionAndSafetyAlertsAr = mergedAlerts,
                        secondPassVerifiedCount = pass2.decisions.count { it.selectedProductId > 0 }
                    )
                }
            }

            // Always run deterministic local duplicate-active-ingredient & controlled substance checks
            val localAlerts = matcher.detectLocalPrescriptionSafetyAlerts(matchedResults)
            finalContext = finalContext.copy(
                interactionAndSafetyAlertsAr = (localAlerts + finalContext.interactionAndSafetyAlertsAr).distinct()
            )

            val updatedHistory = withContext(Dispatchers.IO) {
                historyStore.savePrescription(finalContext, matchedResults)
            }

            _uiState.update {
                it.copy(
                    isAnalyzing = false,
                    analysisStepProgress = 1f,
                    prescriptionContext = finalContext,
                    prescriptionResults = matchedResults,
                    historyRecords = updatedHistory,
                    analysisError = null
                )
            }
        } finally {
            if (enhancedBitmap != null && enhancedBitmap != bitmap && !enhancedBitmap.isRecycled) {
                enhancedBitmap.recycle()
            }
        }
    }

    /**
     * Emergency offline OCR fallback ONLY when user has no internet connection at all.
     */
    fun runEmergencyOfflineFallback() {
        val bitmap = _uiState.value.lastCapturedBitmap ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isAnalyzing = true,
                    analysisError = null,
                    analysisStepProgress = 0.5f,
                    analysisStatusMessage = "جاري تشغيل القراءة المحلية الاحتياطية بدون إنترنت..."
                )
            }
            try {
                val lines = offlineOcr.extractLinesOffline(bitmap)
                val matched = withContext(Dispatchers.Default) {
                    lines.mapIndexed { idx, line ->
                        matcher.matchLine(line, fromOnlineAi = false).copy(lineNumber = idx + 1)
                    }.filter { it.candidates.isNotEmpty() || it.parsedLine.cleanedNameQuery.length >= 4 }
                }
                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        lastRawOcrLines = lines,
                        prescriptionContext = PrescriptionContextInfo(
                            modelUsed = "وضع الطوارئ المحلي (بدون إنترنت)",
                            interactionAndSafetyAlertsAr = matcher.detectLocalPrescriptionSafetyAlerts(matched)
                        ),
                        prescriptionResults = matched,
                        analysisError = if (matched.isEmpty()) {
                            "القراءة بدون إنترنت محدودة جداً مع خط اليد. يرجى الاتصال بالإنترنت للقراءة عبر Gemini Vision."
                        } else null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        analysisError = "تعذر تشغيل الوضع الاحتياطي: ${e.message}"
                    )
                }
            }
        }
    }

    /**
     * Allows user to tap any nearby candidate on a prescription card to make it the active selection.
     */
    fun selectCandidateForLine(itemIndex: Int, candidateIndex: Int) {
        _uiState.update { state ->
            val currentList = state.prescriptionResults.toMutableList()
            val target = currentList.getOrNull(itemIndex) ?: return@update state
            if (candidateIndex !in target.candidates.indices) return@update state

            currentList[itemIndex] = target.copy(selectedCandidateIndex = candidateIndex)
            val refreshedLocalAlerts = matcher.detectLocalPrescriptionSafetyAlerts(currentList)
            val updatedContext = state.prescriptionContext?.let { ctx ->
                val nonDuplicateOldAlerts = ctx.interactionAndSafetyAlertsAr.filterNot {
                    it.startsWith("تنبيه تكرار مادة فعالة") || it.startsWith("تحتوي الروشتة على صنف خاضع")
                }
                ctx.copy(interactionAndSafetyAlertsAr = (refreshedLocalAlerts + nonDuplicateOldAlerts).distinct())
            }
            state.copy(
                prescriptionResults = currentList,
                prescriptionContext = updatedContext
            )
        }
    }

    /** Manual drug line entry (e.g. 'Hibiotic 1 gm 1x2') */
    fun analyzeManualLine(line: String) {
        if (line.isBlank()) return
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                matcher.matchLine(line, fromOnlineAi = false)
                    .copy(lineNumber = _uiState.value.prescriptionResults.size + 1)
            }
            _uiState.update {
                val updatedList = listOf(result) + it.prescriptionResults
                it.copy(
                    prescriptionResults = updatedList,
                    analysisError = null
                )
            }
        }
    }

    fun updateSearch(query: String, onlyControlled: Boolean = _uiState.value.searchOnlyControlled) {
        _uiState.update { it.copy(searchQuery = query, searchOnlyControlled = onlyControlled) }
        viewModelScope.launch {
            val results = withContext(Dispatchers.IO) {
                dbHelper.manualSearch(query, onlyControlled, 60)
            }
            _uiState.update { it.copy(searchResults = results) }
        }
    }

    fun selectDrugForDetails(product: DrugProduct) {
        _uiState.update {
            it.copy(
                selectedDrug = product,
                selectedDrugControlledInfo = emptyList(),
                selectedDrugAlternatives = emptyList()
            )
        }
        viewModelScope.launch {
            val controlled = withContext(Dispatchers.IO) {
                if (product.isControlled) dbHelper.getControlledMatchesForProduct(product.productId) else emptyList()
            }
            val alternatives = withContext(Dispatchers.IO) {
                dbHelper.getAlternativesByActiveIngredient(product.activeIngredientsNormalized, product.productId, 25)
            }
            _uiState.update {
                it.copy(
                    selectedDrugControlledInfo = controlled,
                    selectedDrugAlternatives = alternatives
                )
            }
        }
    }

    fun openDrugDetailsById(productId: Int, onLoaded: () -> Unit) {
        if (productId <= 0) return
        viewModelScope.launch {
            val product = withContext(Dispatchers.IO) { dbHelper.getProductById(productId) }
            if (product != null) {
                selectDrugForDetails(product)
                onLoaded()
            }
        }
    }

    fun deleteHistoryRecord(recordId: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { historyStore.deleteRecord(recordId) }
            _uiState.update { it.copy(historyRecords = updated) }
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { historyStore.clearAll() }
            _uiState.update { it.copy(historyRecords = updated) }
        }
    }

    fun buildShareablePrescriptionSummary(): String {
        val state = _uiState.value
        val sb = StringBuilder()
        sb.appendLine("📋 ملخص قراءة الروشتة — تطبيق روشتة AI")
        state.prescriptionContext?.let { ctx ->
            if (ctx.doctorSpecialtyAr.isNotBlank()) sb.appendLine("• التخصص: ${ctx.doctorSpecialtyAr}")
            if (ctx.inferredConditionAr.isNotBlank()) sb.appendLine("• السياق الطبي: ${ctx.inferredConditionAr}")
        }
        sb.appendLine("────────────────────")
        state.prescriptionResults.forEachIndexed { index, item ->
            val drug = item.bestMatch?.product
            val name = drug?.displayTitleAr ?: item.parsedLine.cleanedNameQuery
            val en = drug?.tradeNameEn?.let { " ($it)" }.orEmpty()
            val price = drug?.displayPrice ?: "غير متوفر"
            sb.appendLine("${index + 1}. $name$en")
            if (!drug?.activeIngredients.isNullOrBlank()) {
                sb.appendLine("   المادة الفعالة: ${drug?.activeIngredients}")
            }
            if (item.parsedLine.doctorNotesSummaryAr.isNotBlank()) {
                sb.appendLine("   الجرعة والاستعمال: ${item.parsedLine.doctorNotesSummaryAr}")
            }
            sb.appendLine("   السعر الاسترشادي: $price")
        }
        if (state.totalEstimatedPriceEgp > 0.0) {
            sb.appendLine("────────────────────")
            sb.appendLine(
                String.format(
                    Locale.US,
                    "💰 إجمالي السعر التقريبي: %.1f ج.م",
                    state.totalEstimatedPriceEgp
                )
            )
        }
        state.prescriptionContext?.interactionAndSafetyAlertsAr?.takeIf { it.isNotEmpty() }?.let { alerts ->
            sb.appendLine("⚠️ تنبيهات صيدلانية:")
            alerts.forEach { sb.appendLine("- $it") }
        }
        sb.appendLine("\nتنبيه: هذه القراءة استرشادية بالذكاء الاصطناعي ويجب مراجعة الصيدلي أو الطبيب قبل الصرف.")
        return sb.toString().trim()
    }

    override fun onCleared() {
        super.onCleared()
        offlineOcr.close()
    }
}

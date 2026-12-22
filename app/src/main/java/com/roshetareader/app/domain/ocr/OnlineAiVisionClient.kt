package com.roshetareader.app.domain.ocr

import android.graphics.Bitmap
import android.util.Base64
import com.roshetareader.app.data.model.AiReadingMode
import com.roshetareader.app.data.model.DrugCandidate
import com.roshetareader.app.data.model.PrescriptionContextInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

data class AiExtractedItem(
    val lineNumber: Int,
    val rawTranscription: String,
    val primaryBrandGuess: String,
    val alternativeGuesses: List<String>,
    val activeIngredientGuess: String,
    val strength: String,
    val dosageForm: String,
    val releaseType: String,
    val doseAndFrequencyAr: String,
    val timingAndDurationAr: String,
    val visualConfidence: Double,
    val pharmacistReasoningAr: String
) {
    val combinedDoctorInstructionsAr: String
        get() = listOf(doseAndFrequencyAr.trim(), timingAndDurationAr.trim())
            .filter { it.isNotEmpty() && it != "غير محدد" }
            .joinToString(" • ")
}

data class AiPass1Response(
    val contextInfo: PrescriptionContextInfo,
    val items: List<AiExtractedItem>
)

data class AiLineCandidateBundle(
    val lineNumber: Int,
    val rawTranscription: String,
    val primaryGuess: String,
    val strength: String,
    val dosageForm: String,
    val candidates: List<DrugCandidate>
)

data class AiVerifiedLineDecision(
    val lineNumber: Int,
    val selectedProductId: Int,
    val verifiedConfidence: Double,
    val verificationNoteAr: String
)

data class AiPass2Response(
    val decisions: List<AiVerifiedLineDecision>,
    val clinicalSafetyAlertsAr: List<String>,
    val modelUsed: String
)

data class ApiKeyTestResult(
    val workingModel: String,
    val availableModelsCount: Int,
    val latencyMs: Long
)

/**
 * Primary Online Gemini Multimodal Vision Engine for decoding handwritten Egyptian prescriptions.
 *
 * Implements a Two-Pass Pharmacist-Grade Architecture:
 * - Pass 1: High-resolution (and optional dual contrast-enhanced) visual + clinical decomposition
 *   producing multi-hypothesis Egyptian brand candidates, concentrations, forms, and Arabic dosing.
 * - Pass 2: Database-grounded visual re-verification where Gemini re-examines the handwriting strokes
 *   against the actual Top-8 registered Egyptian drugs retrieved from the local 31,497-drug SQLite DB,
 *   plus cross-prescription clinical interaction & duplicate-ingredient checks.
 */
class OnlineAiVisionClient {

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"

        private val NON_TEXT_VISION_KEYWORDS = listOf(
            "tts", "embedding", "imagen", "lyria", "genie", "live", "transcribe",
            "robotics", "decision", "banana", "image", "audio", "aqa", "veo"
        )

        private val SYSTEM_INSTRUCTION_PASS_1 = """
            أنت كبير صيادلة إكلينيكيين في مصر بخبرة ٢٠ عاماً في قراءة وفك أصعب خطوط الأطباء اليدوية في الروشتات المصرية.
            مهمتك قراءة صورة الروشتة المرفقة بدقة فائقة واستخراج كل الأدوية الموصوفة فقط (تجاهل عناوين العيادة وأرقام الهواتف والإعلانات المطبوعة، لكن استفد من تخصص الطبيب المطبوع في أعلى الروشتة وعمر المريض لفهم السياق العلاجي).

            قواعد ذهبية لفك الخطوط الصعبة والمتشابكة في مصر:
            1. حدد تخصص الطبيب (باطنة، أطفال، عظام، أسنان، جلدية، نساء وتوليد، قلب، أنف وأذن، عيون، مخ وأعصاب، مسالك...) والتشخيص المتوقع لأن أدوية الروشتة الواحدة تكون مترابطة علاجياً.
            2. اعتمد دائماً الأسماء التجارية المسجلة والمتداولة في سوق الدواء المصري (هيئة الدواء المصرية EDA) وليس الأسماء الأمريكية أو الأوروبية غير الموجودة في مصر.
            3. انتبه لشكل الحروف البارزة في الخط السريع (البداية والنهاية، الحروف الصاعدة مثل b/d/f/h/k/l/t والهابطة مثل g/j/p/q/y/z، والنقاط والتركيز الملاصق للاسم مثل 1gm أو 500 أو 40 أو 125/5).
            4. هام جداً: لأي سطر فيه أدنى احتمال التباس في خط اليد، ضع أفضل قراءة في primary_egyptian_brand، وضع من 2 إلى 4 احتمالات مصرية بديلة قريبة جداً في الشكل الإملائي أو السياق التخصصي داخل alternative_guesses حتى يقوم محرك قاعدة البيانات المصرية (31,497 دواء) بمطابقتها جميعاً!
            5. استخرج الشكل الدوائي (tablets, capsules, syrup, suspension, drops, ampoule, vial, cream, ointment, gel, sachet, effervescent, mouthwash, spray, suppository...) ونوع الإطلاق الممتد إن وجد (SR, XR, ER, MR, CR, Retard).
            6. ترجم تعليمات الجرعة والتكرار والتوقيت والمدة المكتوبة تحت أو بجانب الدواء (مثل 1x2, 1x3, bid, tds, q12h, pc, ac, prn أو بالعربية) إلى لغة عربية واضحة ومفهومة للمريض والصيدلي، ولا تخترع جرعة غير مكتوبة (اكتب "غير موضح في الروشتة" إذا لم يكتب الطبيب الجرعة).
            7. أخرج النتيجة بصيغة JSON مطابقة تماماً للمخطط المطلوب بدون أي نص إضافي.
        """.trimIndent()

        private val SYSTEM_INSTRUCTION_PASS_2 = """
            أنت مدقق صيدلي إكلينيكي مصري خبير. أمامك صورة الروشتة الأصلية، ومعها قائمة المرشحين الفعليين المسجلين في قاعدة بيانات الأدوية المصرية (SQLite) لكل بند في الروشتة.
            مهمتك:
            1. أعد النظر بدقة حرفاً بحرف في شكل خط يد الطبيب في الصورة لكل سطر، وقارن رسم الحروف والتركيز والشكل الدوائي وتخصص الطبيب مع الأصناف المصرية الحقيقية المعروضة عليك (بأرقام product_id).
            2. اختر رقم product_id المطابق فعلياً لما كتبه الطبيب في الصورة. إذا لم يكن أي مرشح في القائمة يطابق الكلمة المكتوبة فعلياً في الصورة، ارجع 0 في selected_product_id ولا تجبر نفسك على اختيار دواء خاطئ.
            3. افحص الروشتة ككل لاكتشاف أي تنبيهات سلامة دوائية مهمة (تكرار نفس المادة الفعالة في دواءين، تداخل دوائي خطر، عدم مناسبة الشكل الدوائي لعمر المريض إن ظهر العمر، أو أدوية عالية الخطورة/جدول) واكتبها باختصار واضح بالعربية في clinical_safety_alerts_ar.
        """.trimIndent()
    }

    @Volatile
    private var cachedDiscoveredModels: Pair<String, List<String>>? = null

    fun sanitizeApiKey(rawKey: String): String =
        rawKey.replace(Regex("\\s+"), "").trim()

    /**
     * Tests the user's Gemini API key live, discovers available multimodal models,
     * and verifies a real generateContent round-trip.
     */
    suspend fun testApiKeyConnection(
        apiKey: String,
        readingMode: AiReadingMode = AiReadingMode.BALANCED,
        customModelId: String = ""
    ): Result<ApiKeyTestResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = sanitizeApiKey(apiKey)
            require(cleanKey.isNotBlank()) { "يرجى إدخال مفتاح Gemini API أولاً." }

            val start = System.currentTimeMillis()
            val discovered = discoverAvailableModels(cleanKey)
            val candidates = buildModelCandidateChain(readingMode, customModelId, discovered)

            val pingBody = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", "Respond with JSON: {\"ok\":true}"))
                        )
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("responseMimeType", "application/json")
                        put("maxOutputTokens", 32)
                    }
                )
            }

            val (_, usedModel) = executeWithModelFallback(cleanKey, candidates, pingBody, timeoutMs = 20_000)
            val elapsed = System.currentTimeMillis() - start
            ApiKeyTestResult(
                workingModel = usedModel,
                availableModelsCount = discovered.size.coerceAtLeast(1),
                latencyMs = elapsed
            )
        }
    }

    /**
     * Fetches the list of generateContent-capable Gemini vision/text models enabled for this API key.
     */
    suspend fun fetchAvailableVisionModels(apiKey: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanKey = sanitizeApiKey(apiKey)
                require(cleanKey.isNotBlank()) { "يرجى إدخال مفتاح Gemini API أولاً." }
                discoverAvailableModels(cleanKey, forceRefresh = true)
            }
        }

    /**
     * Pass 1: Extracts clinical context + multi-hypothesis prescription drug lines from the photo
     * (and optional high-contrast ink-enhanced companion image for faint/messy handwriting).
     */
    suspend fun extractPrescriptionPass1(
        originalBitmap: Bitmap,
        enhancedBitmap: Bitmap? = null,
        apiKey: String,
        readingMode: AiReadingMode = AiReadingMode.BALANCED,
        customModelId: String = "",
        userHintAr: String = ""
    ): Result<AiPass1Response> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = sanitizeApiKey(apiKey)
            require(cleanKey.isNotBlank()) {
                "يرجى إدخال مفتاح Gemini API لتشغيل قارئ الروشتات الذكي."
            }

            val discovered = runCatching { discoverAvailableModels(cleanKey) }.getOrDefault(emptyList())
            val modelChain = buildModelCandidateChain(readingMode, customModelId, discovered)

            val primaryBase64 = encodeBitmapJpegBase64(originalBitmap, quality = 92)
            val enhancedBase64 = enhancedBitmap?.let { encodeBitmapJpegBase64(it, quality = 88) }

            val hintSection = if (userHintAr.isNotBlank()) {
                "\nملاحظة إضافية من المستخدم/الصيدلي لمساعدتك في القراءة: ${userHintAr.trim()}\n"
            } else {
                ""
            }

            val dualImageNote = if (enhancedBase64 != null) {
                "مرفق لك صورتان لنفس الروشتة: الصورة الأولى هي الصورة الملونة الأصلية (لتمييز حبر القلم عن مطبوعات العيادة)، والصورة الثانية نسخة محسنة التباين لإبراز تفاصيل الحروف الباهتة والنقاط والأرقام. قارن الصورتين معاً لفك كل حرف بدقة."
            } else {
                "افحص الصورة المرفقة بأقصى دقة حرفاً بحرف وسطراً بسطر."
            }

            val userPrompt = """
                $dualImageNote
                $hintSection
                استخرج بيانات الروشتة وكل الأدوية المكتوبة بخط اليد أو المطبوعة كأدوية موصوفة للمريض، وأعد النتيجة بصيغة JSON مطابقة للمخطط التالي تماماً:
                {
                  "doctor_specialty_ar": "تخصص الطبيب من عنوان الروشتة أو سياق الأدوية (مثل: باطنة وجهاز هضمي، عظام، أطفال، أسنان، جلدية...)",
                  "doctor_or_clinic_name": "اسم الطبيب أو العيادة إن وجد أو نص فارغ",
                  "patient_info_ar": "اسم/عمر/وزن المريض إن وجد (مهم لتمييز شراب الأطفال عن أقراص الكبار) أو نص فارغ",
                  "inferred_condition_ar": "ملخص قصير للحالة المتوقعة من مجموعة الأدوية (مثلاً: عدوى بكتيرية ومسكن ومضمضة لالتهاب الأسنان)",
                  "image_quality_notes_ar": "ملاحظة موجزة عن وضوح الصورة أو إن كان هناك جزء مقطوع/غير واضح",
                  "interaction_and_safety_alerts_ar": ["أي تنبيه صيدلي مبدئي مهم على الروشتة"],
                  "items": [
                    {
                      "line_number": 1,
                      "raw_transcription": "النص الحرفي كما يظهر في السطر مثل R/ Hibiotic 1gm tab 1x2",
                      "primary_egyptian_brand": "أدق اسم تجاري للدواء في السوق المصري بدون الجرعة (مثل Hibiotic)",
                      "alternative_guesses": ["Augmentin", "Megamox", "Curam"],
                      "active_ingredient_guess": "المادة الفعالة المتوقعة بالإنجليزية إن عُرفت مثل amoxicillin + clavulanic acid",
                      "strength": "التركيز المكتوب فقط مثل 1 gm أو 500 mg أو 125 mg/5ml أو نص فارغ",
                      "dosage_form": "الشكل الدوائي بالإنجليزية مثل tablets أو syrup أو suspension أو ampoule أو cream أو drops أو نص فارغ",
                      "release_type": "SR أو XR أو ER أو MR أو Retard إن وجد وإلا نص فارغ",
                      "dose_and_frequency_ar": "شرح الجرعة والتكرار بالعربية مثل: قرص واحد كل 12 ساعة (مرتين يومياً)",
                      "timing_and_duration_ar": "التوقيت والمدة بالعربية مثل: بعد الأكل لمدة 7 أيام (أو غير محدد)",
                      "visual_confidence": 0.92,
                      "pharmacist_reasoning_ar": "تفسير صيدلي مختصر لسبب قراءة الخط بهذا الاسم (حروف البداية والنهاية + التركيز + التخصص)"
                    }
                  ]
                }
            """.trimIndent()

            val parts = JSONArray().apply {
                put(JSONObject().put("text", userPrompt))
                put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject().apply {
                            put("mime_type", "image/jpeg")
                            put("data", primaryBase64)
                        }
                    )
                )
                if (enhancedBase64 != null) {
                    put(
                        JSONObject().put(
                            "inline_data",
                            JSONObject().apply {
                                put("mime_type", "image/jpeg")
                                put("data", enhancedBase64)
                            }
                        )
                    )
                }
            }

            val requestBody = JSONObject().apply {
                put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", SYSTEM_INSTRUCTION_PASS_1))
                    )
                )
                put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("responseMimeType", "application/json")
                        put("temperature", 0.15)
                        put("responseSchema", buildPass1Schema())
                    }
                )
            }

            val (rawResponse, usedModel) = executeWithModelFallback(
                apiKey = cleanKey,
                models = modelChain,
                body = requestBody,
                timeoutMs = 55_000
            )
            val jsonText = extractResponseTextFromGeminiPayload(rawResponse)
            parsePass1Json(jsonText, usedModel)
        }
    }

    /**
     * Pass 2: Database-Grounded Visual Re-Verification & Cross-Prescription Safety Check.
     * Re-examines the prescription photo alongside actual SQLite candidates from the 31,497-drug Egyptian DB.
     */
    suspend fun verifyWithDatabaseCandidatesPass2(
        originalBitmap: Bitmap,
        apiKey: String,
        contextInfo: PrescriptionContextInfo,
        lineBundles: List<AiLineCandidateBundle>,
        readingMode: AiReadingMode = AiReadingMode.BALANCED,
        customModelId: String = ""
    ): Result<AiPass2Response> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = sanitizeApiKey(apiKey)
            require(cleanKey.isNotBlank()) { "مفتاح Gemini API غير متوفر." }
            if (lineBundles.isEmpty()) {
                return@runCatching AiPass2Response(emptyList(), emptyList(), contextInfo.modelUsed)
            }

            val discovered = runCatching { discoverAvailableModels(cleanKey) }.getOrDefault(emptyList())
            val modelChain = buildModelCandidateChain(readingMode, customModelId, discovered)
            val imageBase64 = encodeBitmapJpegBase64(originalBitmap, quality = 90)

            val linesJsonForPrompt = JSONArray()
            for (bundle in lineBundles) {
                val candArr = JSONArray()
                bundle.candidates.take(8).forEach { cand ->
                    val p = cand.product
                    candArr.put(
                        JSONObject().apply {
                            put("product_id", p.productId)
                            put("trade_name_en", p.tradeNameEn)
                            put("trade_name_ar", p.tradeNameAr)
                            put("strength_text", p.strengthText)
                            put("dosage_form_en", p.dosageFormEn)
                            put("active_ingredients", p.activeIngredients)
                            put("drug_class", p.drugClass)
                            put("local_match_score", (cand.finalScore * 100).toInt())
                        }
                    )
                }
                linesJsonForPrompt.put(
                    JSONObject().apply {
                        put("line_number", bundle.lineNumber)
                        put("raw_transcription", bundle.rawTranscription)
                        put("initial_guess", bundle.primaryGuess)
                        put("written_strength", bundle.strength)
                        put("written_form", bundle.dosageForm)
                        put("egyptian_db_candidates", candArr)
                    }
                )
            }

            val verifyPrompt = """
                سياق الروشتة المكتشف:
                - التخصص: ${contextInfo.doctorSpecialtyAr.ifBlank { "غير محدد" }}
                - بيانات المريض: ${contextInfo.patientInfoAr.ifBlank { "غير محددة" }}
                - السياق العلاجي: ${contextInfo.inferredConditionAr.ifBlank { "غير محدد" }}

                فيما يلي بنود الروشتة مع المرشحين الفعليين من قاعدة بيانات الأدوية المصرية:
                ${linesJsonForPrompt.toString(2)}

                قارن كل بند بصورة خط اليد المرفقة واختر product_id الأدق لكل سطر (أو 0 إن لم يطابق أي مرشح الكلمة المكتوبة فعلياً)، وأضف أي تنبيهات تداخلات دوائية أو تكرار مادة فعالة بين أدوية الروشتة في clinical_safety_alerts_ar.
            """.trimIndent()

            val parts = JSONArray().apply {
                put(JSONObject().put("text", verifyPrompt))
                put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject().apply {
                            put("mime_type", "image/jpeg")
                            put("data", imageBase64)
                        }
                    )
                )
            }

            val requestBody = JSONObject().apply {
                put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", SYSTEM_INSTRUCTION_PASS_2))
                    )
                )
                put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("responseMimeType", "application/json")
                        put("temperature", 0.1)
                        put("responseSchema", buildPass2Schema())
                    }
                )
            }

            val (rawResponse, usedModel) = executeWithModelFallback(
                apiKey = cleanKey,
                models = modelChain,
                body = requestBody,
                timeoutMs = 45_000
            )
            val jsonText = extractResponseTextFromGeminiPayload(rawResponse)
            parsePass2Json(jsonText, usedModel)
        }
    }

    private fun discoverAvailableModels(apiKey: String, forceRefresh: Boolean = false): List<String> {
        val cached = cachedDiscoveredModels
        if (!forceRefresh && cached != null && cached.first == apiKey && cached.second.isNotEmpty()) {
            return cached.second
        }

        val url = URL("$BASE_URL/models?pageSize=100")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("x-goog-api-key", apiKey)
            setRequestProperty("Accept", "application/json")
        }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (code !in 200..299) {
            throw mapHttpError(code, text, "models")
        }

        val root = JSONObject(text)
        val modelsArr = root.optJSONArray("models") ?: JSONArray()
        val result = mutableListOf<String>()
        for (i in 0 until modelsArr.length()) {
            val m = modelsArr.getJSONObject(i)
            val rawName = m.optString("name", "").removePrefix("models/").trim()
            if (!rawName.startsWith("gemini", ignoreCase = true)) continue
            val lower = rawName.lowercase()
            if (NON_TEXT_VISION_KEYWORDS.any { lower.contains(it) }) continue

            val methods = m.optJSONArray("supportedGenerationMethods") ?: JSONArray()
            var supportsGenerate = false
            for (j in 0 until methods.length()) {
                if (methods.optString(j) == "generateContent") {
                    supportsGenerate = true
                    break
                }
            }
            if (supportsGenerate) {
                result.add(rawName)
            }
        }
        val distinct = result.distinct()
        if (distinct.isNotEmpty()) {
            cachedDiscoveredModels = apiKey to distinct
        }
        return distinct
    }

    internal fun buildModelCandidateChain(
        readingMode: AiReadingMode,
        customModelId: String,
        discoveredModels: List<String>
    ): List<String> {
        val ordered = LinkedHashSet<String>()
        if (readingMode == AiReadingMode.CUSTOM && customModelId.isNotBlank()) {
            ordered.add(customModelId.trim().removePrefix("models/"))
        }

        val discoveredSet = discoveredModels.map { it.lowercase() }.toSet()
        // First add preferred models that are confirmed available (or all preferred if discovery didn't run)
        for (pref in readingMode.preferredModels) {
            if (discoveredSet.isEmpty() || pref.lowercase() in discoveredSet) {
                ordered.add(pref)
            }
        }
        // Add any remaining discovered modern Gemini models (preferring 4 / helium / 3.8 / 3.6 / 3.5)
        val rankedDiscovered = discoveredModels.sortedByDescending { modelPriorityScore(it, readingMode) }
        for (d in rankedDiscovered) {
            ordered.add(d)
        }
        // Final safety net in case list endpoint was restricted
        readingMode.preferredModels.forEach { ordered.add(it) }
        return ordered.toList()
    }

    private fun modelPriorityScore(modelId: String, mode: AiReadingMode): Int {
        val m = modelId.lowercase()
        return when (mode) {
            AiReadingMode.ULTRA_DEEP -> when {
                m.contains("gemini-4-neon") -> 100
                m.contains("gemini-4-carbon") -> 98
                m.contains("gemini-helium") -> 95
                m.contains("gemini-3.8-flash") -> 90
                m.contains("gemini-3.6-flash") -> 85
                m.contains("gemini-3.5-flash") -> 80
                else -> 50
            }
            AiReadingMode.FAST -> when {
                m.contains("3.5-flash-lite") -> 100
                m.contains("3.6-flash") -> 92
                m.contains("gemini-helium") -> 90
                m.contains("flash-lite") -> 85
                else -> 50
            }
            else -> when {
                m.contains("gemini-helium") -> 100
                m.contains("gemini-3.8-flash") -> 96
                m.contains("gemini-4-neon") -> 93
                m.contains("gemini-3.6-flash") -> 90
                m.contains("gemini-3.5-flash-lite") -> 86
                else -> 50
            }
        }
    }

    private fun executeWithModelFallback(
        apiKey: String,
        models: List<String>,
        body: JSONObject,
        timeoutMs: Int
    ): Pair<String, String> {
        var lastError: Throwable? = null
        val payloadBytes = body.toString().toByteArray(Charsets.UTF_8)

        for ((index, model) in models.withIndex()) {
            try {
                val endpoint = "$BASE_URL/models/$model:generateContent"
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20_000
                    readTimeout = timeoutMs
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("x-goog-api-key", apiKey)
                }

                conn.outputStream.use { it.write(payloadBytes) }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

                if (code in 200..299) {
                    return responseText to model
                }

                // Stop immediately if the API key itself is invalid
                if (isFatalApiKeyError(code, responseText)) {
                    throw mapHttpError(code, responseText, model)
                }

                // If schema rejected by an older/preview model on 400, retry once without responseSchema on same model
                if (code == 400 && body.optJSONObject("generationConfig")?.has("responseSchema") == true) {
                    val fallbackBody = JSONObject(body.toString()).apply {
                        optJSONObject("generationConfig")?.remove("responseSchema")
                    }
                    val retryResult = runCatching {
                        postSingleRequest(apiKey, model, fallbackBody.toString().toByteArray(Charsets.UTF_8), timeoutMs)
                    }.getOrNull()
                    if (retryResult != null) {
                        return retryResult to model
                    }
                }

                lastError = mapHttpError(code, responseText, model)
                // Continue loop to try next fallback model on 404, 429, 500, 503, or model access restriction
                if (index == models.lastIndex) {
                    throw lastError
                }
            } catch (e: UnknownHostException) {
                throw IllegalStateException("لا يوجد اتصال بالإنترنت حالياً. تأكد من تشغيل الواي فاي أو بيانات الهاتف لإتمام القراءة عبر Gemini.")
            } catch (e: SocketTimeoutException) {
                lastError = IllegalStateException("استغرقت الاستجابة وقتاً أطول من المعتاد بسبب ضعف الشبكة. حاول مرة أخرى.")
                if (index == models.lastIndex) throw lastError
            }
        }
        throw (lastError ?: IllegalStateException("تعذر الاتصال بخدمة Gemini AI."))
    }

    private fun postSingleRequest(
        apiKey: String,
        model: String,
        payloadBytes: ByteArray,
        timeoutMs: Int
    ): String {
        val endpoint = "$BASE_URL/models/$model:generateContent"
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = timeoutMs
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        conn.outputStream.use { it.write(payloadBytes) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (code !in 200..299) throw mapHttpError(code, responseText, model)
        return responseText
    }

    private fun isFatalApiKeyError(code: Int, errorBody: String): Boolean {
        val lower = errorBody.lowercase()
        return code == 401 ||
            lower.contains("api_key_invalid") ||
            lower.contains("api key not valid") ||
            lower.contains("api key expired")
    }

    private fun mapHttpError(code: Int, errorBody: String, model: String): IllegalStateException {
        val apiMessage = runCatching {
            JSONObject(errorBody).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("")
        val lower = (errorBody + " " + apiMessage).lowercase()

        val messageAr = when {
            lower.contains("api_key_invalid") || lower.contains("api key not valid") || code == 401 ->
                "مفتاح Gemini API غير صحيح أو منتهي الصلاحية. افتح الإعدادات وتأكد من نسخ المفتاح كاملاً من Google AI Studio."
            code == 429 || lower.contains("quota") || lower.contains("resource_exhausted") ->
                "تم استنفاد الحد المجاني المؤقت لطلبات Gemini API (HTTP 429). انتظر دقيقة واحدة أو اختر وضع السرعة الفائقة من الإعدادات."
            code == 403 ->
                "تم رفض الوصول (HTTP 403). تأكد من تفعيل Gemini API على مفتاحك في Google AI Studio."
            code == 404 ->
                "الموديل المطلوب ($model) غير متاح لهذا المفتاح حالياً."
            code in 500..599 ->
                "خوادم Gemini مشغولة مؤقتاً (HTTP $code). يرجى المحاولة بعد ثوانٍ."
            else ->
                "تعذر إتمام طلب الذكاء الاصطناعي (HTTP $code)${if (apiMessage.isNotBlank()) ": $apiMessage" else ""}"
        }
        return IllegalStateException(messageAr)
    }

    private fun encodeBitmapJpegBase64(bitmap: Bitmap, quality: Int): String {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    /**
     * Safely extracts the model's final JSON text from a Gemini generateContent payload,
     * skipping any `thought: true` reasoning parts emitted by thinking models.
     */
    internal fun extractResponseTextFromGeminiPayload(responsePayload: String): String {
        val root = JSONObject(responsePayload)
        val candidates = root.optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) {
            val blockReason = root.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
            throw IllegalStateException(
                if (blockReason.isNotBlank()) "تعذر تحليل الصورة بسبب فلتر الحماية ($blockReason). التقط صورة أوضح للروشتة فقط."
                else "لم يُرجع الذكاء الاصطناعي أي نتائج لهذه الصورة. حاول التقاط صورة أقرب وأوضح."
            )
        }

        val content = candidates.getJSONObject(0).optJSONObject("content")
            ?: throw IllegalStateException("استجابة فارغة من نموذج الذكاء الاصطناعي.")
        val parts = content.optJSONArray("parts")
            ?: throw IllegalStateException("لم يتم العثور على محتوى نصي في استجابة الذكاء الاصطناعي.")

        // Prefer non-thought text parts (iterate backwards so the final answer part wins)
        var fallbackText = ""
        for (i in parts.length() - 1 downTo 0) {
            val part = parts.getJSONObject(i)
            val isThought = part.optBoolean("thought", false)
            val txt = part.optString("text", "").trim()
            if (txt.isNotEmpty()) {
                if (!isThought) {
                    return cleanJsonEnvelope(txt)
                }
                if (fallbackText.isEmpty()) {
                    fallbackText = txt
                }
            }
        }
        if (fallbackText.isNotEmpty()) {
            return cleanJsonEnvelope(fallbackText)
        }
        throw IllegalStateException("لم يتمكن النموذج من استخراج نص واضح من الصورة.")
    }

    internal fun cleanJsonEnvelope(raw: String): String {
        var cleaned = raw.trim()
        if (cleaned.startsWith("```")) {
            cleaned = cleaned
                .removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        }
        val firstBrace = cleaned.indexOf('{')
        val firstBracket = cleaned.indexOf('[')
        return when {
            firstBrace >= 0 && (firstBracket < 0 || firstBrace < firstBracket) -> {
                val lastBrace = cleaned.lastIndexOf('}')
                if (lastBrace > firstBrace) cleaned.substring(firstBrace, lastBrace + 1) else cleaned
            }
            firstBracket >= 0 -> {
                val lastBracket = cleaned.lastIndexOf(']')
                if (lastBracket > firstBracket) cleaned.substring(firstBracket, lastBracket + 1) else cleaned
            }
            else -> cleaned
        }
    }

    internal fun parsePass1Json(jsonText: String, usedModel: String): AiPass1Response {
        val trimmed = cleanJsonEnvelope(jsonText)
        // Support both structured root object and legacy root array
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            return AiPass1Response(
                contextInfo = PrescriptionContextInfo(modelUsed = usedModel),
                items = parseItemsArray(arr)
            )
        }

        val obj = JSONObject(trimmed)
        val alerts = jsonStringList(obj.optJSONArray("interaction_and_safety_alerts_ar"))
        val contextInfo = PrescriptionContextInfo(
            doctorSpecialtyAr = obj.optString("doctor_specialty_ar", "").trim(),
            doctorOrClinicName = obj.optString("doctor_or_clinic_name", "").trim(),
            patientInfoAr = obj.optString("patient_info_ar", "").trim(),
            inferredConditionAr = obj.optString("inferred_condition_ar", "").trim(),
            interactionAndSafetyAlertsAr = alerts,
            imageQualityAssessmentAr = obj.optString("image_quality_notes_ar", "").trim(),
            modelUsed = usedModel
        )
        val itemsArr = obj.optJSONArray("items") ?: JSONArray()
        return AiPass1Response(
            contextInfo = contextInfo,
            items = parseItemsArray(itemsArr)
        )
    }

    private fun parseItemsArray(arr: JSONArray): List<AiExtractedItem> {
        val items = mutableListOf<AiExtractedItem>()
        for (i in 0 until arr.length()) {
            val itemObj = arr.optJSONObject(i) ?: continue
            val primaryBrand = itemObj.optString("primary_egyptian_brand", "")
                .ifBlank { itemObj.optString("drug_query", "") }
                .trim()
            val rawTrans = itemObj.optString("raw_transcription", "")
                .ifBlank { primaryBrand }
                .trim()
            val alternatives = jsonStringList(itemObj.optJSONArray("alternative_guesses"))
                .filterNot { it.equals(primaryBrand, ignoreCase = true) }
                .distinct()

            val doseFreq = itemObj.optString("dose_and_frequency_ar", "")
                .ifBlank { itemObj.optString("doctor_instructions_ar", "") }
                .trim()

            if (primaryBrand.isBlank() && rawTrans.isBlank() && alternatives.isEmpty()) continue

            items.add(
                AiExtractedItem(
                    lineNumber = itemObj.optInt("line_number", i + 1),
                    rawTranscription = rawTrans,
                    primaryBrandGuess = primaryBrand.ifBlank { alternatives.firstOrNull().orEmpty() },
                    alternativeGuesses = alternatives,
                    activeIngredientGuess = itemObj.optString("active_ingredient_guess", "").trim(),
                    strength = itemObj.optString("strength", "").trim(),
                    dosageForm = itemObj.optString("dosage_form", "").trim(),
                    releaseType = itemObj.optString("release_type", "").trim(),
                    doseAndFrequencyAr = doseFreq,
                    timingAndDurationAr = itemObj.optString("timing_and_duration_ar", "").trim(),
                    visualConfidence = itemObj.optDouble("visual_confidence", 0.80).coerceIn(0.0, 1.0),
                    pharmacistReasoningAr = itemObj.optString("pharmacist_reasoning_ar", "").trim()
                )
            )
        }
        return items
    }

    internal fun parsePass2Json(jsonText: String, usedModel: String): AiPass2Response {
        val obj = JSONObject(cleanJsonEnvelope(jsonText))
        val decisionsArr = obj.optJSONArray("verified_items") ?: JSONArray()
        val decisions = mutableListOf<AiVerifiedLineDecision>()
        for (i in 0 until decisionsArr.length()) {
            val d = decisionsArr.optJSONObject(i) ?: continue
            decisions.add(
                AiVerifiedLineDecision(
                    lineNumber = d.optInt("line_number", i + 1),
                    selectedProductId = d.optInt("selected_product_id", 0),
                    verifiedConfidence = d.optDouble("verified_confidence", 0.85).coerceIn(0.0, 1.0),
                    verificationNoteAr = d.optString("verification_note_ar", "").trim()
                )
            )
        }
        val safetyAlerts = jsonStringList(obj.optJSONArray("clinical_safety_alerts_ar"))
        return AiPass2Response(
            decisions = decisions,
            clinicalSafetyAlertsAr = safetyAlerts,
            modelUsed = usedModel
        )
    }

    private fun jsonStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) list.add(s)
        }
        return list
    }

    private fun buildPass1Schema(): JSONObject {
        fun strProp(desc: String = "") = JSONObject().apply {
            put("type", "STRING")
            if (desc.isNotEmpty()) put("description", desc)
        }
        val itemProps = JSONObject().apply {
            put("line_number", JSONObject().put("type", "INTEGER"))
            put("raw_transcription", strProp())
            put("primary_egyptian_brand", strProp())
            put("alternative_guesses", JSONObject().apply {
                put("type", "ARRAY")
                put("items", JSONObject().put("type", "STRING"))
            })
            put("active_ingredient_guess", strProp())
            put("strength", strProp())
            put("dosage_form", strProp())
            put("release_type", strProp())
            put("dose_and_frequency_ar", strProp())
            put("timing_and_duration_ar", strProp())
            put("visual_confidence", JSONObject().put("type", "NUMBER"))
            put("pharmacist_reasoning_ar", strProp())
        }
        val itemSchema = JSONObject().apply {
            put("type", "OBJECT")
            put("properties", itemProps)
            put(
                "required",
                JSONArray(
                    listOf(
                        "line_number",
                        "raw_transcription",
                        "primary_egyptian_brand",
                        "alternative_guesses",
                        "strength",
                        "dosage_form",
                        "dose_and_frequency_ar",
                        "visual_confidence",
                        "pharmacist_reasoning_ar"
                    )
                )
            )
        }
        return JSONObject().apply {
            put("type", "OBJECT")
            put(
                "properties",
                JSONObject().apply {
                    put("doctor_specialty_ar", strProp())
                    put("doctor_or_clinic_name", strProp())
                    put("patient_info_ar", strProp())
                    put("inferred_condition_ar", strProp())
                    put("image_quality_notes_ar", strProp())
                    put("interaction_and_safety_alerts_ar", JSONObject().apply {
                        put("type", "ARRAY")
                        put("items", JSONObject().put("type", "STRING"))
                    })
                    put("items", JSONObject().apply {
                        put("type", "ARRAY")
                        put("items", itemSchema)
                    })
                }
            )
            put(
                "required",
                JSONArray(
                    listOf(
                        "doctor_specialty_ar",
                        "inferred_condition_ar",
                        "interaction_and_safety_alerts_ar",
                        "items"
                    )
                )
            )
        }
    }

    private fun buildPass2Schema(): JSONObject {
        val verifiedItemSchema = JSONObject().apply {
            put("type", "OBJECT")
            put(
                "properties",
                JSONObject().apply {
                    put("line_number", JSONObject().put("type", "INTEGER"))
                    put("selected_product_id", JSONObject().put("type", "INTEGER"))
                    put("verified_confidence", JSONObject().put("type", "NUMBER"))
                    put("verification_note_ar", JSONObject().put("type", "STRING"))
                }
            )
            put(
                "required",
                JSONArray(listOf("line_number", "selected_product_id", "verified_confidence", "verification_note_ar"))
            )
        }
        return JSONObject().apply {
            put("type", "OBJECT")
            put(
                "properties",
                JSONObject().apply {
                    put("verified_items", JSONObject().apply {
                        put("type", "ARRAY")
                        put("items", verifiedItemSchema)
                    })
                    put("clinical_safety_alerts_ar", JSONObject().apply {
                        put("type", "ARRAY")
                        put("items", JSONObject().put("type", "STRING"))
                    })
                }
            )
            put("required", JSONArray(listOf("verified_items", "clinical_safety_alerts_ar")))
        }
    }
}

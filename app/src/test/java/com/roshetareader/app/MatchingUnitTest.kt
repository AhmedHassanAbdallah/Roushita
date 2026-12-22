package com.roshetareader.app

import com.roshetareader.app.data.db.DrugDataSource
import com.roshetareader.app.data.model.AiReadingMode
import com.roshetareader.app.data.model.DrugProduct
import com.roshetareader.app.data.model.LexiconEntry
import com.roshetareader.app.domain.matching.FuzzyMetrics
import com.roshetareader.app.domain.matching.PrescriptionMatcher
import com.roshetareader.app.domain.matching.TextNormalizer
import com.roshetareader.app.domain.ocr.AiExtractedItem
import com.roshetareader.app.domain.ocr.AiPass2Response
import com.roshetareader.app.domain.ocr.AiVerifiedLineDecision
import com.roshetareader.app.domain.ocr.OnlineAiVisionClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet

class MatchingUnitTest {

    @Test
    fun testArabicDigitsAttachedUnitsAndNormalization() {
        assertEquals("500 mg", TextNormalizer.strictKey("٥٠٠ مجم").replace("مجم", "mg"))
        assertEquals("1x2", TextNormalizer.strictKey("١×٢"))
        assertEquals("1/2", TextNormalizer.strictKey("½"))
        assertEquals("doliprane 1000", TextNormalizer.strictKey("Doliprane1000"))
        assertEquals("concor 5", TextNormalizer.strictKey("Concor5"))
    }

    @Test
    fun testConsonantSkeletonAndPhoneticKeys() {
        assertEquals("agmntn", TextNormalizer.consonantSkeletonEn("Augmentin"))
        assertEquals("frccn", TextNormalizer.consonantSkeletonEn("Farcocin"))
        assertEquals("farkokin", TextNormalizer.ocrPhoneticEn("Farcocin"))
        assertEquals("kefotaksime eva farma", TextNormalizer.ocrPhoneticEn("cefotaxime - eva pharma"))
        assertTrue(TextNormalizer.arabicToLatinPhonetic("كونكور").contains("konkor"))
    }

    @Test
    fun testRxPrefixStripping() {
        assertEquals("Hexitol", TextNormalizer.stripRxPrefix("B- Hexitol"))
        assertEquals("Ceporex 1 gm", TextNormalizer.stripRxPrefix("R/ Ceporex 1 gm"))
        assertEquals("Doliprane 1000", TextNormalizer.stripRxPrefix("1- Doliprane 1000"))
        assertEquals("Hibiotic 1gm", TextNormalizer.stripRxPrefix("℞ 2) Hibiotic 1gm"))
    }

    @Test
    fun testCursiveLigatureAndOcrConfusionScoring() {
        val dolipScore = FuzzyMetrics.combinedNameScore("dolip", "doliprane")
        assertTrue("Expected high score for Dolip -> Doliprane, got $dolipScore", dolipScore >= 0.90)

        val ceporexScore = FuzzyMetrics.combinedNameScore("ceprex", "ceporex")
        assertTrue("Expected high score for Ceprex -> Ceporex, got $ceporexScore", ceporexScore >= 0.85)

        val phoneticScore = FuzzyMetrics.combinedNameScore("farkokin", "farcocin")
        assertTrue("Expected high phonetic score for Farkokin -> Farcocin, got $phoneticScore", phoneticScore >= 0.90)
    }

    @Test
    fun testGeminiThinkingPayloadSkipsThoughtBlocksAndParsesSchema() {
        val client = OnlineAiVisionClient()
        val samplePayload = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      {
                        "thought": true,
                        "text": "The doctor wrote R/ Hibi... 1gm in a dental prescription..."
                      },
                      {
                        "text": "```json\n{\n  \"doctor_specialty_ar\": \"طب وجراحة الأسنان\",\n  \"inferred_condition_ar\": \"التهاب لثة وعدوى بكتيرية بالأسنان\",\n  \"interaction_and_safety_alerts_ar\": [\"يؤخذ المضاد الحيوي بانتظام\"],\n  \"items\": [\n    {\n      \"line_number\": 1,\n      \"raw_transcription\": \"R/ Hibiotic 1gm tab 1x2\",\n      \"primary_egyptian_brand\": \"Hibiotic\",\n      \"alternative_guesses\": [\"Augmentin\", \"Megamox\"],\n      \"active_ingredient_guess\": \"amoxicillin + clavulanic acid\",\n      \"strength\": \"1 gm\",\n      \"dosage_form\": \"tablets\",\n      \"release_type\": \"\",\n      \"dose_and_frequency_ar\": \"قرص كل 12 ساعة\",\n      \"timing_and_duration_ar\": \"بعد الأكل لمدة 7 أيام\",\n      \"visual_confidence\": 0.93,\n      \"pharmacist_reasoning_ar\": \"يبدأ بـ H وينتهي بـ tic بتركيز 1 جم في روشتة أسنان\"\n    }\n  ]\n}\n```"
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val extractedJson = client.extractResponseTextFromGeminiPayload(samplePayload)
        assertFalse(extractedJson.contains("The doctor wrote"))
        val parsed = client.parsePass1Json(extractedJson, "gemini-helium")
        assertEquals("طب وجراحة الأسنان", parsed.contextInfo.doctorSpecialtyAr)
        assertEquals("gemini-helium", parsed.contextInfo.modelUsed)
        assertEquals(1, parsed.items.size)
        assertEquals("Hibiotic", parsed.items[0].primaryBrandGuess)
        assertEquals(listOf("Augmentin", "Megamox"), parsed.items[0].alternativeGuesses)
        assertEquals("قرص كل 12 ساعة • بعد الأكل لمدة 7 أيام", parsed.items[0].combinedDoctorInstructionsAr)

        val chain = client.buildModelCandidateChain(
            AiReadingMode.ULTRA_DEEP,
            "",
            listOf("gemini-3.8-flash", "gemini-4-neon", "gemini-helium")
        )
        assertEquals("gemini-4-neon", chain.first())
    }

    @Test
    fun testRealSqliteEgyptianDatabaseMultiHypothesisAndSafetyPipeline() {
        val dbFile = sequenceOf(
            File("src/main/assets/databases/egyptian_prescription_drugs.sqlite"),
            File("app/src/main/assets/databases/egyptian_prescription_drugs.sqlite")
        ).firstOrNull { it.exists() }
        assumeTrue("Bundled SQLite database exists", dbFile != null)

        JdbcSqliteDrugDataSource(dbFile!!).use { jdbcSource ->
            val matcher = PrescriptionMatcher(jdbcSource)

            // 1. Noisy cursive scribble where primary guess is corrupted ("Agmntn") + alternative ("Augmentin")
            val noisyAugmentin = AiExtractedItem(
                lineNumber = 1,
                rawTranscription = "R/ Agmntn 1gm tab 1x2",
                primaryBrandGuess = "Agmntn",
                alternativeGuesses = listOf("Augmentin", "Hibiotic"),
                activeIngredientGuess = "amoxicillin",
                strength = "1 gm",
                dosageForm = "tablets",
                releaseType = "",
                doseAndFrequencyAr = "قرص كل 12 ساعة",
                timingAndDurationAr = "بعد الأكل",
                visualConfidence = 0.78,
                pharmacistReasoningAr = "حروف صاعدة متوافقة مع أوجمنتين 1 جم"
            )
            val res1 = matcher.matchAiExtractedItem(noisyAugmentin)
            assertNotNull("Expected match for noisy Augmentin scribble", res1.bestMatch)
            assertTrue(
                "Expected Augmentin in top match, got ${res1.bestMatch?.product?.tradeNameEn}",
                res1.bestMatch!!.product.tradeNameEn.lowercase().contains("augmentin")
            )

            // 2. Phonetic misspelling ("Farkokin cream") -> Farcocin cream via ocr_phonetic_brand_en index!
            val phoneticFarcocin = matcher.matchLine("Farkokin cream", fromOnlineAi = true)
            assertNotNull("Expected phonetic match for Farkokin -> Farcocin", phoneticFarcocin.bestMatch)
            assertTrue(
                "Expected Farcocin, got ${phoneticFarcocin.bestMatch?.product?.tradeNameEn}",
                phoneticFarcocin.bestMatch!!.product.tradeNameEn.lowercase().contains("farcocin")
            )

            // 3. Pass-2 Verification promotes selected candidate & marks aiVerified = true
            if (res1.candidates.size >= 2) {
                val secondCandidateId = res1.candidates[1].product.productId
                val verified = matcher.applyPass2Verification(
                    listOf(res1),
                    AiPass2Response(
                        decisions = listOf(
                            AiVerifiedLineDecision(
                                lineNumber = 1,
                                selectedProductId = secondCandidateId,
                                verifiedConfidence = 0.96,
                                verificationNoteAr = "تطابق بصري مؤكد مع التركيز والشكل"
                            )
                        ),
                        clinicalSafetyAlertsAr = emptyList(),
                        modelUsed = "gemini-4-neon"
                    )
                )
                assertEquals(secondCandidateId, verified[0].bestMatch?.product?.productId)
                assertTrue(verified[0].bestMatch?.aiVerified == true)
            }

            // 4. Duplicate active ingredient detection across two Paracetamol brands
            val panadol = matcher.matchLine("Panadol 500 mg tab", fromOnlineAi = true)
            val cetal = matcher.matchLine("Cetal 500 mg tab", fromOnlineAi = true)
            val alerts = matcher.detectLocalPrescriptionSafetyAlerts(listOf(panadol, cetal))
            assertTrue(
                "Expected duplicate paracetamol active ingredient alert, got $alerts",
                alerts.any { it.contains("تكرار مادة فعالة") }
            )
        }
    }

    private class JdbcSqliteDrugDataSource(dbFile: File) : DrugDataSource, AutoCloseable {
        private val conn: Connection = DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}")
        private var cachedLexicon: List<LexiconEntry>? = null

        override fun getAllLexiconEntries(): List<LexiconEntry> {
            cachedLexicon?.let { return it }
            val list = mutableListOf<LexiconEntry>()
            conn.prepareStatement(
                """
                SELECT token, normalized_token, language, category,
                       meaning_ar, meaning_en, examples, ambiguity_warning, confidence
                FROM prescription_lexicon
                ORDER BY LENGTH(normalized_token) DESC
                """.trimIndent()
            ).use { ps ->
                ps.executeQuery().use { rs ->
                    while (rs.next()) {
                        list.add(
                            LexiconEntry(
                                token = rs.str(1),
                                normalizedToken = rs.str(2),
                                language = rs.str(3),
                                category = rs.str(4),
                                meaningAr = rs.str(5),
                                meaningEn = rs.str(6),
                                examples = rs.str(7),
                                ambiguityWarning = rs.str(8),
                                confidence = rs.str(9)
                            )
                        )
                    }
                }
            }
            cachedLexicon = list
            return list
        }

        override fun getProductById(productId: Int): DrugProduct? {
            conn.prepareStatement("SELECT * FROM products WHERE product_id = ? LIMIT 1").use { ps ->
                ps.setInt(1, productId)
                ps.executeQuery().use { rs ->
                    return if (rs.next()) rsToProduct(rs) else null
                }
            }
        }

        override fun retrieveCandidateProducts(
            normalizedQuery: String,
            compactQuery: String,
            firstWord: String,
            skeletonQuery: String,
            phoneticQuery: String,
            arabicLatinPhoneticQuery: String,
            limitPerChannel: Int
        ): Map<Int, Pair<DrugProduct, String>> {
            val matchedIds = LinkedHashMap<Int, String>()

            if (normalizedQuery.isNotBlank()) {
                conn.prepareStatement(
                    "SELECT product_id, alias FROM aliases WHERE normalized_alias = ? OR compact_alias = ? ORDER BY weight DESC LIMIT ?"
                ).use { ps ->
                    ps.setString(1, normalizedQuery)
                    ps.setString(2, compactQuery)
                    ps.setInt(3, limitPerChannel)
                    ps.executeQuery().use { rs ->
                        while (rs.next()) matchedIds.putIfAbsent(rs.getInt(1), rs.str(2))
                    }
                }
            }

            val keys = listOf(skeletonQuery, phoneticQuery, phoneticQuery.replace(" ", ""), arabicLatinPhoneticQuery)
                .filter { it.length >= 3 }
                .distinct()
            for (k in keys) {
                conn.prepareStatement(
                    "SELECT product_id, alias FROM aliases WHERE normalized_alias = ? OR compact_alias = ? ORDER BY weight DESC LIMIT ?"
                ).use { ps ->
                    ps.setString(1, k)
                    ps.setString(2, k)
                    ps.setInt(3, limitPerChannel)
                    ps.executeQuery().use { rs ->
                        while (rs.next()) matchedIds.putIfAbsent(rs.getInt(1), rs.str(2))
                    }
                }
            }

            val prefix = if (firstWord.length >= 4) firstWord.take(4) else firstWord.take(3)
            if (prefix.length >= 3) {
                conn.prepareStatement(
                    "SELECT product_id, alias FROM aliases WHERE normalized_alias LIKE ? LIMIT ?"
                ).use { ps ->
                    ps.setString(1, "$prefix%")
                    ps.setInt(2, limitPerChannel * 2)
                    ps.executeQuery().use { rs ->
                        while (rs.next()) matchedIds.putIfAbsent(rs.getInt(1), rs.str(2))
                    }
                }
            }

            val result = LinkedHashMap<Int, Pair<DrugProduct, String>>()
            for ((pid, alias) in matchedIds.entries.take(120)) {
                val prod = getProductById(pid) ?: continue
                result[pid] = prod to alias
            }
            return result
        }

        override fun retrieveByActiveIngredient(ingredientQuery: String, limit: Int): List<DrugProduct> {
            val primary = ingredientQuery.split(Regex("[+/&,;]")).firstOrNull()?.trim()?.lowercase().orEmpty()
            if (primary.length < 3) return emptyList()
            val ids = mutableListOf<Int>()
            conn.prepareStatement(
                "SELECT DISTINCT product_id FROM product_ingredients WHERE ingredient_normalized LIKE ? LIMIT ?"
            ).use { ps ->
                ps.setString(1, "$primary%")
                ps.setInt(2, limit)
                ps.executeQuery().use { rs ->
                    while (rs.next()) ids.add(rs.getInt(1))
                }
            }
            return ids.mapNotNull { getProductById(it) }
        }

        private fun rsToProduct(rs: ResultSet): DrugProduct = DrugProduct(
            productId = rs.getInt("product_id"),
            tradeNameEn = rs.str("trade_name_en"),
            tradeNameAr = rs.str("trade_name_ar"),
            brandNameEn = rs.str("brand_name_en"),
            brandNameAr = rs.str("brand_name_ar"),
            strengthText = rs.str("strength_text"),
            dosageFormEn = rs.str("dosage_form_en"),
            dosageFormAr = rs.str("dosage_form_ar"),
            packText = rs.str("pack_text"),
            activeIngredients = rs.str("active_ingredients"),
            activeIngredientsNormalized = rs.str("active_ingredients_normalized"),
            manufacturer = rs.str("manufacturer"),
            drugClass = rs.str("drug_class"),
            route = rs.str("route"),
            priceEgp = rs.str("price_egp"),
            oldPriceEgp = rs.str("old_price_egp"),
            altSourcePriceEgp = rs.str("alt_source_price_egp"),
            barcode = rs.str("barcode"),
            barcodeValid = rs.str("barcode_valid"),
            units = rs.str("units"),
            usesAr = rs.str("uses_ar"),
            controlledFlag = rs.getInt("controlled_flag"),
            controlledReviewRequired = rs.getInt("controlled_review_required"),
            controlledCategories = rs.str("controlled_categories"),
            controlledDetails = rs.str("controlled_details"),
            searchNameEn = rs.str("search_name_en"),
            searchNameAr = rs.str("search_name_ar"),
            searchBrandEn = rs.str("search_brand_en"),
            searchBrandAr = rs.str("search_brand_ar"),
            compactSearchEn = rs.str("compact_search_en"),
            compactSearchAr = rs.str("compact_search_ar"),
            sourceNames = rs.str("source_names"),
            dataQualityFlags = rs.str("data_quality_flags")
        )

        private fun ResultSet.str(col: Int): String = getString(col) ?: ""
        private fun ResultSet.str(col: String): String = getString(col) ?: ""

        override fun close() {
            conn.close()
        }
    }
}

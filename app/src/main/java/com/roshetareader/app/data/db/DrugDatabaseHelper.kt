package com.roshetareader.app.data.db

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.roshetareader.app.data.model.ControlledMatchInfo
import com.roshetareader.app.data.model.DatabaseStats
import com.roshetareader.app.data.model.DrugProduct
import com.roshetareader.app.data.model.LexiconEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Manages the pre-built Egyptian Prescription Drug SQLite database (31,497 products, 290,205 aliases).
 * Copies the bundled asset DB to internal storage once on first launch, then opens it read-only.
 */
class DrugDatabaseHelper(private val context: Context) : DrugDataSource {

    companion object {
        private const val ASSET_DB_PATH = "databases/egyptian_prescription_drugs.sqlite"
        private const val LOCAL_DB_NAME = "egyptian_prescription_drugs.sqlite"
        private const val DB_MIN_EXPECTED_BYTES = 10_000_000L
    }

    @Volatile
    private var database: SQLiteDatabase? = null

    @Volatile
    private var cachedLexicon: List<LexiconEntry>? = null

    fun isDatabaseReady(): Boolean {
        val dbFile = context.getDatabasePath(LOCAL_DB_NAME)
        return dbFile.exists() && dbFile.length() >= DB_MIN_EXPECTED_BYTES
    }

    suspend fun ensureDatabaseCopied(onProgress: (Float) -> Unit = {}): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dbFile = context.getDatabasePath(LOCAL_DB_NAME)
                if (!isDatabaseReady()) {
                    dbFile.parentFile?.mkdirs()
                    val tempFile = File(dbFile.parentFile, "$LOCAL_DB_NAME.tmp")
                    if (tempFile.exists()) tempFile.delete()

                    context.assets.open(ASSET_DB_PATH).use { input ->
                        val totalEstimate = 79_130_624L
                        var copied = 0L
                        FileOutputStream(tempFile).use { output ->
                            val buffer = ByteArray(128 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                copied += read
                                onProgress((copied.toFloat() / totalEstimate.toFloat()).coerceIn(0f, 0.99f))
                            }
                            output.flush()
                        }
                    }
                    if (dbFile.exists()) dbFile.delete()
                    if (!tempFile.renameTo(dbFile)) {
                        throw IllegalStateException("فشل نقل ملف قاعدة البيانات إلى الذاكرة الداخلية.")
                    }
                }
                onProgress(1f)
                openDatabase()
                Unit
            }
        }

    @Synchronized
    private fun openDatabase(): SQLiteDatabase {
        database?.let { if (it.isOpen) return it }
        val dbFile = context.getDatabasePath(LOCAL_DB_NAME)
        val db = SQLiteDatabase.openDatabase(
            dbFile.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY
        )
        database = db
        return db
    }

    fun getDatabaseStats(): DatabaseStats {
        val db = openDatabase()
        fun count(table: String): Int =
            db.rawQuery("SELECT COUNT(*) FROM $table", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        return DatabaseStats(
            productsCount = count("products"),
            aliasesCount = count("aliases"),
            lexiconCount = count("prescription_lexicon"),
            controlledCount = count("controlled_substances")
        )
    }

    override fun getAllLexiconEntries(): List<LexiconEntry> {
        cachedLexicon?.let { return it }
        val db = openDatabase()
        val list = mutableListOf<LexiconEntry>()
        db.rawQuery(
            """
            SELECT token, normalized_token, language, category,
                   meaning_ar, meaning_en, examples, ambiguity_warning, confidence
            FROM prescription_lexicon
            ORDER BY LENGTH(normalized_token) DESC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    LexiconEntry(
                        token = c.getStringOrEmpty(0),
                        normalizedToken = c.getStringOrEmpty(1),
                        language = c.getStringOrEmpty(2),
                        category = c.getStringOrEmpty(3),
                        meaningAr = c.getStringOrEmpty(4),
                        meaningEn = c.getStringOrEmpty(5),
                        examples = c.getStringOrEmpty(6),
                        ambiguityWarning = c.getStringOrEmpty(7),
                        confidence = c.getStringOrEmpty(8)
                    )
                )
            }
        }
        cachedLexicon = list
        return list
    }

    override fun getProductById(productId: Int): DrugProduct? {
        val db = openDatabase()
        return db.rawQuery(
            "SELECT * FROM products WHERE product_id = ? LIMIT 1",
            arrayOf(productId.toString())
        ).use { c ->
            if (c.moveToFirst()) cursorToProduct(c) else null
        }
    }

    fun getControlledMatchesForProduct(productId: Int): List<ControlledMatchInfo> {
        val db = openDatabase()
        val result = mutableListOf<ControlledMatchInfo>()
        db.rawQuery(
            """
            SELECT matched_ingredient, legal_source, schedule, section,
                   substance_en, condition_ar, confidence
            FROM controlled_product_matches
            WHERE product_id = ?
            """.trimIndent(),
            arrayOf(productId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    ControlledMatchInfo(
                        matchedIngredient = c.getStringOrEmpty(0),
                        legalSource = c.getStringOrEmpty(1),
                        schedule = c.getStringOrEmpty(2),
                        section = c.getStringOrEmpty(3),
                        substanceEn = c.getStringOrEmpty(4),
                        conditionAr = c.getStringOrEmpty(5),
                        confidence = c.getStringOrEmpty(6)
                    )
                )
            }
        }
        return result
    }

    fun getAlternativesByActiveIngredient(
        activeNormalized: String,
        excludeProductId: Int,
        limit: Int = 25
    ): List<DrugProduct> {
        if (activeNormalized.isBlank()) return emptyList()
        val db = openDatabase()
        val list = mutableListOf<DrugProduct>()
        db.rawQuery(
            """
            SELECT * FROM products
            WHERE active_ingredients_normalized = ? AND product_id != ?
            ORDER BY CASE WHEN price_egp IS NULL OR price_egp = '' OR price_egp = '0' THEN 1 ELSE 0 END,
                     CAST(NULLIF(price_egp, '') AS REAL) ASC
            LIMIT ?
            """.trimIndent(),
            arrayOf(activeNormalized, excludeProductId.toString(), limit.toString())
        ).use { c ->
            while (c.moveToNext()) list.add(cursorToProduct(c))
        }
        return list
    }

    /**
     * 6-Channel High-Recall Candidate Retrieval from SQLite B-Tree indexes + Consonant Skeletons + Phonetics + FTS5.
     */
    override fun retrieveCandidateProducts(
        normalizedQuery: String,
        compactQuery: String,
        firstWord: String,
        skeletonQuery: String,
        phoneticQuery: String,
        arabicLatinPhoneticQuery: String,
        limitPerChannel: Int
    ): Map<Int, Pair<DrugProduct, String>> {
        val db = openDatabase()
        val matchedIds = LinkedHashMap<Int, String>()

        // Channel 1: Exact normalized or compact alias match (highest precision, ordered by weight)
        if (normalizedQuery.isNotBlank()) {
            db.rawQuery(
                """
                SELECT product_id, alias FROM aliases
                WHERE normalized_alias = ? OR compact_alias = ?
                ORDER BY weight DESC
                LIMIT ?
                """.trimIndent(),
                arrayOf(normalizedQuery, compactQuery, limitPerChannel.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    matchedIds.putIfAbsent(c.getInt(0), c.getStringOrEmpty(1))
                }
            }
        }

        // Channel 2: Consonant skeleton & OCR/phonetic index lookup (crucial for cursive doctor handwriting!)
        val lookupKeys = listOf(
            skeletonQuery,
            phoneticQuery,
            phoneticQuery.replace(" ", ""),
            arabicLatinPhoneticQuery,
            arabicLatinPhoneticQuery.replace(" ", "")
        ).filter { it.length >= 3 }.distinct()

        if (lookupKeys.isNotEmpty()) {
            val placeholders = lookupKeys.joinToString(",") { "?" }
            val args = (lookupKeys + lookupKeys + listOf((limitPerChannel * 2).toString())).toTypedArray()
            db.rawQuery(
                """
                SELECT product_id, alias FROM aliases
                WHERE normalized_alias IN ($placeholders) OR compact_alias IN ($placeholders)
                ORDER BY weight DESC
                LIMIT ?
                """.trimIndent(),
                args
            ).use { c ->
                while (c.moveToNext()) {
                    matchedIds.putIfAbsent(c.getInt(0), c.getStringOrEmpty(1))
                }
            }
        }

        // Channel 3: Consonant skeleton prefix match (first 4 consonants of brand)
        if (skeletonQuery.length >= 4) {
            val skelPrefix = skeletonQuery.take(4)
            db.rawQuery(
                """
                SELECT product_id, alias FROM aliases
                WHERE alias_type = 'consonant_skeleton_brand_en' AND normalized_alias LIKE ?
                LIMIT ?
                """.trimIndent(),
                arrayOf("$skelPrefix%", limitPerChannel.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    matchedIds.putIfAbsent(c.getInt(0), c.getStringOrEmpty(1))
                }
            }
        }

        // Channel 4: Prefix match on aliases (first 3-4 chars) using B-Tree index
        val prefix = if (firstWord.length >= 4) firstWord.take(4) else firstWord.take(3)
        if (prefix.length >= 3) {
            val compactPrefix = prefix.replace(" ", "")
            db.rawQuery(
                """
                SELECT product_id, alias FROM aliases
                WHERE normalized_alias LIKE ? OR compact_alias LIKE ?
                LIMIT ?
                """.trimIndent(),
                arrayOf("$prefix%", "$compactPrefix%", (limitPerChannel * 2).toString())
            ).use { c ->
                while (c.moveToNext()) {
                    matchedIds.putIfAbsent(c.getInt(0), c.getStringOrEmpty(1))
                }
            }
        }

        // Channel 5: FTS5 prefix search across trade_name, brand_name, active_ingredients
        val ftsTokens = normalizedQuery
            .split(" ")
            .map { it.replace(Regex("[^a-zA-Z0-9\u0600-\u06FF]"), "") }
            .filter { it.length >= 3 }
            .take(3)
        if (ftsTokens.isNotEmpty()) {
            val ftsQuery = ftsTokens.joinToString(" OR ") { "$it*" }
            runCatching {
                db.rawQuery(
                    """
                    SELECT rowid, trade_name_en FROM products_fts
                    WHERE products_fts MATCH ?
                    LIMIT ?
                    """.trimIndent(),
                    arrayOf(ftsQuery, (limitPerChannel * 2).toString())
                ).use { c ->
                    while (c.moveToNext()) {
                        matchedIds.putIfAbsent(c.getInt(0), c.getStringOrEmpty(1))
                    }
                }
            }
        }

        // Channel 6: Fallback internal substring if very few candidates (helps corrupted initial letter)
        if (matchedIds.size < 12 && firstWord.length >= 4) {
            val mid = firstWord.substring(1, minOf(firstWord.length, 5))
            db.rawQuery(
                """
                SELECT product_id, trade_name_en FROM products
                WHERE search_brand_en LIKE ? OR search_brand_ar LIKE ?
                LIMIT ?
                """.trimIndent(),
                arrayOf("%$mid%", "%$mid%", limitPerChannel.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    matchedIds.putIfAbsent(c.getInt(0), c.getStringOrEmpty(1))
                }
            }
        }

        if (matchedIds.isEmpty()) return emptyMap()

        // Batch fetch full product rows preserving candidate order
        val idsList = matchedIds.keys.take(180)
        val placeholders = idsList.joinToString(",") { "?" }
        val args = idsList.map { it.toString() }.toTypedArray()
        val fetched = HashMap<Int, DrugProduct>(idsList.size)

        db.rawQuery("SELECT * FROM products WHERE product_id IN ($placeholders)", args).use { c ->
            while (c.moveToNext()) {
                val product = cursorToProduct(c)
                fetched[product.productId] = product
            }
        }

        val orderedResult = LinkedHashMap<Int, Pair<DrugProduct, String>>()
        for (id in idsList) {
            val prod = fetched[id] ?: continue
            orderedResult[id] = prod to (matchedIds[id] ?: prod.tradeNameEn)
        }
        return orderedResult
    }

    override fun retrieveByActiveIngredient(ingredientQuery: String, limit: Int): List<DrugProduct> {
        val cleaned = ingredientQuery.trim().lowercase()
        if (cleaned.length < 3) return emptyList()
        val primaryIng = cleaned.split(Regex("[+/&,;]")).firstOrNull()?.trim().orEmpty()
        if (primaryIng.length < 3) return emptyList()

        val db = openDatabase()
        val ids = LinkedHashSet<Int>()
        db.rawQuery(
            """
            SELECT DISTINCT product_id FROM product_ingredients
            WHERE ingredient_normalized LIKE ?
            LIMIT ?
            """.trimIndent(),
            arrayOf("$primaryIng%", limit.toString())
        ).use { c ->
            while (c.moveToNext()) ids.add(c.getInt(0))
        }
        if (ids.isEmpty()) return emptyList()

        val placeholders = ids.joinToString(",") { "?" }
        val args = ids.map { it.toString() }.toTypedArray()
        val products = mutableListOf<DrugProduct>()
        db.rawQuery("SELECT * FROM products WHERE product_id IN ($placeholders)", args).use { c ->
            while (c.moveToNext()) products.add(cursorToProduct(c))
        }
        return products
    }

    /**
     * Direct manual search for the Drug Directory tab (name EN/AR, phonetic, active ingredient, or barcode).
     */
    fun manualSearch(query: String, onlyControlled: Boolean = false, limit: Int = 50): List<DrugProduct> {
        val db = openDatabase()
        val trimmed = query.trim()
        val controlledClause = if (onlyControlled) "AND controlled_flag = 1" else ""

        if (trimmed.isEmpty()) {
            val sql = if (onlyControlled) {
                "SELECT * FROM products WHERE controlled_flag = 1 ORDER BY trade_name_en ASC LIMIT ?"
            } else {
                "SELECT * FROM products ORDER BY product_id ASC LIMIT ?"
            }
            return db.rawQuery(sql, arrayOf(limit.toString())).use { c ->
                val list = mutableListOf<DrugProduct>()
                while (c.moveToNext()) list.add(cursorToProduct(c))
                list
            }
        }

        // Exact barcode match first
        if (trimmed.all { it.isDigit() } && trimmed.length >= 6) {
            db.rawQuery(
                "SELECT * FROM products WHERE barcode = ? $controlledClause LIMIT ?",
                arrayOf(trimmed, limit.toString())
            ).use { c ->
                val list = mutableListOf<DrugProduct>()
                while (c.moveToNext()) list.add(cursorToProduct(c))
                if (list.isNotEmpty()) return list
            }
        }

        val lower = trimmed.lowercase()
        val like = "%$lower%"
        val list = mutableListOf<DrugProduct>()
        db.rawQuery(
            """
            SELECT * FROM products
            WHERE (search_name_en LIKE ? OR search_name_ar LIKE ?
                   OR active_ingredients_normalized LIKE ? OR brand_name_ar LIKE ?)
              $controlledClause
            ORDER BY
                CASE
                    WHEN search_brand_en = ? OR search_brand_ar = ? THEN 0
                    WHEN search_brand_en LIKE ? OR search_brand_ar LIKE ? THEN 1
                    ELSE 2
                END,
                LENGTH(trade_name_en) ASC
            LIMIT ?
            """.trimIndent(),
            arrayOf(like, like, like, like, lower, lower, "$lower%", "$lower%", limit.toString())
        ).use { c ->
            while (c.moveToNext()) list.add(cursorToProduct(c))
        }
        return list
    }

    private fun cursorToProduct(c: Cursor): DrugProduct {
        return DrugProduct(
            productId = c.getInt(c.getColumnIndexOrThrow("product_id")),
            tradeNameEn = c.getStringOrEmpty(c.getColumnIndexOrThrow("trade_name_en")),
            tradeNameAr = c.getStringOrEmpty(c.getColumnIndexOrThrow("trade_name_ar")),
            brandNameEn = c.getStringOrEmpty(c.getColumnIndexOrThrow("brand_name_en")),
            brandNameAr = c.getStringOrEmpty(c.getColumnIndexOrThrow("brand_name_ar")),
            strengthText = c.getStringOrEmpty(c.getColumnIndexOrThrow("strength_text")),
            dosageFormEn = c.getStringOrEmpty(c.getColumnIndexOrThrow("dosage_form_en")),
            dosageFormAr = c.getStringOrEmpty(c.getColumnIndexOrThrow("dosage_form_ar")),
            packText = c.getStringOrEmpty(c.getColumnIndexOrThrow("pack_text")),
            activeIngredients = c.getStringOrEmpty(c.getColumnIndexOrThrow("active_ingredients")),
            activeIngredientsNormalized = c.getStringOrEmpty(c.getColumnIndexOrThrow("active_ingredients_normalized")),
            manufacturer = c.getStringOrEmpty(c.getColumnIndexOrThrow("manufacturer")),
            drugClass = c.getStringOrEmpty(c.getColumnIndexOrThrow("drug_class")),
            route = c.getStringOrEmpty(c.getColumnIndexOrThrow("route")),
            priceEgp = c.getStringOrEmpty(c.getColumnIndexOrThrow("price_egp")),
            oldPriceEgp = c.getStringOrEmpty(c.getColumnIndexOrThrow("old_price_egp")),
            altSourcePriceEgp = c.getStringOrEmpty(c.getColumnIndexOrThrow("alt_source_price_egp")),
            barcode = c.getStringOrEmpty(c.getColumnIndexOrThrow("barcode")),
            barcodeValid = c.getStringOrEmpty(c.getColumnIndexOrThrow("barcode_valid")),
            units = c.getStringOrEmpty(c.getColumnIndexOrThrow("units")),
            usesAr = c.getStringOrEmpty(c.getColumnIndexOrThrow("uses_ar")),
            controlledFlag = c.getInt(c.getColumnIndexOrThrow("controlled_flag")),
            controlledReviewRequired = c.getInt(c.getColumnIndexOrThrow("controlled_review_required")),
            controlledCategories = c.getStringOrEmpty(c.getColumnIndexOrThrow("controlled_categories")),
            controlledDetails = c.getStringOrEmpty(c.getColumnIndexOrThrow("controlled_details")),
            searchNameEn = c.getStringOrEmpty(c.getColumnIndexOrThrow("search_name_en")),
            searchNameAr = c.getStringOrEmpty(c.getColumnIndexOrThrow("search_name_ar")),
            searchBrandEn = c.getStringOrEmpty(c.getColumnIndexOrThrow("search_brand_en")),
            searchBrandAr = c.getStringOrEmpty(c.getColumnIndexOrThrow("search_brand_ar")),
            compactSearchEn = c.getStringOrEmpty(c.getColumnIndexOrThrow("compact_search_en")),
            compactSearchAr = c.getStringOrEmpty(c.getColumnIndexOrThrow("compact_search_ar")),
            sourceNames = c.getStringOrEmpty(c.getColumnIndexOrThrow("source_names")),
            dataQualityFlags = c.getStringOrEmpty(c.getColumnIndexOrThrow("data_quality_flags"))
        )
    }

    private fun Cursor.getStringOrEmpty(index: Int): String =
        if (isNull(index)) "" else getString(index) ?: ""
}

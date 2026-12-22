package com.roshetareader.app.data.db

import com.roshetareader.app.data.model.DrugProduct
import com.roshetareader.app.data.model.LexiconEntry

/**
 * Abstraction over the 31,497-product Egyptian Prescription Drug SQLite database,
 * enabling both fast on-device Android SQLite queries and JVM integration testing.
 */
interface DrugDataSource {
    fun getAllLexiconEntries(): List<LexiconEntry>
    fun getProductById(productId: Int): DrugProduct?
    fun retrieveCandidateProducts(
        normalizedQuery: String,
        compactQuery: String,
        firstWord: String,
        skeletonQuery: String = "",
        phoneticQuery: String = "",
        arabicLatinPhoneticQuery: String = "",
        limitPerChannel: Int = 45
    ): Map<Int, Pair<DrugProduct, String>>

    fun retrieveByActiveIngredient(
        ingredientQuery: String,
        limit: Int = 35
    ): List<DrugProduct>
}

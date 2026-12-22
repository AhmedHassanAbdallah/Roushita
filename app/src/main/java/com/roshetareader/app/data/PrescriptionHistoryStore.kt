package com.roshetareader.app.data

import android.content.Context
import com.roshetareader.app.data.model.PrescriptionContextInfo
import com.roshetareader.app.data.model.PrescriptionItemResult
import com.roshetareader.app.data.model.SavedPrescriptionDrugSummary
import com.roshetareader.app.data.model.SavedPrescriptionRecord
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Local persistent JSON store for decoded prescriptions so users can review
 * past prescriptions, prices, and instructions anytime without re-scanning.
 */
class PrescriptionHistoryStore(private val context: Context) {

    private val historyFile: File
        get() = File(context.filesDir, "prescription_history_v2.json")

    @Synchronized
    fun loadHistory(): List<SavedPrescriptionRecord> {
        if (!historyFile.exists()) return emptyList()
        return runCatching {
            val raw = historyFile.readText(Charsets.UTF_8)
            val arr = JSONArray(raw)
            val records = mutableListOf<SavedPrescriptionRecord>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val itemsArr = obj.optJSONArray("items") ?: JSONArray()
                val items = mutableListOf<SavedPrescriptionDrugSummary>()
                for (j in 0 until itemsArr.length()) {
                    val io = itemsArr.getJSONObject(j)
                    items.add(
                        SavedPrescriptionDrugSummary(
                            productId = io.optInt("product_id", 0),
                            displayNameAr = io.optString("display_name_ar", ""),
                            tradeNameEn = io.optString("trade_name_en", ""),
                            activeIngredients = io.optString("active_ingredients", ""),
                            priceEgp = io.optString("price_egp", ""),
                            doctorNotesAr = io.optString("doctor_notes_ar", ""),
                            rawLine = io.optString("raw_line", ""),
                            isControlled = io.optBoolean("is_controlled", false)
                        )
                    )
                }
                val alertsArr = obj.optJSONArray("clinical_alerts") ?: JSONArray()
                val alerts = mutableListOf<String>()
                for (k in 0 until alertsArr.length()) {
                    val a = alertsArr.optString(k, "").trim()
                    if (a.isNotEmpty()) alerts.add(a)
                }
                records.add(
                    SavedPrescriptionRecord(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        timestampMillis = obj.optLong("timestamp_millis", System.currentTimeMillis()),
                        specialtyAr = obj.optString("specialty_ar", ""),
                        inferredConditionAr = obj.optString("inferred_condition_ar", ""),
                        modelUsed = obj.optString("model_used", ""),
                        items = items,
                        clinicalAlertsAr = alerts,
                        totalEstimatedPriceEgp = obj.optDouble("total_price_egp", 0.0)
                    )
                )
            }
            records.sortedByDescending { it.timestampMillis }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun savePrescription(
        contextInfo: PrescriptionContextInfo?,
        results: List<PrescriptionItemResult>
    ): List<SavedPrescriptionRecord> {
        if (results.isEmpty()) return loadHistory()

        val summaries = results.map { res ->
            val drug = res.bestMatch?.product
            SavedPrescriptionDrugSummary(
                productId = drug?.productId ?: 0,
                displayNameAr = drug?.displayTitleAr ?: res.parsedLine.cleanedNameQuery.ifBlank { res.parsedLine.rawLine },
                tradeNameEn = drug?.tradeNameEn ?: "",
                activeIngredients = drug?.activeIngredients ?: "",
                priceEgp = drug?.displayPrice ?: "غير متوفر",
                doctorNotesAr = res.parsedLine.doctorNotesSummaryAr,
                rawLine = res.parsedLine.rawLine,
                isControlled = drug?.isControlled == true
            )
        }

        val totalCost = results.sumOf { it.bestMatch?.product?.numericPriceEgp ?: 0.0 }
        val newRecord = SavedPrescriptionRecord(
            id = UUID.randomUUID().toString(),
            timestampMillis = System.currentTimeMillis(),
            specialtyAr = contextInfo?.doctorSpecialtyAr.orEmpty(),
            inferredConditionAr = contextInfo?.inferredConditionAr.orEmpty(),
            modelUsed = contextInfo?.modelUsed.orEmpty(),
            items = summaries,
            clinicalAlertsAr = contextInfo?.interactionAndSafetyAlertsAr.orEmpty(),
            totalEstimatedPriceEgp = totalCost
        )

        val updated = (listOf(newRecord) + loadHistory()).take(50)
        persist(updated)
        return updated
    }

    @Synchronized
    fun deleteRecord(recordId: String): List<SavedPrescriptionRecord> {
        val updated = loadHistory().filterNot { it.id == recordId }
        persist(updated)
        return updated
    }

    @Synchronized
    fun clearAll(): List<SavedPrescriptionRecord> {
        if (historyFile.exists()) historyFile.delete()
        return emptyList()
    }

    private fun persist(records: List<SavedPrescriptionRecord>) {
        val arr = JSONArray()
        for (rec in records) {
            val itemsArr = JSONArray()
            for (item in rec.items) {
                itemsArr.put(
                    JSONObject().apply {
                        put("product_id", item.productId)
                        put("display_name_ar", item.displayNameAr)
                        put("trade_name_en", item.tradeNameEn)
                        put("active_ingredients", item.activeIngredients)
                        put("price_egp", item.priceEgp)
                        put("doctor_notes_ar", item.doctorNotesAr)
                        put("raw_line", item.rawLine)
                        put("is_controlled", item.isControlled)
                    }
                )
            }
            val alertsArr = JSONArray()
            rec.clinicalAlertsAr.forEach { alertsArr.put(it) }

            arr.put(
                JSONObject().apply {
                    put("id", rec.id)
                    put("timestamp_millis", rec.timestampMillis)
                    put("specialty_ar", rec.specialtyAr)
                    put("inferred_condition_ar", rec.inferredConditionAr)
                    put("model_used", rec.modelUsed)
                    put("items", itemsArr)
                    put("clinical_alerts", alertsArr)
                    put("total_price_egp", rec.totalEstimatedPriceEgp)
                }
            )
        }
        historyFile.writeText(arr.toString(), Charsets.UTF_8)
    }
}

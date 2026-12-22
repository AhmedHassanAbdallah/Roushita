package com.roshetareader.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.roshetareader.app.data.model.ControlledMatchInfo
import com.roshetareader.app.data.model.DrugProduct
import com.roshetareader.app.ui.components.ControlledDrugBadge
import com.roshetareader.app.ui.components.MedicalWarningBanner

/**
 * Full "المزيد عن الدواء" screen displaying every available field from the offline SQLite DB,
 * including active ingredients, uses, prices, manufacturer, barcode, controlled status,
 * and same-active-ingredient alternatives in the Egyptian market.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DrugDetailScreen(
    drug: DrugProduct,
    controlledInfos: List<ControlledMatchInfo>,
    alternatives: List<DrugProduct>,
    onBack: () -> Unit,
    onSelectAlternative: (DrugProduct) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("تفاصيل الدواء الكاملة", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            MedicalWarningBanner()

            // Title & price header card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = drug.displayTitleAr,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    if (drug.tradeNameEn.isNotBlank()) {
                        Text(
                            text = drug.tradeNameEn,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(8.dp)) {
                            Text(
                                text = "السعر: ${drug.displayPrice}",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                        if (drug.oldPriceEgp.isNotBlank() && drug.oldPriceEgp != drug.priceEgp) {
                            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(8.dp)) {
                                Text(
                                    text = "سعر سابق: ${drug.oldPriceEgp} جنيه",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (drug.isControlled) {
                ControlledDrugBadge(drug.controlledDetails)
            }

            // Full pharmacological & product information
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("البيانات الكاملة للدواء", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    HorizontalDivider()
                    DetailRow("الاسم التجاري (عربي)", drug.tradeNameAr)
                    DetailRow("الاسم التجاري (إنجليزي)", drug.tradeNameEn)
                    DetailRow("البراند", listOf(drug.brandNameAr, drug.brandNameEn).filter { it.isNotBlank() }.joinToString(" / "))
                    DetailRow("المادة الفعالة", drug.activeIngredients)
                    DetailRow("التركيز", drug.strengthText)
                    DetailRow("الشكل الدوائي", listOf(drug.dosageFormAr, drug.dosageFormEn).filter { it.isNotBlank() }.joinToString(" / "))
                    DetailRow("العبوة", drug.packText)
                    DetailRow("عدد الوحدات / الشرائط", drug.units)
                    DetailRow("التصنيف الدوائي", drug.drugClass)
                    DetailRow("طريقة الاستعمال", drug.route)
                    DetailRow("الشركة المصنعة", drug.manufacturer)
                    DetailRow("الباركود", drug.barcode)
                    DetailRow("سعر المصدر البديل", if (drug.altSourcePriceEgp.isNotBlank()) "${drug.altSourcePriceEgp} جنيه" else "")
                    DetailRow("حالة الجدول", if (drug.isControlled) "دواء جدول (${drug.controlledCategories})" else "ليس ضمن أدوية الجدول المسجلة في القاعدة")
                    DetailRow("مصدر البيانات", drug.sourceNames)
                }
            }

            // Uses in Arabic
            if (drug.usesAr.isNotBlank()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("دواعي الاستعمال والمعلومات الإضافية", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        HorizontalDivider()
                        Text(text = drug.usesAr, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            // Detailed Controlled Law records
            if (controlledInfos.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("تفاصيل إدراج الجدول القانوني", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        HorizontalDivider()
                        controlledInfos.forEach { info ->
                            Text("المادة: ${info.substanceEn} (${info.matchedIngredient})", fontWeight = FontWeight.SemiBold)
                            Text("الجدول: ${info.schedule} — ${info.section}", style = MaterialTheme.typography.bodySmall)
                            Text("المصدر القانوني: ${info.legalSource}", style = MaterialTheme.typography.bodySmall)
                            if (info.conditionAr.isNotBlank()) {
                                Text("الشروط: ${info.conditionAr}", style = MaterialTheme.typography.bodySmall)
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }

            // Same active ingredient alternatives
            if (alternatives.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "مثائل بنفس المادة الفعالة (${alternatives.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "لا تستبدل الدواء دون استشارة الطبيب أو الصيدلي.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider()
                        alternatives.forEach { alt ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectAlternative(alt) },
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(alt.displayTitleAr, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                        Text(alt.tradeNameEn, style = MaterialTheme.typography.bodySmall)
                                    }
                                    Text(alt.displayPrice, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    if (value.isBlank()) return
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
    }
}

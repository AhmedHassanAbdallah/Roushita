package com.roshetareader.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.roshetareader.app.data.model.SavedPrescriptionRecord
import com.roshetareader.app.ui.RoshetaUiState
import com.roshetareader.app.ui.theme.DangerRedText
import com.roshetareader.app.ui.theme.WarningAmberBg
import com.roshetareader.app.ui.theme.WarningAmberBorder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    uiState: RoshetaUiState,
    onOpenDrugById: (Int) -> Unit,
    onDeleteRecord: (String) -> Unit,
    onClearAll: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("سجل الروشتات السابقة", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                    }
                },
                actions = {
                    if (uiState.historyRecords.isNotEmpty()) {
                        IconButton(onClick = onClearAll) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = "مسح السجل بالكامل")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { padding ->
        if (uiState.historyRecords.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "لا توجد روشتات محفوظة بعد. صوّر أي روشتة وسيتم حفظ نتيجتها وتفاصيل الجرعات هنا تلقائياً.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(uiState.historyRecords, key = { it.id }) { record ->
                HistoryRecordCard(
                    record = record,
                    onOpenDrugById = onOpenDrugById,
                    onDelete = { onDeleteRecord(record.id) },
                    onShare = {
                        val shareText = formatHistoryShareText(record)
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "مشاركة ملخص الروشتة"))
                    }
                )
            }
        }
    }
}

@Composable
private fun HistoryRecordCard(
    record: SavedPrescriptionRecord,
    onOpenDrugById: (Int) -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit
) {
    val dateStr = SimpleDateFormat("yyyy/MM/dd — hh:mm a", Locale("ar")).format(Date(record.timestampMillis))

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record.specialtyAr.ifBlank { "روشتة طبية" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    IconButton(onClick = onShare) {
                        Icon(Icons.Default.Share, contentDescription = "مشاركة", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "حذف", tint = DangerRedText)
                    }
                }
            }

            if (record.inferredConditionAr.isNotBlank()) {
                Text(
                    text = "السياق: ${record.inferredConditionAr}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider()

            record.items.forEachIndexed { idx, drug ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = drug.productId > 0) { onOpenDrugById(drug.productId) },
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${idx + 1}. ${drug.displayNameAr}",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = drug.priceEgp,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (drug.tradeNameEn.isNotBlank()) {
                            Text(
                                text = drug.tradeNameEn,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (drug.doctorNotesAr.isNotBlank()) {
                            Text(
                                text = "الجرعة: ${drug.doctorNotesAr}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            if (record.clinicalAlertsAr.isNotEmpty()) {
                Surface(color = WarningAmberBg, shape = RoundedCornerShape(10.dp)) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        record.clinicalAlertsAr.forEach { alert ->
                            Text(
                                text = "⚠️ $alert",
                                style = MaterialTheme.typography.bodySmall,
                                color = WarningAmberBorder
                            )
                        }
                    }
                }
            }

            if (record.totalEstimatedPriceEgp > 0.0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("إجمالي التكلفة الاسترشادية:", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = String.format(Locale.US, "%.1f ج.م", record.totalEstimatedPriceEgp),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

private fun formatHistoryShareText(record: SavedPrescriptionRecord): String {
    val sb = StringBuilder()
    sb.appendLine("📋 ملخص روشتة — تطبيق روشتة AI")
    if (record.specialtyAr.isNotBlank()) sb.appendLine("التخصص: ${record.specialtyAr}")
    if (record.inferredConditionAr.isNotBlank()) sb.appendLine("السياق: ${record.inferredConditionAr}")
    sb.appendLine("────────────────")
    record.items.forEachIndexed { idx, item ->
        sb.appendLine("${idx + 1}. ${item.displayNameAr} (${item.priceEgp})")
        if (item.doctorNotesAr.isNotBlank()) sb.appendLine("   الجرعة: ${item.doctorNotesAr}")
    }
    if (record.totalEstimatedPriceEgp > 0.0) {
        sb.appendLine(String.format(Locale.US, "💰 الإجمالي التقريبي: %.1f ج.م", record.totalEstimatedPriceEgp))
    }
    return sb.toString().trim()
}

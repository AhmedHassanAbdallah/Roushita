package com.roshetareader.app.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.roshetareader.app.data.model.DrugProduct
import com.roshetareader.app.data.model.MatchConfidenceLevel
import com.roshetareader.app.data.model.PrescriptionContextInfo
import com.roshetareader.app.data.model.PrescriptionItemResult
import com.roshetareader.app.ui.RoshetaUiState
import com.roshetareader.app.ui.components.ControlledDrugBadge
import com.roshetareader.app.ui.components.MedicalWarningBanner
import com.roshetareader.app.ui.theme.AiIndigoBg
import com.roshetareader.app.ui.theme.AiIndigoText
import com.roshetareader.app.ui.theme.DangerRedBg
import com.roshetareader.app.ui.theme.DangerRedText
import com.roshetareader.app.ui.theme.SuccessGreenBg
import com.roshetareader.app.ui.theme.SuccessGreenText
import com.roshetareader.app.ui.theme.WarningAmberBg
import com.roshetareader.app.ui.theme.WarningAmberBorder
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultsScreen(
    uiState: RoshetaUiState,
    onBack: () -> Unit,
    onOpenDrugDetails: (DrugProduct) -> Unit,
    onRetryGeminiAnalysis: () -> Unit,
    onRunUltraDeepMode: (String) -> Unit,
    onRotateImage90: () -> Unit,
    onSelectCandidateForLine: (Int, Int) -> Unit,
    onSaveApiKeyAndAnalyze: (String) -> Unit,
    onRunEmergencyOfflineFallback: () -> Unit,
    onAddManualLine: (String) -> Unit,
    onOpenManualSearch: () -> Unit,
    onShareSummary: () -> String
) {
    val context = LocalContext.current
    var manualLineInput by remember { mutableStateOf("") }
    var userHintInput by remember { mutableStateOf("") }
    var showDeepScanPanel by remember { mutableStateOf(false) }
    var showFullScreenPhoto by remember { mutableStateOf(false) }
    var inlineKeyInput by remember { mutableStateOf("") }

    if (showFullScreenPhoto && uiState.lastCapturedBitmap != null) {
        ZoomablePrescriptionDialog(
            bitmap = uiState.lastCapturedBitmap,
            onDismiss = { showFullScreenPhoto = false }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("نتائج قراءة الروشتة بالذكاء الاصطناعي", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                    }
                },
                actions = {
                    if (uiState.prescriptionResults.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                val summary = onShareSummary()
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, summary)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "مشاركة نتائج الروشتة"))
                            }
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "مشاركة الروشتة")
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
        if (uiState.isAnalyzing) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(48.dp))
                        Text(
                            text = "جاري تحليل الروشتة عبر Gemini Vision AI",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        LinearProgressIndicator(
                            progress = { uiState.analysisStepProgress.coerceIn(0.1f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = uiState.analysisStatusMessage.ifBlank { "جاري فك خط الطبيب ومطابقة الأدوية المصرية..." },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(8.dp))
                MedicalWarningBanner()
            }

            // Interactive Prescription Photo Card with Full-Screen Zoom & 90° Rotate
            uiState.lastCapturedBitmap?.let { bmp ->
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Box {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "صورة الروشتة",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(210.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { showFullScreenPhoto = true },
                                contentScale = ContentScale.Crop
                            )
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    modifier = Modifier.clickable { onRotateImage90() },
                                    color = Color.Black.copy(alpha = 0.68f),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("تدوير 90°", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                Surface(
                                    modifier = Modifier.clickable { showFullScreenPhoto = true },
                                    color = Color.Black.copy(alpha = 0.68f),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.ZoomIn, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("تكبير الصورة", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Inline API Key Prompt if user captured a photo before entering Gemini key
            if (uiState.needsApiKeyPrompt) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = AiIndigoBg),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, AiIndigoText.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Key, contentDescription = null, tint = AiIndigoText)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "أدخل مفتاح Gemini API لقراءة هذه الروشتة فوراً",
                                    fontWeight = FontWeight.Bold,
                                    color = AiIndigoText
                                )
                            }
                            OutlinedTextField(
                                value = inlineKeyInput,
                                onValueChange = { inlineKeyInput = it },
                                placeholder = { Text("الصق مفتاح AIza... هنا") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        if (inlineKeyInput.isNotBlank()) {
                                            onSaveApiKeyAndAnalyze(inlineKeyInput)
                                            inlineKeyInput = ""
                                        }
                                    },
                                    enabled = inlineKeyInput.isNotBlank(),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("حفظ وقراءة الروشتة الآن")
                                }
                                OutlinedButton(
                                    onClick = {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))
                                        )
                                    }
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("جلب مفتاح")
                                }
                            }
                        }
                    }
                }
            }

            // Error / Retry Card
            uiState.analysisError?.let { err ->
                if (!uiState.needsApiKeyPrompt) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = DangerRedBg),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = err,
                                    color = DangerRedText,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = onRetryGeminiAnalysis) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("إعادة المحاولة بـ Gemini")
                                    }
                                    if (uiState.canRunOfflineEmergencyFallback) {
                                        OutlinedButton(onClick = onRunEmergencyOfflineFallback) {
                                            Text("طوارئ بدون نت")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Clinical Context, Specialty, Interactions & Total Price Card
            uiState.prescriptionContext?.let { ctx ->
                if (uiState.prescriptionResults.isNotEmpty() || ctx.doctorSpecialtyAr.isNotBlank() || ctx.interactionAndSafetyAlertsAr.isNotEmpty()) {
                    item {
                        ClinicalSummaryCard(
                            contextInfo = ctx,
                            itemsCount = uiState.prescriptionResults.size,
                            totalPriceEgp = uiState.totalEstimatedPriceEgp
                        )
                    }
                }
            }

            // Ultra-Deep Handwriting Re-Scan & Optional Hint Panel
            if (uiState.lastCapturedBitmap != null && uiState.isGeminiConfigured) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = AiIndigoBg)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showDeepScanPanel = !showDeepScanPanel },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Default.Psychology, contentDescription = null, tint = AiIndigoText)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = "الخط صعب جداً أو تريد إضافة توضيح؟",
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = AiIndigoText
                                        )
                                        Text(
                                            text = "فحص فائق العمق (Gemini 4 + تباين مزدوج + ملاحظتك)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AiIndigoText.copy(alpha = 0.85f)
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = if (showDeepScanPanel) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = null,
                                    tint = AiIndigoText
                                )
                            }

                            if (showDeepScanPanel) {
                                OutlinedTextField(
                                    value = userHintInput,
                                    onValueChange = { userHintInput = it },
                                    placeholder = { Text("اختياري: مثلاً روشتة أطفال عمر سنتين، أو دكتور عظام...") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = { onRunUltraDeepMode(userHintInput) },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("تشغيل الفحص الفائق للخطوط المستعصية")
                                }
                            }
                        }
                    }
                }
            }

            // Matched Prescription Medications List
            itemsIndexed(uiState.prescriptionResults) { itemIndex, item ->
                PrescriptionItemCard(
                    itemNumber = itemIndex + 1,
                    item = item,
                    onSelectCandidate = { candIdx -> onSelectCandidateForLine(itemIndex, candIdx) },
                    onOpenDrugDetails = onOpenDrugDetails
                )
            }

            // Quick Manual Line Addition & Full Directory Search
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "إضافة أو تجربة مطابقة سطر دواء يدوياً:",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = manualLineInput,
                                onValueChange = { manualLineInput = it },
                                placeholder = { Text("مثال: Hibiotic 1 gm 1x2") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalButton(
                                onClick = {
                                    if (manualLineInput.isNotBlank()) {
                                        onAddManualLine(manualLineInput)
                                        manualLineInput = ""
                                    }
                                }
                            ) {
                                Text("مطابقة")
                            }
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = onOpenManualSearch,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Search, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("بحث في دليل الأدوية المصرية الكامل (31,497 دواء)")
                }
                Spacer(modifier = Modifier.height(28.dp))
            }
        }
    }
}

@Composable
private fun ClinicalSummaryCard(
    contextInfo: PrescriptionContextInfo,
    itemsCount: Int,
    totalPriceEgp: Double
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.MedicalServices,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = contextInfo.doctorSpecialtyAr.ifBlank { "ملخص التحليل الإكلينيكي للروشتة" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                if (itemsCount > 0) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "$itemsCount أصناف",
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (contextInfo.doctorOrClinicName.isNotBlank()) {
                Text(
                    text = "الطبيب / العيادة: ${contextInfo.doctorOrClinicName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            if (contextInfo.patientInfoAr.isNotBlank()) {
                Text(
                    text = "بيانات المريض: ${contextInfo.patientInfoAr}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            if (contextInfo.inferredConditionAr.isNotBlank()) {
                Text(
                    text = "السياق العلاجي المتوقع: ${contextInfo.inferredConditionAr}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (contextInfo.modelUsed.isNotBlank()) {
                    Text(
                        text = "النموذج: ${contextInfo.modelUsed}" +
                            if (contextInfo.secondPassVerifiedCount > 0) " • تدقيق مزدوج ✓" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
                if (totalPriceEgp > 0.0) {
                    Text(
                        text = String.format(Locale.US, "إجمالي تقريبي: %.1f ج.م", totalPriceEgp),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Cross-prescription drug interaction & duplicate active ingredient alerts
            if (contextInfo.interactionAndSafetyAlertsAr.isNotEmpty()) {
                Surface(
                    color = WarningAmberBg,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, WarningAmberBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = null,
                                tint = WarningAmberBorder,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "تنبيهات التداخلات الدوائية والسلامة:",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = WarningAmberBorder
                            )
                        }
                        contextInfo.interactionAndSafetyAlertsAr.forEach { alert ->
                            Text(
                                text = "• $alert",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrescriptionItemCard(
    itemNumber: Int,
    item: PrescriptionItemResult,
    onSelectCandidate: (Int) -> Unit,
    onOpenDrugDetails: (DrugProduct) -> Unit
) {
    var showAlternatives by remember { mutableStateOf(item.confidenceLevel != MatchConfidenceLevel.CLEAR_SUGGESTION) }
    val best = item.bestMatch

    val (badgeText, badgeBg, badgeFg) = when (item.confidenceLevel) {
        MatchConfidenceLevel.CLEAR_SUGGESTION -> Triple("تطابق موثوق", SuccessGreenBg, SuccessGreenText)
        MatchConfidenceLevel.REVIEW_REQUIRED -> Triple("يُنصح بمراجعة البدائل", WarningAmberBg, WarningAmberBorder)
        MatchConfidenceLevel.UNCERTAIN -> Triple("غير مؤكد — راجع الصيدلي", DangerRedBg, DangerRedText)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Header row: Item index + Confidence badge + Dual-pass verified tag
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape
                    ) {
                        Text(
                            text = "$itemNumber",
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                    Surface(color = badgeBg, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = if (best != null) "$badgeText (${(best.finalScore * 100).toInt()}%)" else badgeText,
                            color = badgeFg,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                if (item.pass2Verified && best?.aiVerified == true) {
                    Surface(color = AiIndigoBg, shape = RoundedCornerShape(8.dp)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Verified, contentDescription = null, tint = AiIndigoText, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "مدقق مزدوج",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = AiIndigoText
                            )
                        }
                    }
                }
            }

            // Raw line read from prescription
            Text(
                text = "المقروء من خط الطبيب: ${item.parsedLine.rawLine}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (best != null) {
                val drug = best.product
                // Drug name & price
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = drug.displayTitleAr,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (drug.tradeNameEn.isNotBlank()) {
                            Text(
                                text = drug.tradeNameEn,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = drug.displayPrice,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                // Active ingredient & Form
                val metaParts = buildList {
                    if (drug.activeIngredients.isNotBlank()) add("المادة الفعالة: ${drug.activeIngredients}")
                    val formLabel = drug.dosageFormAr.ifBlank { drug.dosageFormEn }
                    if (formLabel.isNotBlank()) add("الشكل: $formLabel")
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }

                // Doctor's instructions / dosing extracted from prescription
                if (item.parsedLine.doctorNotesSummaryAr.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "توصيف الطبيب والجرعة وطريقة الاستعمال:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = item.parsedLine.doctorNotesSummaryAr,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                // Gemini Pharmacist Reasoning ("Why we read it this way")
                if (item.aiReasoningAr.isNotBlank()) {
                    Surface(
                        color = AiIndigoBg.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "تفسير الذكاء الاصطناعي لقراءة الخط:",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = AiIndigoText
                            )
                            Text(
                                text = item.aiReasoningAr,
                                style = MaterialTheme.typography.bodySmall,
                                color = AiIndigoText
                            )
                        }
                    }
                }

                // Controlled drug badge if applicable
                if (drug.isControlled) {
                    ControlledDrugBadge(drug.controlledDetails)
                }

                // Safety & LASA flags
                val allFlags = (item.globalFlags + best.safetyFlags).distinct()
                if (allFlags.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        allFlags.forEach { flag ->
                            Text(
                                text = "⚠️ $flag",
                                style = MaterialTheme.typography.bodySmall,
                                color = WarningAmberBorder
                            )
                        }
                    }
                }

                // "More about the drug" button
                Button(
                    onClick = { onOpenDrugDetails(drug) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("تفاصيل الدواء الكاملة والبدائل بنفس المادة الفعالة")
                }

                // Interactive Nearby Candidates Switcher
                if (item.candidates.size > 1) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showAlternatives = !showAlternatives }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "احتمالات أخرى قريبة من القاعدة المصرية (${item.candidates.size - 1}) — اضغط للتبديل",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = if (showAlternatives) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (showAlternatives) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            item.candidates.forEachIndexed { candIdx, cand ->
                                val isSelected = candIdx == item.selectedCandidateIndex
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSelectCandidate(candIdx) },
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = isSelected,
                                            onClick = { onSelectCandidate(candIdx) }
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = cand.product.displayTitleAr,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                            Text(
                                                text = "${cand.product.tradeNameEn} • ${(cand.finalScore * 100).toInt()}% • ${cand.product.displayPrice}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        TextButton(onClick = { onOpenDrugDetails(cand.product) }) {
                                            Text("تفاصيل")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = "لم يتم العثور على تطابق مؤكد في قاعدة البيانات لهذا السطر. جرّب «الفحص الفائق للخطوط المستعصية» بالأعلى أو ابحث يدوياً.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DangerRedText
                )
            }
        }
    }
}

@Composable
private fun ZoomablePrescriptionDialog(
    bitmap: Bitmap,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "معاينة صورة الروشتة بالتكبير",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 5f)
                            scale = newScale
                            offset = if (newScale > 1f) {
                                offset + pan
                            } else {
                                Offset.Zero
                            }
                        }
                    }
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(
                        text = "استخدم إصبعين للتكبير وتحريك الروشتة",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.65f), CircleShape)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = Color.White)
                }
            }
        }
    }
}

package com.roshetareader.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.roshetareader.app.data.model.AiReadingMode
import com.roshetareader.app.ui.RoshetaUiState
import com.roshetareader.app.ui.components.MedicalWarningBanner
import com.roshetareader.app.ui.theme.AiIndigoBg
import com.roshetareader.app.ui.theme.AiIndigoText
import com.roshetareader.app.ui.theme.SuccessGreenBg
import com.roshetareader.app.ui.theme.SuccessGreenText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: RoshetaUiState,
    onOpenCamera: () -> Unit,
    onPickFromGallery: () -> Unit,
    onOpenManualSearch: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectReadingMode: (AiReadingMode) -> Unit,
    onQuickSaveApiKey: (String) -> Unit,
    onRetryDb: () -> Unit
) {
    val context = LocalContext.current
    var quickKeyInput by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(22.dp))
                        Text("روشتة AI — قارئ الروشتات الذكي", fontWeight = FontWeight.Bold)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                ),
                actions = {
                    IconButton(onClick = onOpenHistory) {
                        Icon(Icons.Default.History, contentDescription = "سجل الروشتات")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "الإعدادات")
                    }
                }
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

            // Quick Gemini API Key Setup Card if not yet configured
            if (!uiState.isGeminiConfigured) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = AiIndigoBg),
                    border = BorderStroke(1.5.dp, AiIndigoText.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Key, contentDescription = null, tint = AiIndigoText)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "خطوة واحدة للتشغيل: اربط مفتاح Gemini API",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = AiIndigoText
                            )
                        }
                        Text(
                            text = "يعمل التطبيق عبر رؤية Gemini AI المتقدمة لقراءة أصعب خطوط الأطباء ومطابقتها مع 31,497 دواء مصري. احصل على مفتاح مجاني من Google AI Studio والصقه هنا:",
                            style = MaterialTheme.typography.bodySmall,
                            color = AiIndigoText
                        )
                        OutlinedTextField(
                            value = quickKeyInput,
                            onValueChange = { quickKeyInput = it },
                            placeholder = { Text("الصق مفتاح Gemini API هنا (AIza...)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (quickKeyInput.isNotBlank()) {
                                        onQuickSaveApiKey(quickKeyInput)
                                        quickKeyInput = ""
                                    }
                                },
                                enabled = quickKeyInput.isNotBlank(),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("تفعيل Gemini الآن")
                            }
                            OutlinedButton(
                                onClick = {
                                    val intent = Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://aistudio.google.com/apikey")
                                    )
                                    context.startActivity(intent)
                                }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("جلب مفتاح")
                            }
                        }
                    }
                }
            } else {
                // Connected Gemini AI & Egyptian DB readiness card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = SuccessGreenBg),
                    border = BorderStroke(1.dp, SuccessGreenText.copy(alpha = 0.3f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = SuccessGreenText
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "محرك Gemini Vision AI متصل وجاهز لقراءة الروشتات",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = SuccessGreenText
                            )
                        }
                        Text(
                            text = "تحقق بصري مزدوج مع قاعدة بيانات الأدوية المصرية • كشف التخصص والتداخلات الدوائية",
                            style = MaterialTheme.typography.bodySmall,
                            color = SuccessGreenText
                        )
                    }
                }
            }

            // Database copy progress (shown primarily on first run)
            if (!uiState.isDbReady) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "جاري تجهيز قاعدة بيانات الأدوية المصرية (31,497 دواء)...",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (uiState.dbError == null) {
                            LinearProgressIndicator(
                                progress = { uiState.dbCopyProgress },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "تتم هذه الخطوة مرة واحدة فقط عند أول تشغيل (${(uiState.dbCopyProgress * 100).toInt()}%)",
                                style = MaterialTheme.typography.bodySmall
                            )
                        } else {
                            Text(text = uiState.dbError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            Button(onClick = onRetryDb) { Text("إعادة المحاولة") }
                        }
                    }
                }
            }

            // Quick Reading Mode Switcher
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "مستوى دقة القراءة بالذكاء الاصطناعي:",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = uiState.aiReadingMode == AiReadingMode.BALANCED,
                            onClick = { onSelectReadingMode(AiReadingMode.BALANCED) },
                            label = { Text("متوازن ذكي") }
                        )
                        FilterChip(
                            selected = uiState.aiReadingMode == AiReadingMode.ULTRA_DEEP,
                            onClick = { onSelectReadingMode(AiReadingMode.ULTRA_DEEP) },
                            label = { Text("خطوط مستعصية فائق") }
                        )
                        FilterChip(
                            selected = uiState.aiReadingMode == AiReadingMode.FAST,
                            onClick = { onSelectReadingMode(AiReadingMode.FAST) },
                            label = { Text("سريع") }
                        )
                    }
                    Text(
                        text = uiState.aiReadingMode.subtitleAr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Primary Capture Action (Gemini AI Camera)
            Button(
                onClick = onOpenCamera,
                enabled = uiState.isDbReady,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(26.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "تصوير روشتة وقراءتها بـ Gemini AI",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            // Gallery Picker Action
            FilledTonalButton(
                onClick = onPickFromGallery,
                enabled = uiState.isDbReady,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "اختيار صورة روشتة من المعرض / واتساب",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Two Side-by-Side Feature Cards: History & Egyptian Drug Directory
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(enabled = uiState.isDbReady) { onOpenHistory() },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            if (uiState.historyRecords.isNotEmpty()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Text(
                                        text = "${uiState.historyRecords.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text("سجل الروشتات", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                        Text("مراجعة الروشتات المقروءة سابقاً", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                Card(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(enabled = uiState.isDbReady) { onOpenManualSearch() },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("دليل الأدوية المصرية", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                        Text("بحث في 31,497 دواء والبدائل والأسعار", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            // Stats & How-it-works summary card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "كيف يقرأ «روشتة AI» أصعب خطوط الأطباء؟",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "1. يحلل Gemini Vision صورة الروشتة الملونة مع نسخة محسنة التباين لاستنتاج تخصص الطبيب والفرضيات المتعددة لكل دواء.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "2. يطابق المحرك كل الفرضيات بالهيكل الساكن والصوتي مع 31,497 دواء مصري و290,205 اسم بديل في قاعدة البيانات.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "3. يعيد Gemini فحص خط اليد بصرياً أمام الأصناف المصرية الحقيقية لاختيار الدواء الأدق وكشف أي تداخلات دوائية أو تكرار للمادة الفعالة.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

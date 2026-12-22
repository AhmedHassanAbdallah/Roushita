package com.roshetareader.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.roshetareader.app.data.model.AiReadingMode
import com.roshetareader.app.ui.RoshetaUiState
import com.roshetareader.app.ui.theme.DangerRedBg
import com.roshetareader.app.ui.theme.DangerRedText
import com.roshetareader.app.ui.theme.SuccessGreenBg
import com.roshetareader.app.ui.theme.SuccessGreenText

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: RoshetaUiState,
    onSaveApiKey: (String) -> Unit,
    onTestApiKey: (String) -> Unit,
    onSelectReadingMode: (AiReadingMode) -> Unit,
    onUpdateCustomModel: (String) -> Unit,
    onRefreshModels: () -> Unit,
    onToggleDualEnhancedVision: (Boolean) -> Unit,
    onTogglePass2Verification: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var apiKeyInput by remember(uiState.savedApiKey) { mutableStateOf(uiState.savedApiKey) }
    var customModelInput by remember(uiState.customModelId) { mutableStateOf(uiState.customModelId) }
    var showKeyText by remember { mutableStateOf(false) }
    var savedBanner by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("إعدادات الذكاء الاصطناعي Gemini", fontWeight = FontWeight.Bold) },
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Gemini API Key Management & Live Test Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "مفتاح الاتصال بـ Google Gemini API",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "يُحفظ المفتاح مشفراً محلياً على جهازك فقط (EncryptedSharedPreferences) ويُستخدم للاتصال المباشر بخدمة Gemini Vision لقراءة الروشتات.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = {
                            apiKeyInput = it
                            savedBanner = false
                        },
                        label = { Text("Gemini API Key") },
                        placeholder = { Text("AIzaSy...") },
                        visualTransformation = if (showKeyText) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showKeyText = !showKeyText }) {
                                Icon(
                                    imageVector = if (showKeyText) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "إظهار/إخفاء المفتاح"
                                )
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                onSaveApiKey(apiKeyInput)
                                savedBanner = true
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("حفظ المفتاح")
                        }
                        FilledTonalButton(
                            onClick = { onTestApiKey(apiKeyInput) },
                            enabled = !uiState.isTestingApiKey && apiKeyInput.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (uiState.isTestingApiKey) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.WifiTethering, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("اختبار الاتصال")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("جلب مفتاح مجاني من AI Studio")
                        }
                        if (apiKeyInput.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    apiKeyInput = ""
                                    onSaveApiKey("")
                                    savedBanner = true
                                }
                            ) {
                                Text("مسح")
                            }
                        }
                    }

                    if (savedBanner) {
                        Text(
                            text = "✓ تم حفظ المفتاح بنجاح.",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = SuccessGreenText
                        )
                    }

                    uiState.apiKeyTestMessage?.let { msg ->
                        val bg = when (uiState.apiKeyTestSuccess) {
                            true -> SuccessGreenBg
                            false -> DangerRedBg
                            null -> MaterialTheme.colorScheme.surfaceVariant
                        }
                        val fg = when (uiState.apiKeyTestSuccess) {
                            true -> SuccessGreenText
                            false -> DangerRedText
                            null -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Surface(color = bg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = msg,
                                color = fg,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }

            // 2. AI Reading Mode Selection Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "وضع القراءة ونموذج Gemini",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    AiReadingMode.entries.forEach { mode ->
                        val selected = uiState.aiReadingMode == mode
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectReadingMode(mode) },
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = { onSelectReadingMode(mode) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(mode.titleAr, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                    Text(mode.subtitleAr, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }

                    if (uiState.aiReadingMode == AiReadingMode.CUSTOM) {
                        HorizontalDivider()
                        OutlinedTextField(
                            value = customModelInput,
                            onValueChange = {
                                customModelInput = it
                                onUpdateCustomModel(it)
                            },
                            label = { Text("معرّف موديل Gemini المخصص") },
                            placeholder = { Text("gemini-helium أو gemini-4-neon أو gemini-3.8-flash") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("الموديلات المكتشفة على مفتاحك:", style = MaterialTheme.typography.labelMedium)
                            OutlinedButton(onClick = onRefreshModels) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("تحديث القائمة")
                            }
                        }
                        if (uiState.discoveredModels.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                uiState.discoveredModels.take(12).forEach { m ->
                                    FilterChip(
                                        selected = customModelInput == m,
                                        onClick = {
                                            customModelInput = m
                                            onUpdateCustomModel(m)
                                        },
                                        label = { Text(m, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Advanced Vision Pipeline Controls
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "تقنيات تعزيز قراءة الخط الصعب",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("الرؤية المزدوجة محسنة التباين", fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "إرسال نسخة معززة التباين لإبراز حبر القلم الباهت بجانب الصورة الملونة الأصلية.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.dualEnhancedVision,
                            onCheckedChange = onToggleDualEnhancedVision
                        )
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("التدقيق البصري المزدوج وفحص التداخلات", fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "إعادة مطابقة خط اليد بصرياً مع المرشحين الفعليين في قاعدة الأدوية المصرية وكشف التداخلات الدوائية.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.enablePass2Verification,
                            onCheckedChange = onTogglePass2Verification
                        )
                    }
                }
            }

            // 4. Local Egyptian Drug Database Statistics
            uiState.dbStats?.let { stats ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("قاعدة بيانات الأدوية المصرية المدمجة (SQLite)", fontWeight = FontWeight.Bold)
                        Text("• المنتجات الدوائية المسجلة: ${stats.productsCount}", style = MaterialTheme.typography.bodySmall)
                        Text("• الأسماء البديلة والهياكل الساكنة والصوتية: ${stats.aliasesCount}", style = MaterialTheme.typography.bodySmall)
                        Text("• معجم اختصارات الروشتات والجرعات: ${stats.lexiconCount}", style = MaterialTheme.typography.bodySmall)
                        Text("• مواد الجدول الخاضعة للرقابة: ${stats.controlledCount}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

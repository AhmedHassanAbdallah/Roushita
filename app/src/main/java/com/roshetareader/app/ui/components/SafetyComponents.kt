package com.roshetareader.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.roshetareader.app.ui.theme.DangerRedBg
import com.roshetareader.app.ui.theme.DangerRedText
import com.roshetareader.app.ui.theme.WarningAmberBg
import com.roshetareader.app.ui.theme.WarningAmberBorder

@Composable
fun MedicalWarningBanner(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = WarningAmberBg),
        border = BorderStroke(1.dp, WarningAmberBorder)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = "تحذير طبي",
                tint = WarningAmberBorder,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "تنبيه طبي: القراءة تتم بالذكاء الاصطناعي (Gemini Vision) مع مطابقة قاعدة الأدوية المصرية، وهي أداة مساعدة استرشادية لا تغني عن مراجعة الصيدلي أو الطبيب المعالج قبل صرف أو تناول أي دواء.",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun ControlledDrugBadge(details: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = DangerRedBg),
        border = BorderStroke(1.dp, DangerRedText)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = DangerRedText, modifier = Modifier.size(18.dp))
                Text(
                    text = "تنبيه هام: دواء جدول / مادة خاضعة للرقابة",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = DangerRedText
                )
            }
            if (details.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = details,
                    style = MaterialTheme.typography.bodySmall,
                    color = DangerRedText
                )
            }
        }
    }
}

@Composable
fun FirstLaunchDisclaimerDialog(onAccept: () -> Unit) {
    AlertDialog(
        onDismissRequest = { /* Mandatory acknowledgment */ },
        icon = {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = WarningAmberBorder,
                modifier = Modifier.size(36.dp)
            )
        },
        title = {
            Text(
                text = "إخلاء مسؤولية طبي هام",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "تطبيق «روشتة AI — قارئ الروشتات الذكي» يستخدم رؤية الذكاء الاصطناعي Gemini ومطابقة قاعدة بيانات الأدوية المصرية (31,497 دواء) لمساعدتك في فك خطوط الروشتات.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "• مهما بلغت دقة الذكاء الاصطناعي، قد تحتمل خطوط اليد المتشابكة خطأ في القراءة أو التركيز.\n" +
                        "• لا تعتمد على التطبيق وحده في صرف أو تناول أي دواء دون تأكيد الصيدلي أو الطبيب المعالج.\n" +
                        "• الأسعار المعروضة استرشادية من قاعدة البيانات المحلية وقد تتغير في الصيدليات.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onAccept,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text("أفهم وأوافق")
            }
        }
    )
}

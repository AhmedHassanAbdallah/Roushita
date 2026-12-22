package com.roshetareader.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val MedicalTeal = Color(0xFF006D77)
val MedicalTealDark = Color(0xFF00474F)
val MedicalTealContainer = Color(0xFFD5F2F4)
val MintAccent = Color(0xFF1F9D8B)
val AiIndigo = Color(0xFF3949AB)
val AiIndigoBg = Color(0xFFEBF0FF)
val AiIndigoText = Color(0xFF1E2B7B)
val SoftSurface = Color(0xFFF4F8F9)
val WarningAmberBg = Color(0xFFFFF4E5)
val WarningAmberBorder = Color(0xFFD97200)
val DangerRedBg = Color(0xFFFDECEC)
val DangerRedText = Color(0xFFB71C1C)
val SuccessGreenBg = Color(0xFFE7F6EC)
val SuccessGreenText = Color(0xFF166534)

private val LightColors = lightColorScheme(
    primary = MedicalTeal,
    onPrimary = Color.White,
    primaryContainer = MedicalTealContainer,
    onPrimaryContainer = MedicalTealDark,
    secondary = AiIndigo,
    onSecondary = Color.White,
    secondaryContainer = AiIndigoBg,
    onSecondaryContainer = AiIndigoText,
    tertiary = MintAccent,
    onTertiary = Color.White,
    background = SoftSurface,
    surface = Color.White,
    onSurface = Color(0xFF162124),
    surfaceVariant = Color(0xFFE7EFF1),
    onSurfaceVariant = Color(0xFF425458),
    error = DangerRedText
)

@Composable
fun RoshetaReaderTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        content = content
    )
}

package app.montaj.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Ember = Color(0xFFFF7A45)
val Gold = Color(0xFFFFC24B)
val Ink = Color(0xFF0E0E12)
val Panel = Color(0xFF17171D)
val PanelHigh = Color(0xFF22222A)
val Muted = Color(0xFF9A9AA6)
val ClaudeTint = Color(0xFFD97757)

private val scheme = darkColorScheme(
    primary = Ember,
    onPrimary = Color.Black,
    secondary = Gold,
    onSecondary = Color.Black,
    tertiary = ClaudeTint,
    background = Ink,
    onBackground = Color(0xFFF2F2F5),
    surface = Panel,
    onSurface = Color(0xFFF2F2F5),
    surfaceVariant = PanelHigh,
    onSurfaceVariant = Muted,
    surfaceContainer = Panel,
    surfaceContainerHigh = PanelHigh,
    outline = Color(0xFF3A3A44),
)

private val type = Typography(
    headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
)

@Composable
fun MontajTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = scheme,
        typography = type,
        shapes = Shapes(
            small = RoundedCornerShape(10.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(24.dp),
        ),
        content = content,
    )
}

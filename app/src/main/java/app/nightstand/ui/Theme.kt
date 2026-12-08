package app.nightstand.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** Accent colours for the clock faces (index stored in settings). */
val AccentColors = listOf(
    Color(0xFFF4F4F6), // White
    Color(0xFFFF5A4E), // Red
    Color(0xFFFFA24C), // Orange
    Color(0xFFFFD84D), // Yellow
    Color(0xFF4ADE80), // Green
    Color(0xFF5EEAD4), // Teal
    Color(0xFF60A5FA), // Blue
    Color(0xFFA78BFA), // Violet
    Color(0xFFF472B6), // Pink
)

val AccentNames = listOf("White", "Red", "Orange", "Yellow", "Green", "Teal", "Blue", "Violet", "Pink")

/** Two-colour gradients for the "Float" clock. */
val FloatPalettes: List<List<Color>> = listOf(
    listOf(Color(0xFFFF7A59), Color(0xFFFFC15E)), // Sunset
    listOf(Color(0xFF3BA4FF), Color(0xFF52E5C7)), // Ocean
    listOf(Color(0xFFF472B6), Color(0xFFA78BFA)), // Bloom
    listOf(Color(0xFFA3E635), Color(0xFF22C55E)), // Lime
    listOf(Color(0xFFFF4D4D), Color(0xFFFF9F43)), // Ember
    listOf(Color(0xFFFFFFFF), Color(0xFFB8B8C0)), // Mono
)

val FloatPaletteNames = listOf("Sunset", "Ocean", "Bloom", "Lime", "Ember", "Mono")

val CardColor = Color(0xFF141417)
val CardColorHigh = Color(0xFF1D1D21)
val Dim = Color(0xFF9A9AA4)
val Faint = Color(0xFF5C5C64)

fun accentFor(index: Int): Color = AccentColors[index.coerceIn(0, AccentColors.lastIndex)]

fun floatPaletteFor(index: Int): List<Color> = FloatPalettes[index.coerceIn(0, FloatPalettes.lastIndex)]

private val BaseType = Typography()

/** Default text style without Material's fixed 24sp line height, so big and small text both sit right. */
private val NightstandType = BaseType.copy(
    bodyLarge = BaseType.bodyLarge.copy(lineHeight = TextUnit.Unspecified, letterSpacing = 0.sp),
    bodyMedium = BaseType.bodyMedium.copy(lineHeight = TextUnit.Unspecified, letterSpacing = 0.sp),
    bodySmall = BaseType.bodySmall.copy(lineHeight = TextUnit.Unspecified, letterSpacing = 0.sp),
)

@Composable
fun NightstandTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        typography = NightstandType,
        colorScheme = darkColorScheme(
            primary = Color(0xFFF2F2F5),
            onPrimary = Color(0xFF0B0B0D),
            primaryContainer = Color(0xFF2A2A30),
            onPrimaryContainer = Color(0xFFF2F2F5),
            secondary = Color(0xFF7CC4FF),
            background = Color(0xFF0B0B0D),
            onBackground = Color(0xFFF2F2F5),
            surface = Color(0xFF141417),
            onSurface = Color(0xFFF2F2F5),
            surfaceVariant = Color(0xFF1E1E23),
            onSurfaceVariant = Color(0xFFA9A9B3),
            outline = Color(0xFF3A3A42),
        ),
        content = content,
    )
}

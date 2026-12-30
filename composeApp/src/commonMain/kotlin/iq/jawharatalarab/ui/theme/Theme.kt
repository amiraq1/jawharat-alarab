package iq.jawharatalarab.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val GoldAccent = Color(0xFFC69C53)
val CharcoalInk = Color(0xFF171717)
val WarmSurface = Color(0xFFFAF8F5)
val CardSurface = Color(0xFFFFFFFF)
val MutedStone = Color(0xFF78716C)
val EmeraldOk = Color(0xFF059669)

private val JawharatColorScheme = lightColorScheme(
    primary = CharcoalInk,
    onPrimary = Color(0xFFFDE68A),
    secondary = GoldAccent,
    onSecondary = CharcoalInk,
    background = WarmSurface,
    onBackground = CharcoalInk,
    surface = CardSurface,
    onSurface = CharcoalInk
)

@Composable
fun JawharatAlArabTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = JawharatColorScheme,
        content = content
    )
}

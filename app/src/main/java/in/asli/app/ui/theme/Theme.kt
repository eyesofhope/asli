@file:OptIn(ExperimentalTextApi::class)

package `in`.asli.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import `in`.asli.app.R
import `in`.asli.core.Risk
import `in`.asli.core.Verdict

private fun family(res: Int, vararg weights: Int) = FontFamily(
    weights.map { Font(res, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) }
)

val Display = family(R.font.bricolage, 600, 700, 800)
val Body = family(R.font.instrument, 400, 500, 600, 700)

private val Light = lightColorScheme(
    primary = Color(0xFF17150F), onPrimary = Color(0xFFF6F3EC),
    background = Color(0xFFF6F3EC), onBackground = Color(0xFF17150F),
    surface = Color(0xFFF6F3EC), onSurface = Color(0xFF17150F),
    surfaceVariant = Color(0xFFECE7DA), onSurfaceVariant = Color(0xFF5E594D),
    surfaceContainerLow = Color(0xFFFFFDF8), surfaceContainer = Color(0xFFFFFDF8),
    surfaceContainerHigh = Color(0xFFFFFDF8), surfaceContainerHighest = Color(0xFFECE7DA),
    secondaryContainer = Color(0xFFE5DFCF), onSecondaryContainer = Color(0xFF17150F),
    outline = Color(0xFF8B8576), outlineVariant = Color(0xFFD8D2C2),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFEFEBE0), onPrimary = Color(0xFF131311),
    background = Color(0xFF131311), onBackground = Color(0xFFEFEBE0),
    surface = Color(0xFF131311), onSurface = Color(0xFFEFEBE0),
    surfaceVariant = Color(0xFF26241F), onSurfaceVariant = Color(0xFFB0AA9A),
    surfaceContainerLow = Color(0xFF1C1B18), surfaceContainer = Color(0xFF1C1B18),
    surfaceContainerHigh = Color(0xFF23211D), surfaceContainerHighest = Color(0xFF2C2A24),
    secondaryContainer = Color(0xFF34312A), onSecondaryContainer = Color(0xFFEFEBE0),
    outline = Color(0xFF77725F), outlineVariant = Color(0xFF35322B),
)

private fun display(size: Int, weight: Int = 700, line: Int = size + 4) =
    TextStyle(fontFamily = Display, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp, letterSpacing = (-0.01 * size).sp)

private fun body(size: Int, weight: Int = 400, line: Int = size + 7) =
    TextStyle(fontFamily = Body, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp)

private val Type = Typography(
    displayLarge = display(72, 800, 72), displayMedium = display(48, 800, 50), displaySmall = display(34, 800, 38),
    headlineLarge = display(30), headlineMedium = display(26), headlineSmall = display(22),
    titleLarge = display(20), titleMedium = body(16, 700, 22), titleSmall = body(14, 700, 20),
    bodyLarge = body(16), bodyMedium = body(15, 400, 21), bodySmall = body(13, 400, 18),
    labelLarge = body(14, 600, 20), labelMedium = body(12, 600, 16), labelSmall = body(11, 600, 14),
)

/** Colour is reserved for judgements, so it always means something. All pass contrast with white text. */
val Verdict.colour: Color
    get() = when (this) {
        Verdict.GOOD -> Color(0xFF1E6B45)
        Verdict.OKAY -> Color(0xFF855D00)
        Verdict.LIMIT -> Color(0xFFAD460E)
        Verdict.AVOID -> Color(0xFFA81F1A)
        Verdict.UNKNOWN, Verdict.NOT_RATED -> Color(0xFF575247)
    }

val Risk.colour: Color
    get() = when (this) {
        Risk.HIGH -> Verdict.AVOID.colour
        Risk.MODERATE -> Verdict.LIMIT.colour
        Risk.LIMITED -> Verdict.OKAY.colour
        Risk.LOW -> Verdict.GOOD.colour
        Risk.UNKNOWN -> Verdict.UNKNOWN.colour
    }

@Composable
fun AsliTheme(content: @Composable () -> Unit) {
    val colours = if (isSystemInDarkTheme()) Dark else Light
    MaterialTheme(colorScheme = colours, typography = Type) {
        // MaterialTheme alone leaves LocalContentColor at black; screens paint their own background,
        // so without this every unstyled heading stays black in dark mode.
        CompositionLocalProvider(LocalContentColor provides colours.onBackground, content = content)
    }
}

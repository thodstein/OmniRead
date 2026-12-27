package com.omniread.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * OmniRead Editorial Book Design tokens.
 * Deliberately independent from any other project's palette: paper, ink, sepia, OLED and E-Ink monochrome.
 */
@Immutable
data class EditorialPalette(
    val name: String,
    val paper: Color,
    val ink: Color,
    val inkSoft: Color,
    val accent: Color,
    val accentSoft: Color,
    val rule: Color,
    val surfaceAlt: Color,
    val isMonochrome: Boolean = false,
)

object EditorialTokens {
    val Paper =
        EditorialPalette(
            name = "Бумага",
            paper = Color(0xFFF7F3EA),
            ink = Color(0xFF1C1A17),
            inkSoft = Color(0xFF5B554C),
            accent = Color(0xFF7A2E1D),
            accentSoft = Color(0xFFEADFD2),
            rule = Color(0xFFD9D0C0),
            surfaceAlt = Color(0xFFF0EADD),
        )
    val Sepia =
        EditorialPalette(
            name = "Сепия",
            paper = Color(0xFFF3E6CE),
            ink = Color(0xFF2B2116),
            inkSoft = Color(0xFF6A573F),
            accent = Color(0xFF8A4B1F),
            accentSoft = Color(0xFFE7D3B3),
            rule = Color(0xFFD5C09C),
            surfaceAlt = Color(0xFFEDDDBF),
        )
    val Oled =
        EditorialPalette(
            name = "OLED",
            paper = Color(0xFF000000),
            ink = Color(0xFFE8E4DA),
            inkSoft = Color(0xFFA39E93),
            accent = Color(0xFFD8A25E),
            accentSoft = Color(0xFF231D14),
            rule = Color(0xFF2A2824),
            surfaceAlt = Color(0xFF0D0C0A),
        )
    val EInk =
        EditorialPalette(
            name = "E-Ink",
            paper = Color(0xFFFFFFFF),
            ink = Color(0xFF000000),
            inkSoft = Color(0xFF000000),
            accent = Color(0xFF000000),
            accentSoft = Color(0xFFFFFFFF),
            rule = Color(0xFF000000),
            surfaceAlt = Color(0xFFFFFFFF),
            isMonochrome = true,
        )
    val all = listOf(Paper, Sepia, Oled, EInk)

    /** E-Ink Turbo: hard rule set — monochrome only, zero motion. Asserted by unit tests. */
    const val EINK_BORDER_DP = 1
    const val EINK_CORNER_DP = 0
    const val EINK_ANIMATIONS_ENABLED = false
}

val LocalEditorialPalette = staticCompositionLocalOf { EditorialTokens.Paper }
val LocalEInkMode = staticCompositionLocalOf { false }

object EditorialType {
    val display =
        TextStyle(
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 30.sp,
            lineHeight = 36.sp,
            letterSpacing = (-0.2).sp,
        )
    val title = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp)
    val body = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = 17.sp, lineHeight = 28.sp)
    val reading = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = 20.sp, lineHeight = 33.sp)
    val label =
        TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            letterSpacing = 0.4.sp,
        )
    val caption =
        TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Normal,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.3.sp,
        )
    val mono = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 19.sp)
}

private fun Typography.editorial(): Typography =
    copy(
        displaySmall = EditorialType.display,
        headlineSmall = EditorialType.title,
        titleLarge = EditorialType.title,
        bodyLarge = EditorialType.body,
        bodyMedium = EditorialType.body.copy(fontSize = 15.sp, lineHeight = 23.sp),
        labelLarge = EditorialType.label,
        labelMedium = EditorialType.label,
        labelSmall = EditorialType.caption,
    )

@Composable
fun OmniReadTheme(
    einkMode: Boolean = false,
    palette: EditorialPalette? = null,
    content: @Composable () -> Unit,
) {
    // E-Ink Turbo forces the monochrome palette whenever the mode is on.
    val p = if (einkMode) EditorialTokens.EInk else (palette ?: if (isSystemInDarkTheme()) EditorialTokens.Oled else EditorialTokens.Paper)
    val scheme =
        if (p.paper.luminance() < 0.5f && !p.isMonochrome) {
            darkColorScheme(
                primary = p.accent,
                onPrimary = p.paper,
                background = p.paper,
                onBackground = p.ink,
                surface = p.paper,
                onSurface = p.ink,
                surfaceVariant = p.surfaceAlt,
                onSurfaceVariant = p.inkSoft,
                outline = p.rule,
                secondary = p.accent,
                onSecondary = p.paper,
            )
        } else {
            lightColorScheme(
                primary = p.accent,
                onPrimary = p.paper,
                background = p.paper,
                onBackground = p.ink,
                surface = p.paper,
                onSurface = p.ink,
                surfaceVariant = p.surfaceAlt,
                onSurfaceVariant = p.inkSoft,
                outline = p.rule,
                secondary = p.accent,
                onSecondary = p.paper,
            )
        }
    val typo = MaterialTheme.typography.editorial()
    CompositionLocalProvider(LocalEditorialPalette provides p, LocalEInkMode provides einkMode) {
        MaterialTheme(colorScheme = scheme, typography = typo, content = content)
    }
}

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

/** Spacing unit: editorial layouts breathe in multiples of 4dp, with 24dp page margins. */
object EditorialSpace {
    val page = 24.dp
    val gutter = 16.dp
    val tight = 8.dp
}

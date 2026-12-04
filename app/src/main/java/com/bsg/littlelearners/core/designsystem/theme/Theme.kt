package com.bsg.littlelearners.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsg.littlelearners.R
import com.bsg.littlelearners.domain.model.AppLanguage

// ----------------------------------------------------------------------------- colours

/** Bright, warm, high-contrast palette (all text colours meet WCAG AA on their containers). */
object LLColors {
    val Sunshine = Color(0xFFFFC93C)
    val Tangerine = Color(0xFFFF8A3D)
    val Berry = Color(0xFFE5487A)
    val Sky = Color(0xFF3FA9F5)
    val Leaf = Color(0xFF4CB963)
    val Grape = Color(0xFF8E5CD9)
    val Cream = Color(0xFFFFF8EC)
    val Ink = Color(0xFF2B2140)
    val OwlBrown = Color(0xFF8A5A3B)
    val OwlBelly = Color(0xFFF3D9B1)
    val Correct = Color(0xFF2E9E4F)
    val Encourage = Color(0xFFF08A24)
    val Unclear = Color(0xFF5B7BD6)
}

private val ColorScheme = lightColorScheme(
    primary = Color(0xFFE56A12),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE1C7),
    onPrimaryContainer = Color(0xFF4A1E00),
    secondary = Color(0xFF1F7FC4),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5ECFF),
    onSecondaryContainer = Color(0xFF00304F),
    tertiary = Color(0xFF2E8B47),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD3F5DC),
    onTertiaryContainer = Color(0xFF00391A),
    background = LLColors.Cream,
    onBackground = LLColors.Ink,
    surface = Color(0xFFFFFCF6),
    onSurface = LLColors.Ink,
    surfaceVariant = Color(0xFFF6E8D6),
    onSurfaceVariant = Color(0xFF5A4A3C),
    surfaceContainer = Color(0xFFFFF3E2),
    surfaceContainerHigh = Color(0xFFFCEBD5),
    surfaceContainerHighest = Color(0xFFF8E3C8),
    error = Color(0xFFC62E3A),
    errorContainer = Color(0xFFFFDAD8),
    onErrorContainer = Color(0xFF410006),
    outline = Color(0xFFA48F7B),
)

fun colorFromHex(hex: String?, fallback: Color = LLColors.Sky): Color = runCatching {
    Color(android.graphics.Color.parseColor(hex))
}.getOrDefault(fallback)

// ----------------------------------------------------------------------------- typography

@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int, weight: Int) = Font(
    resId = res,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val FredokaFamily = FontFamily(
    variable(R.font.fredoka, 400), variable(R.font.fredoka, 500),
    variable(R.font.fredoka, 600), variable(R.font.fredoka, 700),
)

val NastaliqFamily = FontFamily(
    variable(R.font.noto_nastaliq_urdu, 400), variable(R.font.noto_nastaliq_urdu, 500),
    variable(R.font.noto_nastaliq_urdu, 600), variable(R.font.noto_nastaliq_urdu, 700),
)

/**
 * Nastaliq is a tall, diagonal script: it needs ~1.9x line height and font padding, or the
 * descenders/dots are clipped.
 */
private val urduPlatform = PlatformTextStyle(includeFontPadding = true)
private val urduLineHeight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

fun TextStyle.asUrdu(): TextStyle = copy(
    fontFamily = NastaliqFamily,
    lineHeight = (fontSize.value * 1.9f).sp.takeIf { fontSize != TextUnit.Unspecified } ?: 1.9.em,
    platformStyle = urduPlatform,
    lineHeightStyle = urduLineHeight,
)

private fun base(size: Int, weight: FontWeight, lineHeight: Int) =
    TextStyle(fontFamily = FredokaFamily, fontWeight = weight, fontSize = size.sp, lineHeight = lineHeight.sp)

/** Large type for small children: body text starts at 18sp. */
private val EnglishTypography = Typography(
    displayLarge = base(64, FontWeight.Bold, 72),
    displayMedium = base(52, FontWeight.Bold, 60),
    displaySmall = base(40, FontWeight.Bold, 48),
    headlineLarge = base(34, FontWeight.Bold, 42),
    headlineMedium = base(28, FontWeight.SemiBold, 36),
    headlineSmall = base(24, FontWeight.SemiBold, 32),
    titleLarge = base(22, FontWeight.SemiBold, 28),
    titleMedium = base(19, FontWeight.Medium, 26),
    titleSmall = base(17, FontWeight.Medium, 24),
    bodyLarge = base(19, FontWeight.Normal, 27),
    bodyMedium = base(17, FontWeight.Normal, 24),
    bodySmall = base(15, FontWeight.Normal, 21),
    labelLarge = base(18, FontWeight.SemiBold, 24),
    labelMedium = base(15, FontWeight.Medium, 20),
    labelSmall = base(13, FontWeight.Medium, 18),
)

private val UrduTypography = with(EnglishTypography) {
    Typography(
        displayLarge = displayLarge.asUrdu(), displayMedium = displayMedium.asUrdu(), displaySmall = displaySmall.asUrdu(),
        headlineLarge = headlineLarge.asUrdu(), headlineMedium = headlineMedium.asUrdu(), headlineSmall = headlineSmall.asUrdu(),
        titleLarge = titleLarge.asUrdu(), titleMedium = titleMedium.asUrdu(), titleSmall = titleSmall.asUrdu(),
        bodyLarge = bodyLarge.asUrdu(), bodyMedium = bodyMedium.asUrdu(), bodySmall = bodySmall.asUrdu(),
        labelLarge = labelLarge.asUrdu(), labelMedium = labelMedium.asUrdu(), labelSmall = labelSmall.asUrdu(),
    )
}

/** True if [text] contains Arabic-script letters (Urdu). */
fun isArabicScript(text: String): Boolean = text.any { it.code in 0x0600..0x06FF || it.code in 0xFB50..0xFDFF || it.code in 0xFE70..0xFEFF }

/** Picks Nastaliq for Urdu text and Fredoka otherwise, whatever the UI language is. */
fun TextStyle.forText(text: String): TextStyle = when {
    isArabicScript(text) -> if (fontFamily == NastaliqFamily) this else asUrdu()
    fontFamily == NastaliqFamily -> copy(fontFamily = FredokaFamily, lineHeight = (fontSize.value * 1.25f).sp, platformStyle = null, lineHeightStyle = null)
    else -> this
}

// ----------------------------------------------------------------------------- shapes & spacing

private val ChildShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(32.dp),
    extraLarge = RoundedCornerShape(40.dp),
)

@Immutable
data class Dimens(
    /** Minimum touch target for children (well above the 48dp guideline). */
    val childTouchTarget: androidx.compose.ui.unit.Dp = 72.dp,
    val screenPadding: androidx.compose.ui.unit.Dp = 20.dp,
)

val LocalDimens = staticCompositionLocalOf { Dimens() }
val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.EN }

@Composable
fun LittleLearnersTheme(language: AppLanguage = AppLanguage.EN, content: @Composable () -> Unit) {
    // Dynamic colour is intentionally not used: the cartoon palette is part of the product.
    MaterialTheme(
        colorScheme = ColorScheme,
        typography = if (language == AppLanguage.UR) UrduTypography else EnglishTypography,
        shapes = ChildShapes,
        content = content,
    )
}

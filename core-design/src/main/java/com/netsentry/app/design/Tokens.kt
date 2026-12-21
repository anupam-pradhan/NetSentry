package com.netsentry.app.design

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class NetSentryColors(
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val outline: Color,
    val text: Color,
    val muted: Color,
    /** Ember orange: the one main colour. Fills only (the main button on a screen, progress). */
    val primary: Color,
    val onPrimary: Color,
    /** The accent as text, strokes and icons: burnt orange on light, soft ember on dark. */
    val accentInk: Color,
    val blocked: Color,
    val onBlocked: Color,
    val warning: Color,
    /**
     * Categorical hues for identity (countries, stat squares, illustrations), in fixed order. Kept clear of
     * the status colours (ember, blocked rose, warning gold): cool hues only. Validated with the
     * dataviz six-checks script on both surfaces. Graphics only: text stays in text tokens.
     */
    val palette: List<Color>,
    val isDark: Boolean,
)

// The palette comes from the brand mark, an eye at sunset: plum night for surfaces, warm paper for
// text, ember orange for the main action, rose for what was blocked, gold for warnings.
// Every text colour passes 4.5:1 on every surface (ContrastTest); docs/design-system.md has the table.
val LightColors = NetSentryColors(
    background = Color(0xFFF8F2F5),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFEFE3EA),
    outline = Color(0xFFDDCDD7),
    text = Color(0xFF24101F),
    muted = Color(0xFF6A5566),
    primary = Color(0xFFFF8A4C),
    onPrimary = Color(0xFF24101F),
    accentInk = Color(0xFFA8380C),
    blocked = Color(0xFFB4123F),
    onBlocked = Color(0xFFFFFFFF),
    warning = Color(0xFF765600),
    palette = listOf(Color(0xFF2F6FD6), Color(0xFF7A4FD8), Color(0xFF0C8A7A), Color(0xFF5B5FC7), Color(0xFF0086A8)),
    isDark = false,
)

val DarkColors = NetSentryColors(
    background = Color(0xFF170D1C),
    surface = Color(0xFF21142A),
    surfaceVariant = Color(0xFF2D1D37),
    outline = Color(0xFF45324E),
    text = Color(0xFFF8EFF3),
    muted = Color(0xFFBBAABF),
    primary = Color(0xFFFF8A4C),
    onPrimary = Color(0xFF1F0E1B),
    accentInk = Color(0xFFFF9D66),
    blocked = Color(0xFFFF6384),
    onBlocked = Color(0xFF1F0E1B),
    warning = Color(0xFFF2C14E),
    palette = listOf(Color(0xFF5B9BF0), Color(0xFFA78BFA), Color(0xFF4FD1B5), Color(0xFF8F9BFF), Color(0xFF38BDE0)),
    isDark = true,
)

/** The two ends of the brand's sunset. Used as a gradient in one place only: the eye (and the launcher icon). */
val SunsetOrange = Color(0xFFFF8A3D)
val SunsetRose = Color(0xFFF0386B)

/** All fonts are bundled variable TTFs in res/font (SIL OFL 1.1): no downloadable fonts, no network. */
private fun manrope(weight: Int) =
    Font(R.font.manrope, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

/** Manrope: the UI face. Open, geometric-humanist, very legible at small sizes. */
val Manrope = FontFamily(manrope(400), manrope(500), manrope(600), manrope(700), manrope(800))

/**
 * Barlow Condensed: the numeral face. Tall, tight figures in the manner of road signs and gate counters, for
 * every big number (counts, data, speeds). Digits are universal, so it works in all the app's languages.
 */
val Numerals = FontFamily(
    Font(R.font.barlow_condensed_medium, FontWeight.Medium),
    Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
)

@Immutable
data class NetSentryType(
    val display: TextStyle,
    val headline: TextStyle,
    val title: TextStyle,
    val body: TextStyle,
    val label: TextStyle,
    /** Small print for metadata under a value or a title. Sentence case, never capitals. */
    val caption: TextStyle,
)

val NetSentryTypography = NetSentryType(
    display = TextStyle(
        fontFamily = Numerals,
        fontWeight = FontWeight.SemiBold,
        fontSize = 64.sp,
        lineHeight = 64.sp,
        letterSpacing = (-0.5).sp,
    ),
    headline = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.5).sp,
    ),
    title = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.15).sp,
    ),
    body = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 23.sp),
    label = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.1.sp,
    ),
    caption = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp,
    ),
)

/** A big number in the numeral face at [size] sp, with tabular figures so it doesn't jitter as digits change. */
fun figure(size: Int) = TextStyle(
    fontFamily = Numerals,
    fontWeight = FontWeight.SemiBold,
    fontSize = size.sp,
    lineHeight = (size + 2).sp,
    fontFeatureSettings = "tnum",
)

/** Tabular figures, so counters don't jitter as digits change. Use on every number. */
fun TextStyle.tabular() = copy(fontFeatureSettings = "tnum")

/** 4dp grid with a tighter large end: dense, instrument-like layouts. */
object Spacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 20.dp
    val xxl = 28.dp
}

/** Soft corners that follow the eye's curves: small for inputs and badges, large for panels and sheets. */
object Radii {
    val small = 10.dp // inputs, badges, app icons
    val medium = 16.dp // buttons, tiles
    val large = 26.dp // panels, sheets
}

object Motion {
    val Emphasized = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)
    const val SHORT = 150
    const val MEDIUM = 200
    const val LONG = 320
    const val COUNT_UP = 600
    const val STAGGER = 30
    const val STAGGER_ITEMS = 6

    fun <T> emphasized(durationMillis: Int = MEDIUM, delayMillis: Int = 0): FiniteAnimationSpec<T> =
        tween(durationMillis, delayMillis, Emphasized)

    /** Press feel for buttons and the switch thumb. */
    fun <T> press(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.72f, stiffness = 650f)
}

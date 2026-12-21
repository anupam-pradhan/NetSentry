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
    /** Teal: the one main colour. Fills only (buttons, pills, switch track, power button). */
    val primary: Color,
    val onPrimary: Color,
    /** The accent as text, strokes and icons on the background: deep teal on light (bright teal vanishes there), teal on dark. */
    val accentInk: Color,
    val blocked: Color,
    val onBlocked: Color,
    val warning: Color,
    /**
     * Categorical hues for identity (countries, stat squares, illustrations), in fixed order. Kept clear of
     * the status colours (protected green, blocked vermilion, warning amber). Validated with the
     * dataviz six-checks script on both surfaces. Graphics only: text stays in text tokens.
     */
    val palette: List<Color>,
    val isDark: Boolean,
)

// Light muted/blocked/warning are darkened so they pass 4.5:1 as text on every surface; teal is
// fill-only on light (1.1:1 against the background), so text-weight accents use accentInk.
// ContrastTest guards this; docs/design-system.md has the table.
val LightColors = NetSentryColors(
    background = Color(0xFFF1F4F6),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE4E9EC),
    outline = Color(0xFFCFD7DC),
    text = Color(0xFF0F1419),
    muted = Color(0xFF56606A),
    primary = Color(0xFF3FE0C5),
    onPrimary = Color(0xFF0F1419),
    accentInk = Color(0xFF00695A),
    blocked = Color(0xFFB9391F),
    onBlocked = Color(0xFFFFFFFF),
    warning = Color(0xFF876000),
    palette = listOf(Color(0xFF2E6BD1), Color(0xFFC2408A), Color(0xFFA8651A), Color(0xFF6E4FD8), Color(0xFF0093AE)),
    isDark = false,
)

val DarkColors = NetSentryColors(
    background = Color(0xFF0B0F14),
    surface = Color(0xFF141A21),
    surfaceVariant = Color(0xFF1E252D),
    outline = Color(0xFF2A323B),
    text = Color(0xFFEEF2F5),
    muted = Color(0xFF95A0AA),
    primary = Color(0xFF3FE0C5),
    onPrimary = Color(0xFF0B0F14),
    accentInk = Color(0xFF3FE0C5),
    blocked = Color(0xFFFF6B4A),
    onBlocked = Color(0xFF0B0F14),
    warning = Color(0xFFF2BC45),
    palette = listOf(Color(0xFF4A86E3), Color(0xFFD55B9F), Color(0xFFBB772B), Color(0xFF8A73EA), Color(0xFF15A5C0)),
    isDark = true,
)

/** All fonts are bundled variable TTFs in res/font (SIL OFL 1.1): no downloadable fonts, no network. */
private fun manrope(weight: Int) =
    Font(R.font.manrope, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

/** Manrope: the UI face. Open, geometric-humanist, very legible at small sizes. */
val Manrope = FontFamily(manrope(400), manrope(500), manrope(600), manrope(700), manrope(800))

private fun grotesk(weight: Int) =
    Font(R.font.space_grotesk, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

/** Space Grotesk: the technical display face for big numbers, screen titles and highlighted words. */
val Grotesk = FontFamily(grotesk(400), grotesk(500), grotesk(600), grotesk(700))

@Immutable
data class NetSentryType(
    val display: TextStyle,
    val headline: TextStyle,
    val title: TextStyle,
    val body: TextStyle,
    val label: TextStyle,
    /** Small, wide-tracked uppercase for section labels and metadata. */
    val caption: TextStyle,
)

val NetSentryTypography = NetSentryType(
    display = TextStyle(
        fontFamily = Grotesk,
        fontWeight = FontWeight.SemiBold,
        fontSize = 46.sp,
        lineHeight = 50.sp,
        letterSpacing = (-1.2).sp,
    ),
    headline = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.4).sp,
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
        fontWeight = FontWeight.Bold,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.4.sp,
    ),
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

/** Tight, technical corners: nothing pill-shaped except status dots. */
object Radii {
    val small = 6.dp // chips, inputs, badges
    val medium = 12.dp // buttons, cards
    val large = 20.dp // sheets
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

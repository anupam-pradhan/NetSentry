package com.netsentry.app.design

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp

/**
 * The display face for screen titles and a few key words: Space Grotesk SemiBold (SIL OFL 1.1, bundled).
 * Kept under the name `Pixel` so existing call sites compile unchanged.
 */
val Pixel = FontFamily(
    Font(R.font.space_grotesk, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
)

/**
 * "Signal" gradient for display text: teal into cyan into a cool indigo, the NetSentry spectrum.
 * Deeper tones on the light theme so every stop keeps 4.5:1 on the light surfaces.
 */
@Composable
fun displayGradient(): Brush {
    val colors = if (NetSentry.colors.isDark) {
        listOf(Color(0xFF3FE0C5), Color(0xFF5CC8F2), Color(0xFF9AA8FF))
    } else {
        listOf(Color(0xFF00695A), Color(0xFF0A6A93), Color(0xFF3F4FBF))
    }
    return remember(colors) { Brush.linearGradient(colors) }
}

/** A screen's title in the display face with the signal gradient. */
@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier,
        style = NetSentry.type.headline.copy(
            fontFamily = Pixel,
            fontWeight = FontWeight.SemiBold,
            fontSize = 30.sp,
            lineHeight = 36.sp,
            letterSpacing = (-0.6).sp,
            brush = displayGradient(),
        ),
    )
}

/**
 * Text where words wrapped in asterisks (*like this*) are set in the display face with the gradient, for
 * the one or two words in a sentence that carry it. The asterisks are removed.
 */
@Composable
fun highlighted(text: String): AnnotatedString {
    val brush = displayGradient()
    return remember(text, brush) {
        buildAnnotatedString {
            text.split('*').forEachIndexed { i, part ->
                if (i % 2 == 1) withStyle(SpanStyle(fontFamily = Pixel, brush = brush)) { append(part) } else append(part)
            }
        }
    }
}

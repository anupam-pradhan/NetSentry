package com.netsentry.app.design

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * The brand's sunset, orange into rose, top-start to bottom-end as on the launcher icon. For the eye and
 * the launch intro only: everything else is flat colour.
 */
@Composable
fun displayGradient(): Brush = remember { Brush.linearGradient(listOf(SunsetOrange, SunsetRose)) }

/** The sunset across a box of [width] x [height] px, for drawing code. */
fun sunsetBrush(width: Float, height: Float): Brush =
    Brush.linearGradient(listOf(SunsetOrange, SunsetRose), Offset(0f, 0f), Offset(width, height))

/** A screen's title: large, heavy, plain ink. The page's one big line of words. */
@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier,
        style = NetSentry.type.headline.copy(
            fontWeight = FontWeight.ExtraBold,
            fontSize = 32.sp,
            lineHeight = 38.sp,
            letterSpacing = (-0.8).sp,
        ),
        color = NetSentry.colors.text,
    )
}

/**
 * Strings may still mark a word with asterisks (*like this*) from the earlier design; the marks are
 * dropped and the sentence is set plain, so a headline reads as one line of thought.
 */
@Composable
fun highlighted(text: String): AnnotatedString = remember(text) { AnnotatedString(text.replace("*", "")) }

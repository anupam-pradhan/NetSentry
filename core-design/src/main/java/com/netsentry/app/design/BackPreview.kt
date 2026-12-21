package com.netsentry.app.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/**
 * How far a predictive back gesture has travelled (0..1) and from which edge. Fed by a
 * PredictiveBackHandler (see feature-premium's `PredictiveBack`), drawn by [backPreview].
 */
@Stable
class BackProgress {
    var value by mutableFloatStateOf(0f)
    var fromStart by mutableStateOf(true)
}

/**
 * The screen under a back gesture shrinks a little, rounds its corners and leans toward the edge
 * the finger came from, so the user sees where Back leads before letting go. Graphics layer only:
 * no relayout. Without motion, the screen stays still and Back simply completes.
 */
@Composable
fun Modifier.backPreview(progress: BackProgress): Modifier {
    if (NetSentry.reduceMotion) return this
    return graphicsLayer {
        val t = progress.value
        if (t == 0f) return@graphicsLayer
        val s = 1f - BACK_SCALE * t
        scaleX = s
        scaleY = s
        translationX = (if (progress.fromStart) 1f else -1f) * BACK_SHIFT.toPx() * t
        shape = RoundedCornerShape(Radii.large * t * 2)
        clip = true
    }
}

/**
 * The bar at the top of every drill-down screen: a mirrored back arrow and where Back leads,
 * one 48dp target.
 */
@Composable
fun BackBar(parent: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val c = NetSentry.colors
    val back = stringResource(R.string.nav_back)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(Radii.medium))
            .pressClick(onClickLabel = back, onClick = onBack),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        Icon(painterResource(R.drawable.ph_arrow_left), back, Modifier.size(20.dp), tint = c.text)
        Text(parent.uppercase(), style = NetSentry.type.caption, color = c.muted, maxLines = 1)
    }
}

private const val BACK_SCALE = 0.08f
private val BACK_SHIFT = 16.dp

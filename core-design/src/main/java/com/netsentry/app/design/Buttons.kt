package com.netsentry.app.design

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class ButtonKind { Primary, Tonal, Destructive, Text }

/**
 * Squared-off instrument button: 50dp tall (48dp for [ButtonKind.Text]), 12dp corners, flat.
 * Tonal and destructive kinds carry a 1dp hairline instead of a heavy fill. Press feel: a 0.97
 * spring scale, the scan indication and a light haptic.
 */
@Composable
fun NetSentryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Primary,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
) {
    val c = NetSentry.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !NetSentry.reduceMotion) 0.97f else 1f,
        animationSpec = Motion.press(),
        label = "press",
    )
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(Radii.medium)
    val fill = when (kind) {
        ButtonKind.Primary -> c.primary
        ButtonKind.Tonal -> c.surfaceVariant
        ButtonKind.Destructive, ButtonKind.Text -> Color.Transparent
    }
    val content = when (kind) {
        ButtonKind.Primary -> c.onPrimary
        ButtonKind.Tonal -> c.text
        ButtonKind.Destructive -> c.blocked
        ButtonKind.Text -> c.accentInk
    }
    val border = when (kind) {
        ButtonKind.Destructive -> BorderStroke(1.dp, c.blocked)
        ButtonKind.Tonal -> BorderStroke(1.dp, c.outline)
        else -> null
    }

    Row(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else DISABLED_ALPHA
            }
            .heightIn(min = if (kind == ButtonKind.Text) 48.dp else 50.dp)
            .clip(shape)
            .background(fill)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .clickable(source, indication = remember(content) { glow(content) }, enabled = enabled, role = Role.Button) {
                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            }
            .padding(horizontal = if (kind == ButtonKind.Text) Spacing.m else Spacing.l + Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.size(18.dp), tint = content)
        Text(
            text,
            style = NetSentry.type.body.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp),
            color = content,
        )
    }
}

internal const val DISABLED_ALPHA = 0.38f

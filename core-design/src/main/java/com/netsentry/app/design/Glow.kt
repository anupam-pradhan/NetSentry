package com.netsentry.app.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Indication
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.max

/**
 * NetSentry's touch feedback, "scan": a flat tonal wash over the pressed element plus a thin ring that
 * sweeps out from the finger like a sonar ping and thins as it travels. Fades on release.
 * Installed as the theme's default indication, so every `clickable` gets it. (Name kept for call sites.)
 */
fun glow(color: Color): Indication = GlowIndication(color)

private class GlowIndication(private val color: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = GlowNode(interactionSource, color)
    override fun equals(other: Any?) = other is GlowIndication && other.color == color
    override fun hashCode() = color.hashCode()
}

private class GlowNode(private val source: InteractionSource, private val color: Color) : Modifier.Node(), DrawModifierNode {
    private val spread = Animatable(0f)
    private val strength = Animatable(0f)
    private var origin = Offset.Unspecified

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        origin = interaction.pressPosition
                        launch { strength.snapTo(1f) }
                        launch {
                            spread.snapTo(0f)
                            spread.animateTo(1f, tween(SPREAD_MS, easing = Motion.Emphasized))
                        }
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel ->
                        launch { strength.animateTo(0f, tween(FADE_MS, easing = Motion.Emphasized)) }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val a = strength.value
        if (a <= 0f) return
        val o = if (origin.isSpecified) origin else center
        val reach = max(1f, hypot(max(o.x, size.width - o.x), max(o.y, size.height - o.y)) * spread.value)
        val t = spread.value
        clipRect {
            drawRect(color.copy(alpha = WASH_ALPHA * a))
            if (t < 1f) {
                drawCircle(
                    color.copy(alpha = RING_ALPHA * a * (1f - t)),
                    radius = reach,
                    center = o,
                    style = Stroke(width = RING_WIDTH.toPx() * (1f - 0.6f * t)),
                )
            }
        }
    }
}

private const val WASH_ALPHA = 0.10f
private const val RING_ALPHA = 0.55f
private val RING_WIDTH = 2.dp
private const val SPREAD_MS = 520
private const val FADE_MS = 300

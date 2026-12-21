package com.auraplayer.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Apple Liquid Glass (iOS 26 / macOS Tahoe) material tiers.
 *
 * Strictly reserved for the floating navigation & control layer (tab bars, toolbars,
 * sidebars, mini-player pill, and Now Playing control deck). Never apply to content cards
 * and never stack glass inside glass.
 */
enum class LiquidGlassMaterial {
    /** Higher adaptive luminosity for floating tab bars, sidebars, toolbars, and mini-player pills. */
    REGULAR,

    /** High-clarity translucent glass strictly over rich media paired with a calibrated dark scrim. */
    CLEAR
}

/**
 * Concentric corner radius helper: `innerRadius = outerRadius - padding`.
 */
fun concentricInnerRadius(outerRadius: Dp, padding: Dp): Dp =
    (outerRadius - padding).coerceAtLeast(4.dp)

fun concentricInnerShape(outerRadius: Dp, padding: Dp): RoundedCornerShape =
    RoundedCornerShape(concentricInnerRadius(outerRadius, padding))

/**
 * Gentle spring scale modifier on hover and press for floating Liquid Glass controls.
 */
fun Modifier.springInteractiveScale(
    interactionSource: MutableInteractionSource,
    hoverScale: Float = 1.035f,
    pressScale: Float = 0.955f
): Modifier = composed {
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val targetScale = when {
        isPressed -> pressScale
        isHovered -> hoverScale
        else -> 1f
    }
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "liquid_glass_spring_scale"
    )
    this
        .hoverable(interactionSource = interactionSource)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
}

/**
 * Floating Liquid Glass surface with:
 * - Adaptive Regular or Clear translucent material fill
 * - Crisp 1px light rim
 * - Bright top inset highlight + subtle bottom inner reflection
 * - Soft ambient drop shadow
 */
@Composable
fun LiquidGlassSurface(
    shape: Shape,
    modifier: Modifier = Modifier,
    material: LiquidGlassMaterial = LiquidGlassMaterial.REGULAR,
    darkTheme: Boolean = isSystemInDarkTheme(),
    shadowElevation: Dp = if (material == LiquidGlassMaterial.CLEAR) 18.dp else 14.dp,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit
) {
    val topFill: Color
    val bottomFill: Color
    val rimColor: Color
    val topInsetHighlight: Color
    val bottomInnerReflection: Color
    val shadowColor: Color

    when (material) {
        LiquidGlassMaterial.REGULAR -> {
            if (darkTheme) {
                topFill = Color(0xCC2C2E38)
                bottomFill = Color(0xBF1B1D26)
                rimColor = Color.White.copy(alpha = 0.20f)
                topInsetHighlight = Color.White.copy(alpha = 0.32f)
                bottomInnerReflection = Color.White.copy(alpha = 0.08f)
                shadowColor = Color.Black.copy(alpha = 0.48f)
            } else {
                topFill = Color(0xDCF7F8FB)
                bottomFill = Color(0xCCE9EDF5)
                rimColor = Color.White.copy(alpha = 0.78f)
                topInsetHighlight = Color.White.copy(alpha = 0.94f)
                bottomInnerReflection = Color(0xFF0F172A).copy(alpha = 0.08f)
                shadowColor = Color(0xFF0F172A).copy(alpha = 0.16f)
            }
        }

        LiquidGlassMaterial.CLEAR -> {
            topFill = Color(0x701B1D24)
            bottomFill = Color(0x88111319)
            rimColor = Color.White.copy(alpha = 0.28f)
            topInsetHighlight = Color.White.copy(alpha = 0.44f)
            bottomInnerReflection = Color.White.copy(alpha = 0.13f)
            shadowColor = Color.Black.copy(alpha = 0.44f)
        }
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = shadowElevation,
                shape = shape,
                ambientColor = shadowColor,
                spotColor = shadowColor
            )
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(topFill, bottomFill)
                )
            )
            .drawWithContent {
                drawContent()

                val strokePx = 1.dp.toPx()
                val outline = shape.createOutline(size, layoutDirection, this)

                // Bright top inset specular highlight + subtle bottom inner reflection
                val specularBrush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to topInsetHighlight,
                        0.18f to rimColor.copy(alpha = rimColor.alpha * 0.45f),
                        0.82f to Color.Transparent,
                        1.0f to bottomInnerReflection
                    )
                )
                drawOutline(
                    outline = outline,
                    brush = specularBrush,
                    style = Stroke(width = strokePx * 1.4f)
                )

                // Crisp 1px outer light rim
                drawOutline(
                    outline = outline,
                    color = rimColor,
                    style = Stroke(width = strokePx)
                )

                // Subtle specular sheen along top edge for rounded shapes
                if (outline is Outline.Rounded && size.height > 20f) {
                    val topSheenHeight = (size.height * 0.16f).coerceAtMost(14.dp.toPx())
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                topInsetHighlight.copy(alpha = if (material == LiquidGlassMaterial.CLEAR) 0.16f else 0.20f),
                                Color.Transparent
                            ),
                            startY = 0f,
                            endY = topSheenHeight
                        ),
                        topLeft = Offset(strokePx, strokePx),
                        size = Size((size.width - strokePx * 2f).coerceAtLeast(0f), topSheenHeight),
                        cornerRadius = CornerRadius(
                            outline.roundRect.topLeftCornerRadius.x,
                            outline.roundRect.topLeftCornerRadius.y
                        )
                    )
                }
            },
        contentAlignment = contentAlignment,
        content = content
    )
}

/**
 * Interactive control placed INSIDE a Liquid Glass container (uses clean non-glass fill,
 * never stacks glass on glass, with gentle spring hover/press scale).
 */
@Composable
fun GlassInnerControl(
    onClick: () -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    containerColor: Color = Color.Transparent,
    hoverColor: Color = Color.White.copy(alpha = 0.12f),
    enabled: Boolean = true,
    role: Role = Role.Button,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val effectiveBg = when {
        selected -> containerColor
        isHovered && enabled -> hoverColor
        else -> containerColor
    }

    Box(
        modifier = modifier
            .springInteractiveScale(interactionSource = interactionSource)
            .clip(shape)
            .background(effectiveBg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = role,
                onClick = onClick
            ),
        contentAlignment = contentAlignment,
        content = content
    )
}

package com.melih.mycore.ui.components

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.melih.mycore.ui.theme.FluidFrostedGlassSurface
import com.melih.mycore.ui.theme.FluidRollingText
import com.melih.mycore.ui.theme.LocalFluidTilt
import com.melih.mycore.ui.theme.LocalGlassPointer
import com.melih.mycore.ui.theme.OneUiColors
import com.melih.mycore.ui.theme.OneUiMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

private val nextGlassOwnerId = AtomicInteger(1)

private fun lerpRevealFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

private class LiquidSliderDragTarget(
    var frac: Float,
    var overX: Float = 0f,
    var dragY: Float = 0f,
    var velX: Float = 0f,
    var snappedFrac: Float = frac
)

fun Modifier.onScreenBoundsChanged(onBounds: (Rect) -> Unit): Modifier = composed {
    val view = LocalView.current
    val currentOnBounds by rememberUpdatedState(onBounds)
    this.onGloballyPositioned { coords ->
        val winLoc = IntArray(2)
        view.rootView.getLocationOnScreen(winLoc)
        val b = coords.boundsInWindow()
        currentOnBounds(
            Rect(
                left = b.left + winLoc[0],
                top = b.top + winLoc[1],
                right = b.right + winLoc[0],
                bottom = b.bottom + winLoc[1]
            )
        )
    }
}

@Composable
fun OneUiLiquidGlassFullBlur(
    strengthProvider: () -> Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val currentStrengthProvider by rememberUpdatedState(strengthProvider)

    val isActive by remember {
        derivedStateOf { currentStrengthProvider() > 0.004f }
    }

    val cachedBlurs = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Array(15) { r ->
                if (r == 0) null
                else AndroidRenderEffect
                    .createBlurEffect(r.toFloat(), r.toFloat(), Shader.TileMode.CLAMP)
                    .asComposeRenderEffect()
            }
        } else null
    }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = currentStrengthProvider().coerceIn(0f, 1f)
                    if (s > 0.004f && cachedBlurs != null) {
                        val idx = (s * 14f).roundToInt().coerceIn(0, 14)
                        renderEffect = cachedBlurs[idx]
                    } else {
                        renderEffect = null
                    }
                }
        ) {
            content()
        }

        if (isActive) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val s = currentStrengthProvider().coerceIn(0f, 1f)
                if (s > 0.004f) {
                    val w = size.width.coerceAtLeast(1f)
                    val h = size.height.coerceAtLeast(1f)
                    drawRect(
                        brush = Brush.linearGradient(
                            0.0f to Color(0xFFE0F2FE).copy(alpha = 0.09f * s),
                            0.45f to Color.White.copy(alpha = 0.035f * s),
                            1.0f to Color(0xFF0A1628).copy(alpha = 0.12f * s),
                            start = Offset(0f, 0f),
                            end = Offset(w, h)
                        )
                    )
                }
            }
        }
    }
}

@Composable
fun OneUiDiagonalBlurReveal(
    modifier: Modifier = Modifier,
    durationMillis: Int = 560,
    delayMillis: Int = 0,
    exitProgressProvider: () -> Float = { 0f },
    content: @Composable () -> Unit
) {
    val currentExitProvider by rememberUpdatedState(exitProgressProvider)
    val entryAnim = remember { Animatable(0f) }
    val dignifiedEasing = remember { CubicBezierEasing(0.22f, 0.12f, 0.22f, 1.0f) }

    LaunchedEffect(Unit) {
        if (delayMillis > 0) delay(delayMillis.toLong())
        entryAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = durationMillis, easing = dignifiedEasing)
        )
    }

    val cachedBlurs = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Array(13) { r ->
                if (r == 0) null
                else AndroidRenderEffect
                    .createBlurEffect(r.toFloat(), r.toFloat(), Shader.TileMode.CLAMP)
                    .asComposeRenderEffect()
            }
        } else null
    }

    val isEffectActive by remember {
        derivedStateOf {
            val ex = currentExitProvider().coerceIn(0f, 1f)
            val ep = if (ex > 0.001f) minOf(entryAnim.value, 1f - ex) else entryAnim.value
            ep < 0.995f
        }
    }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val ex = currentExitProvider().coerceIn(0f, 1f)
                    val ep = if (ex > 0.001f) minOf(entryAnim.value, 1f - ex).coerceIn(0f, 1f) else entryAnim.value.coerceIn(0f, 1f)
                    if (ep < 0.995f && cachedBlurs != null) {
                        val idx = ((1f - ep) * 12f).roundToInt().coerceIn(0, 12)
                        renderEffect = cachedBlurs[idx]
                    } else {
                        renderEffect = null
                    }
                }
        ) {
            content()
        }

        if (isEffectActive) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val ex = currentExitProvider().coerceIn(0f, 1f)
                val ep = if (ex > 0.001f) minOf(entryAnim.value, 1f - ex).coerceIn(0f, 1f) else entryAnim.value.coerceIn(0f, 1f)
                val edge = lerpRevealFloat(-0.20f, 1.30f, ep)
                val glassWaveEnvelope = sin(ep * PI).toFloat().coerceIn(0f, 1f)
                val w = size.width.coerceAtLeast(1f)
                val h = size.height.coerceAtLeast(1f)

                val ribbonStart = edge - 0.14f
                val ribbonEnd = edge + 0.18f
                val peakAlpha = 0.18f * glassWaveEnvelope
                if (peakAlpha > 0.004f) {
                    drawRect(
                        brush = Brush.linearGradient(
                            0.0f to Color.Transparent,
                            0.38f to Color(0xFFE0F2FE).copy(alpha = peakAlpha * 0.78f),
                            0.52f to Color.White.copy(alpha = peakAlpha),
                            0.72f to Color(0xFF99F6E4).copy(alpha = peakAlpha * 0.48f),
                            1.0f to Color.Transparent,
                            start = Offset(ribbonStart * w, ribbonStart * h * 0.86f),
                            end = Offset(ribbonEnd * w, ribbonEnd * h * 0.86f)
                        )
                    )
                }
            }
        }
    }
}

fun Modifier.fluidTopEdgeFade(fadeHeight: Dp): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        val fadePx = fadeHeight.toPx().coerceAtMost(size.height * 0.25f)
        if (fadePx > 1f) {
            drawRect(
                brush = Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.50f to Color.Black.copy(alpha = 0.28f),
                    1.0f to Color.Black,
                    startY = 0f,
                    endY = fadePx
                ),
                topLeft = Offset.Zero,
                size = Size(size.width, fadePx),
                blendMode = BlendMode.DstIn
            )
        }
    }

fun Modifier.oneUiBounceClickable(
    enabled: Boolean = true,
    scaleDown: Float = 0.962f,
    cornerRadius: Dp = 24.dp,
    maxDragX: Dp = 9.dp,
    maxDragY: Dp = 7.5.dp,
    onClick: () -> Unit
): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    val localDensity = LocalDensity.current
    val scope = rememberCoroutineScope()
    val glassPointer = LocalGlassPointer.current
    val ownerId = remember { nextGlassOwnerId.getAndIncrement() }
    val currentOnClick by rememberUpdatedState(onClick)
    val currentEnabled by rememberUpdatedState(enabled)

    val pressAnim = remember { Animatable(0f) }
    val glowAnim = remember { Animatable(0f) }
    val dragXAnim = remember { Animatable(0f) }
    val dragYAnim = remember { Animatable(0f) }

    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var windowOrigin by remember { mutableStateOf(Offset.Zero) }
    var touchPos by remember { mutableStateOf(Offset.Zero) }

    DisposableEffect(glassPointer, ownerId) {
        onDispose {
            if (glassPointer?.activeOwnerId == ownerId) {
                glassPointer.strength = 0f
                glassPointer.activeOwnerId = 0
                glassPointer.windowPosition = Offset.Unspecified
            }
        }
    }

    val maxDragXPx = with(localDensity) { maxDragX.toPx() }
    val maxDragYPx = with(localDensity) { maxDragY.toPx() }

    val pressInSpec = remember {
        spring<Float>(
            dampingRatio = 0.62f,
            stiffness = 440f
        )
    }
    val springBackSpec = remember {
        spring<Float>(
            dampingRatio = 0.44f,
            stiffness = 285f
        )
    }

    val p = pressAnim.value
    val dx = dragXAnim.value
    val dy = dragYAnim.value

    val normDragX = (dx / maxDragXPx.coerceAtLeast(1f)).coerceIn(-1f, 1f)
    val normDragY = (dy / maxDragYPx.coerceAtLeast(1f)).coerceIn(-1f, 1f)

    val stretchX = abs(normDragX) * 0.032f
    val stretchY = abs(normDragY) * 0.024f

    val baseScale = 1f - (1f - scaleDown) * p
    val finalScaleX = (baseScale + stretchX - stretchY * 0.42f).coerceAtLeast(0.86f)
    val finalScaleY = (baseScale - stretchX * 0.46f + stretchY).coerceAtLeast(0.86f)

    val normTouchX = if (boxSize.width > 0) {
        tanh(((touchPos.x / boxSize.width) * 2f - 1f) * 0.85f)
    } else 0f
    val normTouchY = if (boxSize.height > 0) {
        tanh(((touchPos.y / boxSize.height) * 2f - 1f) * 0.85f)
    } else 0f

    val tiltY = (normTouchX * 2.2f * p) + (normDragX * 2.1f)
    val tiltX = (-normTouchY * 1.8f * p) - (normDragY * 1.7f)

    this
        .onGloballyPositioned { coords ->
            boxSize = coords.size
            windowOrigin = coords.positionInWindow()
        }
        .graphicsLayer {
            translationX = dx
            translationY = dy
            scaleX = finalScaleX
            scaleY = finalScaleY
            rotationY = tiltY
            rotationX = tiltX
            cameraDistance = 16f * density
        }
        .drawWithContent {
            drawContent()

            val ownGlow = glowAnim.value.coerceIn(0f, 1.1f)

            var bleedGlow = 0f
            var bleedLocalPos = Offset.Unspecified
            val gp = glassPointer
            if (
                ownGlow < 0.05f &&
                gp != null &&
                gp.activeOwnerId != 0 &&
                gp.activeOwnerId != ownerId &&
                gp.strength > 0.02f &&
                gp.windowPosition != Offset.Unspecified
            ) {
                val localX = gp.windowPosition.x - windowOrigin.x
                val localY = gp.windowPosition.y - windowOrigin.y
                val clampedX = localX.coerceIn(0f, size.width)
                val clampedY = localY.coerceIn(0f, size.height)
                val distPx = hypot(localX - clampedX, localY - clampedY)
                val maxBleedDist = 152.dp.toPx()
                if (distPx < maxBleedDist) {
                    val falloff = (1f - (distPx / maxBleedDist)).coerceIn(0f, 1f).pow(1.20f)
                    bleedGlow = gp.strength * falloff * 0.68f
                    bleedLocalPos = Offset(localX, localY)
                }
            }

            val glowStrength = maxOf(ownGlow, bleedGlow)
            if (glowStrength > 0.008f) {
                val isPrimary = ownGlow >= bleedGlow
                val inset = 2.dp.toPx()
                val cr = cornerRadius.toPx().coerceAtMost(size.minDimension / 2f)
                val clipRoundPath = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = inset,
                            top = inset,
                            right = (size.width - inset).coerceAtLeast(inset + 1f),
                            bottom = (size.height - inset).coerceAtLeast(inset + 1f),
                            cornerRadius = CornerRadius(cr, cr)
                        )
                    )
                }
                val lightCenter = if (isPrimary) {
                    if (touchPos == Offset.Zero) {
                        Offset(size.width * 0.5f, size.height * 0.5f)
                    } else {
                        val halfW = (size.width * 0.5f).coerceAtLeast(1f)
                        val halfH = (size.height * 0.5f).coerceAtLeast(1f)
                        val softX = halfW + (halfW * 0.94f) * tanh((touchPos.x - halfW) / (halfW * 1.12f))
                        val softY = halfH + (halfH * 0.94f) * tanh((touchPos.y - halfH) / (halfH * 1.12f))
                        Offset(softX, softY)
                    }
                } else {
                    bleedLocalPos
                }
                val radius = (size.maxDimension * (if (isPrimary) 0.70f else 0.88f)).coerceAtLeast(1f)
                clipPath(clipRoundPath) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = (0.26f * glowStrength).coerceAtMost(0.30f)),
                                Color(0xFFD8B4FE).copy(alpha = (0.15f * glowStrength).coerceAtMost(0.19f)),
                                Color.White.copy(alpha = (0.04f * glowStrength).coerceAtMost(0.06f)),
                                Color.Transparent
                            ),
                            center = lightCenter,
                            radius = radius
                        )
                    )
                }
                drawPath(
                    path = clipRoundPath,
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = (0.64f * glowStrength).coerceAtMost(0.70f)),
                            Color.White.copy(alpha = (0.18f * glowStrength).coerceAtMost(0.22f)),
                            Color.Transparent
                        ),
                        center = lightCenter,
                        radius = (size.maxDimension * (if (isPrimary) 0.60f else 0.82f)).coerceAtLeast(1f)
                    ),
                    style = Stroke(width = 1.25.dp.toPx())
                )
            }
        }
        .pointerInput(Unit) {
            val touchSlop = viewConfiguration.touchSlop
            var pressJob: Job? = null
            var glowJob: Job? = null
            var dragXJob: Job? = null
            var dragYJob: Job? = null

            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (!currentEnabled || down.isConsumed) return@awaitEachGesture

                val downPos = down.position
                val downTime = System.currentTimeMillis()
                touchPos = downPos
                glassPointer?.let {
                    it.activeOwnerId = ownerId
                    it.windowPosition = windowOrigin + downPos
                    it.strength = glowAnim.value
                }
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                pressJob?.cancel()
                glowJob?.cancel()
                dragXJob?.cancel()
                dragYJob?.cancel()

                pressJob = scope.launch {
                    pressAnim.animateTo(1f, pressInSpec)
                }
                glowJob = scope.launch {
                    glowAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing)
                    ) {
                        glassPointer?.let {
                            if (it.activeOwnerId == ownerId) it.strength = value
                        }
                    }
                }

                var canceled = false
                var lockedOnCard = false

                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id }
                        ?: event.changes.firstOrNull()
                    if (change == null || change.isConsumed) {
                        canceled = true
                        break
                    }

                    val curPos = change.position
                    val deltaX = curPos.x - downPos.x
                    val deltaY = curPos.y - downPos.y
                    val holdMs = System.currentTimeMillis() - downTime

                    if (!change.pressed) {
                        val margin = 56f
                        val insideBounds = curPos.x >= -margin &&
                            curPos.x <= size.width + margin &&
                            curPos.y >= -margin &&
                            curPos.y <= size.height + margin
                        if (!insideBounds) {
                            canceled = true
                        } else {
                            change.consume()
                        }
                        break
                    }

                    if (!lockedOnCard && holdMs < 140L && abs(deltaY) > touchSlop && abs(deltaY) > abs(deltaX) * 1.15f) {
                        canceled = true
                        break
                    }

                    if (!lockedOnCard && (holdMs >= 140L || abs(deltaX) > touchSlop * 0.75f)) {
                        lockedOnCard = true
                    }
                    if (lockedOnCard) {
                        change.consume()
                    }

                    val clampedLocalX = curPos.x.coerceIn(0f, size.width.toFloat().coerceAtLeast(1f))
                    val clampedLocalY = curPos.y.coerceIn(0f, size.height.toFloat().coerceAtLeast(1f))
                    val clampedLocal = Offset(clampedLocalX, clampedLocalY)
                    touchPos = clampedLocal
                    glassPointer?.let {
                        it.activeOwnerId = ownerId
                        it.windowPosition = windowOrigin + clampedLocal
                        it.strength = glowAnim.value
                    }

                    val rubberX = maxDragXPx * tanh(deltaX / (maxDragXPx * 2.8f).coerceAtLeast(1f))
                    val rubberY = maxDragYPx * tanh(deltaY / (maxDragYPx * 3.0f).coerceAtLeast(1f))

                    dragXJob?.cancel()
                    dragYJob?.cancel()
                    dragXJob = scope.launch { dragXAnim.snapTo(rubberX) }
                    dragYJob = scope.launch { dragYAnim.snapTo(rubberY) }
                }

                val elapsed = System.currentTimeMillis() - downTime

                pressJob?.cancel()
                glowJob?.cancel()
                dragXJob?.cancel()
                dragYJob?.cancel()

                pressJob = scope.launch {
                    if (!canceled && elapsed < 95L && pressAnim.value < 0.78f) {
                        pressAnim.animateTo(0.92f, tween(55))
                    }
                    pressAnim.animateTo(0f, springBackSpec)
                }
                glowJob = scope.launch {
                    if (!canceled && elapsed < 160L) {
                        val softPeak = maxOf(glowAnim.value, 0.58f)
                        glowAnim.animateTo(
                            targetValue = softPeak,
                            animationSpec = tween(durationMillis = 105, easing = FastOutSlowInEasing)
                        ) {
                            glassPointer?.let {
                                if (it.activeOwnerId == ownerId) it.strength = value
                            }
                        }
                    }
                    glowAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 270, easing = FastOutSlowInEasing)
                    ) {
                        glassPointer?.let {
                            if (it.activeOwnerId == ownerId) it.strength = value
                        }
                    }
                    glassPointer?.let {
                        if (it.activeOwnerId == ownerId) {
                            it.strength = 0f
                            it.activeOwnerId = 0
                            it.windowPosition = Offset.Unspecified
                        }
                    }
                }
                dragXJob = scope.launch {
                    dragXAnim.animateTo(0f, springBackSpec)
                }
                dragYJob = scope.launch {
                    dragYAnim.animateTo(0f, springBackSpec)
                }

                if (!canceled && currentEnabled) {
                    currentOnClick()
                }
            }
        }
}

private const val FROSTED_POPUP_GLASS_AGSL = """
    uniform float2 iResolution;
    uniform float2 iTilt;
    uniform float4 uBaseTint;

    float frostGrain(float2 p) {
        float n1 = fract(sin(dot(floor(p), float2(127.1, 311.7))) * 43758.5453);
        float n2 = fract(sin(dot(floor(p * 0.5 + float2(17.1, 43.7)), float2(269.5, 183.3))) * 29481.2341);
        return mix(n1, n2, 0.45);
    }

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(iResolution, float2(1.0));
        float g = frostGrain(fragCoord * 0.65);

        float topArc = exp(-uv.y * 7.5) * 0.24;
        float bottomBounce = exp(-(1.0 - uv.y) * 9.0) * 0.12;
        float leftEdge = exp(-uv.x * 16.0);
        float rightEdge = exp(-(1.0 - uv.x) * 16.0);
        float3 prism = float3(
            leftEdge * 0.07 + rightEdge * 0.05,
            (leftEdge + rightEdge) * 0.08,
            rightEdge * 0.11 + leftEdge * 0.07
        );

        float2 lightPos = float2(0.35 + iTilt.x * 0.38, 0.16 + iTilt.y * 0.24);
        float spec = exp(-length((uv - lightPos) * float2(1.0, 2.0)) * 2.5) * 0.15;

        float3 milky = mix(uBaseTint.rgb, float3(0.76, 0.88, 0.98), 0.16 + g * 0.08);
        float3 rgb = milky + prism + float3(topArc + bottomBounce + spec);
        float alpha = clamp(uBaseTint.a + g * 0.04 + topArc * 0.36 + spec * 0.22, 0.0, 0.90);
        return half4(clamp(rgb, 0.0, 1.0) * alpha, alpha);
    }
"""

@Composable
fun OneUiFrostedPopupCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 30.dp,
    tintColor: Color = Color(0xAD0B1726),
    content: @Composable ColumnScope.() -> Unit
) {
    val tilt = LocalFluidTilt.current
    val shape = RoundedCornerShape(cornerRadius)
    val startX = (0.14f + tilt.x * 0.42f) * 720f
    val startY = (0.04f + tilt.y * 0.32f) * 420f
    val frostShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RuntimeShader(FROSTED_POPUP_GLASS_AGSL)
        } else null
    }

    Surface(
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(
            width = 1.25.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xB8FFFFFF),
                    Color(0x40BAE6FD),
                    Color(0x7099F6E4)
                ),
                start = Offset(startX, startY),
                end = Offset(920f - startX * 0.4f, 920f)
            )
        ),
        shadowElevation = 0.dp,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
        ) {
            if (frostShader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    frostShader.setFloatUniform("iResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                    frostShader.setFloatUniform("iTilt", tilt.x, tilt.y)
                    frostShader.setFloatUniform("uBaseTint", tintColor.red, tintColor.green, tintColor.blue, tintColor.alpha)
                    drawRect(brush = ShaderBrush(frostShader))
                }
            } else {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.16f),
                                    tintColor,
                                    Color.White.copy(alpha = 0.08f)
                                )
                            )
                        )
                )
            }
            Column(content = content)
        }
    }
}

private const val SLIDER_LIQUID_BRIDGE_AGSL = """
    uniform float2 iResolution;
    uniform float4 uFillRect;
    uniform float4 uThumb;
    uniform float2 uAnchor;
    uniform float uNeckR;
    uniform float uSmoothK;
    uniform float uPress;

    float sdRoundBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r);
        return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
    }

    float sdEllipseApprox(float2 p, float2 r) {
        float2 safeR = max(r, float2(1.0));
        float2 q = p / safeR;
        return (length(q) - 1.0) * min(safeR.x, safeR.y);
    }

    float sdLiquidNeck(float2 p, float2 a, float2 b, float r) {
        float2 pa = p - a;
        float2 ba = b - a;
        float baLen2 = dot(ba, ba);
        if (baLen2 < 1.0) return 10000.0;
        float h = clamp(dot(pa, ba) / baLen2, 0.0, 1.0);
        float pinch = 1.0 - 0.44 * sin(h * 3.14159265);
        return length(pa - ba * h) - max(r * pinch, 1.5);
    }

    float smin(float a, float b, float k) {
        if (k <= 0.5) return min(a, b);
        float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);
        return mix(b, a, h) - k * h * (1.0 - h);
    }

    float evalField(float2 p) {
        float dFill = sdRoundBox(p - uFillRect.xy, uFillRect.zw, min(uFillRect.z, uFillRect.w));
        float dThumb = sdEllipseApprox(p - uThumb.xy, uThumb.zw);
        float dNeck = sdLiquidNeck(p, uAnchor, uThumb.xy, uNeckR);
        float dDrop = smin(dThumb, dNeck, uSmoothK);
        return smin(dFill, dDrop, uSmoothK * 0.90);
    }

    half4 main(float2 fragCoord) {
        float d = evalField(fragCoord);

        if (d > 1.8) {
            float glow = exp(-d * 0.14) * (0.18 + uPress * 0.24);
            float3 glowCol = mix(float3(0.28, 0.78, 0.98), float3(0.32, 0.90, 0.74), 0.36);
            return half4(glowCol * glow, glow);
        }

        float bodyMask = smoothstep(1.4, -1.1, d);
        float eps = 1.6;
        float nx = evalField(fragCoord + float2(eps, 0.0)) - evalField(fragCoord - float2(eps, 0.0));
        float ny = evalField(fragCoord + float2(0.0, eps)) - evalField(fragCoord - float2(0.0, eps));
        float2 n = normalize(float2(nx, ny) + float2(0.0001));

        float2 lightDir = normalize(float2(-0.42, -0.90));
        float edgeBand = exp(d * 0.15);
        float specTop = pow(max(dot(n, lightDir), 0.0001), 2.4) * edgeBand;
        float specBottom = pow(max(dot(n, -lightDir), 0.0001), 3.0) * edgeBand * 0.55;
        float rim = exp(-abs(d + 0.9) * 1.10);
        float rimLight = rim * (0.44 + 0.56 * max(dot(n, lightDir), 0.0) + 0.22 * max(dot(n, -lightDir), 0.0));

        float2 toThumb = (fragCoord - (uThumb.xy - float2(uThumb.z * 0.26, uThumb.w * 0.30))) / max(uThumb.zw, float2(1.0));
        float lensSpec = exp(-dot(toThumb, toThumb) * 3.4) * (0.42 + uPress * 0.24);

        float3 aquaPrism = mix(float3(0.30, 0.78, 0.98), float3(0.36, 0.92, 0.76), clamp(n.x * 0.5 + 0.5, 0.0, 1.0));
        float3 col = float3(0.14, 0.28, 0.38) * 0.38
            + aquaPrism * (0.26 + edgeBand * 0.26)
            + float3(1.0) * (specTop * 0.58 + specBottom * 0.26 + rimLight * 0.86 + lensSpec * 0.78);

        float alpha = clamp(0.24 + edgeBand * 0.14 + rim * 0.48 + specTop * 0.22 + lensSpec * 0.24 + uPress * 0.08, 0.0, 0.92) * bodyMask;
        return half4(clamp(col, 0.0, 1.0) * alpha, alpha);
    }
"""

@Composable
fun OneUiLiquidSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    step: Float = 1f,
    onValueChangeFinished: () -> Unit = {}
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val currentRange by rememberUpdatedState(valueRange)
    val currentStep by rememberUpdatedState(step)

    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val targetFraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    var drawFrac by remember { mutableFloatStateOf(targetFraction) }
    var drawPress by remember { mutableFloatStateOf(0f) }
    var drawOffX by remember { mutableFloatStateOf(0f) }
    var drawOffY by remember { mutableFloatStateOf(0f) }
    var drawStretchX by remember { mutableFloatStateOf(0f) }

    var isDragging by remember { mutableStateOf(false) }
    var hasInteracted by remember { mutableStateOf(false) }
    var lastSnapped by remember { mutableStateOf(value) }
    val dragTarget = remember { LiquidSliderDragTarget(targetFraction) }

    val maxOverXPx = with(density) { 8.dp.toPx() }
    val maxDragYPx = with(density) { 13.dp.toPx() }

    val liquidBridgeShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RuntimeShader(SLIDER_LIQUID_BRIDGE_AGSL)
        } else null
    }

    LaunchedEffect(targetFraction) {
        if (!isDragging) {
            dragTarget.frac = targetFraction
            dragTarget.snappedFrac = targetFraction
            if (abs(drawFrac - targetFraction) > 0.002f) {
                val anim = Animatable(drawFrac)
                anim.animateTo(
                    targetValue = targetFraction,
                    animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f)
                ) {
                    drawFrac = this.value
                }
            }
        }
    }

    LaunchedEffect(isDragging) {
        if (isDragging) {
            var lastNanos = 0L
            while (isActive) {
                withFrameNanos { frameNanos ->
                    val dt = if (lastNanos == 0L) 0.008f else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                    lastNanos = frameNanos

                    val fracAlpha = 1f - exp(-34f * dt)
                    val posAlpha = 1f - exp(-26f * dt)
                    val pressAlpha = 1f - exp(-20f * dt)
                    val stretchAlpha = 1f - exp(-22f * dt)

                    drawFrac += (dragTarget.frac - drawFrac) * fracAlpha
                    drawOffX += (dragTarget.overX - drawOffX) * posAlpha
                    drawOffY += (dragTarget.dragY - drawOffY) * posAlpha
                    drawPress += (1f - drawPress) * pressAlpha

                    val lagStretch = ((dragTarget.frac - drawFrac) * 11f).coerceIn(-1.35f, 1.35f)
                    val overStretch = (drawOffX / maxOverXPx.coerceAtLeast(1f)) * 0.72f
                    val desiredStretch = (dragTarget.velX * 0.60f + lagStretch * 0.80f + overStretch)
                        .coerceIn(-1.45f, 1.45f)

                    drawStretchX += (desiredStretch - drawStretchX) * stretchAlpha
                    dragTarget.velX *= exp(-18f * dt)
                }
            }
        } else if (hasInteracted) {
            val bounceSpec = OneUiMotion.PressBounceSpring
            val settleSpec = spring<Float>(dampingRatio = 0.50f, stiffness = 360f)
            val targetSnap = dragTarget.snappedFrac
            coroutineScope {
                launch {
                    val a = Animatable(drawFrac)
                    a.animateTo(targetSnap, settleSpec) { drawFrac = this.value }
                }
                launch {
                    val a = Animatable(drawPress)
                    a.animateTo(0f, bounceSpec) { drawPress = this.value }
                }
                launch {
                    val a = Animatable(drawOffX)
                    a.animateTo(0f, bounceSpec) { drawOffX = this.value }
                }
                launch {
                    val a = Animatable(drawOffY)
                    a.animateTo(0f, bounceSpec) { drawOffY = this.value }
                }
                launch {
                    val a = Animatable(drawStretchX)
                    a.animateTo(0f, bounceSpec) { drawStretchX = this.value }
                }
            }
        }
    }

    fun snapValueFromFraction(frac: Float): Pair<Float, Float> {
        val r = currentRange
        val clamped = frac.coerceIn(0f, 1f)
        val raw = r.start + clamped * (r.endInclusive - r.start)
        val st = currentStep.coerceAtLeast(0.0001f)
        val snapped = (r.start + ((raw - r.start) / st).roundToInt() * st)
            .coerceIn(r.start, r.endInclusive)
        val snappedFrac = ((snapped - r.start) / (r.endInclusive - r.start).coerceAtLeast(0.0001f))
            .coerceIn(0f, 1f)
        return snapped to snappedFrac
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp)
            .graphicsLayer { clip = false }
            .pointerInput(Unit) {
                val thumbPad = 30.dp.toPx()
                val grabRadiusPx = 30.dp.toPx()

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val widthF = size.width.toFloat()
                    val usable = (widthF - thumbPad * 2f).coerceAtLeast(1f)

                    val curThumbX = thumbPad + usable * drawFrac.coerceIn(0f, 1f)
                    val curThumbY = size.height * 0.5f
                    val distToBubble = hypot(down.position.x - curThumbX, down.position.y - curThumbY)

                    if (distToBubble > grabRadiusPx) {
                        return@awaitEachGesture
                    }

                    down.consume()
                    hasInteracted = true
                    dragTarget.frac = drawFrac.coerceIn(0f, 1f)
                    dragTarget.snappedFrac = dragTarget.frac
                    dragTarget.overX = 0f
                    dragTarget.dragY = 0f
                    dragTarget.velX = 0f
                    isDragging = true
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                    val touchOffsetX = down.position.x - curThumbX
                    val downY = down.position.y
                    var prevX = down.position.x
                    var prevTimeMs = down.uptimeMillis

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: event.changes.firstOrNull()
                            ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        change.consume()

                        val curX = change.position.x
                        val curY = change.position.y
                        val dtMs = (change.uptimeMillis - prevTimeMs).coerceAtLeast(1L)
                        val stepDx = curX - prevX
                        prevX = curX
                        prevTimeMs = change.uptimeMillis

                        val effectiveThumbX = curX - touchOffsetX

                        val instantVel = ((stepDx / dtMs.toFloat()) * 0.90f).coerceIn(-1.6f, 1.6f)
                        dragTarget.velX = dragTarget.velX * 0.45f + instantVel * 0.55f

                        val rawOverX = when {
                            effectiveThumbX < thumbPad -> effectiveThumbX - thumbPad
                            effectiveThumbX > widthF - thumbPad -> effectiveThumbX - (widthF - thumbPad)
                            else -> 0f
                        }
                        dragTarget.overX = maxOverXPx * tanh(rawOverX / (maxOverXPx * 3.8f).coerceAtLeast(1f))

                        val deltaY = curY - downY
                        dragTarget.dragY = maxDragYPx * tanh(deltaY / (maxDragYPx * 4.2f).coerceAtLeast(1f))

                        val rawFrac = ((effectiveThumbX - thumbPad) / usable).coerceIn(0f, 1f)
                        val (snappedVal, snappedFrac) = snapValueFromFraction(rawFrac)
                        dragTarget.frac = rawFrac
                        dragTarget.snappedFrac = snappedFrac

                        if (snappedVal != lastSnapped) {
                            lastSnapped = snappedVal
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        currentOnValueChange(snappedVal)
                    }

                    isDragging = false
                    currentOnFinished()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { clip = false }
        ) {
            val pad = 30.dp.toPx()
            val trackH = 10.5.dp.toPx()
            val trackCy = size.height * 0.5f
            val trackY = trackCy - trackH * 0.5f
            val trackW = (size.width - pad * 2f).coerceAtLeast(1f)
            val corner = CornerRadius(trackH * 0.5f, trackH * 0.5f)

            val frac = drawFrac.coerceIn(0f, 1f)
            val press = drawPress.coerceIn(0f, 1.35f)
            val offX = drawOffX
            val offY = drawOffY
            val normY = (offY / maxDragYPx.coerceAtLeast(1f)).coerceIn(-1.2f, 1.2f)
            val normStretchX = drawStretchX.coerceIn(-1.45f, 1.45f)

            drawRoundRect(
                color = Color(0x160A1828),
                topLeft = Offset(pad, trackY),
                size = Size(trackW, trackH),
                cornerRadius = corner
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.06f),
                topLeft = Offset(pad, trackY),
                size = Size(trackW, trackH),
                cornerRadius = corner
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.24f),
                topLeft = Offset(pad, trackY),
                size = Size(trackW, trackH),
                cornerRadius = corner,
                style = Stroke(width = 0.8.dp.toPx())
            )

            val anchorX = (pad + trackW * frac).coerceIn(pad, pad + trackW)
            val fillRight = (anchorX + offX * 0.30f).coerceIn(pad + trackH, pad + trackW + maxOverXPx * 0.25f)
            val fillW = (fillRight - pad).coerceAtLeast(trackH)
            val fillCx = pad + fillW * 0.5f

            val baseR = 10.2.dp.toPx()
            val pressScale = 1f + (press * 0.16f)

            val stretchMagX = abs(normStretchX)
            val stretchMagY = abs(normY)
            val rx = (baseR * 1.10f * pressScale * (1f + stretchMagX * 0.28f - stretchMagY * 0.14f))
                .coerceIn(baseR * 0.80f, baseR * 1.72f)
            val ry = (baseR * 0.96f * pressScale * (1f - stretchMagX * 0.15f + stretchMagY * 0.22f))
                .coerceIn(baseR * 0.72f, baseR * 1.50f)

            val safeEdge = rx + 4.dp.toPx()
            val thumbCx = (pad + trackW * frac + offX).coerceIn(safeEdge, (size.width - safeEdge).coerceAtLeast(safeEdge))
            val thumbCy = trackCy + offY

            if (liquidBridgeShader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val smoothK = 10.dp.toPx() + (stretchMagY * 4.dp.toPx())
                val neckR = (trackH * 0.52f).coerceAtLeast(3.5.dp.toPx())

                liquidBridgeShader.setFloatUniform("iResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                liquidBridgeShader.setFloatUniform("uFillRect", fillCx, trackCy, fillW * 0.5f, trackH * 0.5f)
                liquidBridgeShader.setFloatUniform("uThumb", thumbCx, thumbCy, rx, ry)
                liquidBridgeShader.setFloatUniform("uAnchor", anchorX, trackCy)
                liquidBridgeShader.setFloatUniform("uNeckR", neckR)
                liquidBridgeShader.setFloatUniform("uSmoothK", smoothK)
                liquidBridgeShader.setFloatUniform("uPress", press)
                drawRect(brush = ShaderBrush(liquidBridgeShader))
            } else {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color(0x280284C7), Color(0x4638BDF8), Color(0x6467E8F9)),
                        startX = pad,
                        endX = pad + fillW
                    ),
                    topLeft = Offset(pad, trackY),
                    size = Size(fillW, trackH),
                    cornerRadius = corner
                )
                if (abs(offY) > 1.5f) {
                    val midY = (trackCy + thumbCy) * 0.5f
                    val baseHalf = (rx * 0.62f).coerceAtLeast(trackH * 0.6f)
                    val waistHalf = (trackH * 0.34f).coerceAtLeast(2.5.dp.toPx())
                    val bridgePath = Path().apply {
                        moveTo(anchorX - baseHalf, trackCy)
                        quadraticTo(anchorX - waistHalf, midY, thumbCx - rx * 0.55f, thumbCy)
                        lineTo(thumbCx + rx * 0.55f, thumbCy)
                        quadraticTo(anchorX + waistHalf, midY, anchorX + baseHalf, trackCy)
                        close()
                    }
                    drawPath(
                        path = bridgePath,
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0x5238BDF8), Color(0x426EE7B7))
                        )
                    )
                }
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.48f),
                            Color(0x3638BDF8),
                            Color(0x1E34D399)
                        ),
                        center = Offset(thumbCx - rx * 0.26f, thumbCy - ry * 0.26f),
                        radius = maxOf(rx, ry) * 1.25f
                    ),
                    topLeft = Offset(thumbCx - rx, thumbCy - ry),
                    size = Size(rx * 2f, ry * 2f)
                )
                drawOval(
                    color = Color.White.copy(alpha = 0.85f),
                    topLeft = Offset(thumbCx - rx, thumbCy - ry),
                    size = Size(rx * 2f, ry * 2f),
                    style = Stroke(width = 1.25.dp.toPx())
                )
            }
        }
    }
}

@Composable
fun OneUiCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
    containerColor: Color = OneUiColors.CardBg,
    content: @Composable ColumnScope.() -> Unit
) {
    val tilt = LocalFluidTilt.current
    val shape = RoundedCornerShape(cornerRadius)
    val startX = (0.14f + tilt.x * 0.42f) * 720f
    val startY = (0.04f + tilt.y * 0.32f) * 420f

    Surface(
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(
            width = 1.25.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    OneUiColors.GlassBorderBright,
                    OneUiColors.GlassBorderMid,
                    Color(0x66E9D5FF)
                ),
                start = Offset(startX, startY),
                end = Offset(920f - startX * 0.4f, 920f)
            )
        ),
        shadowElevation = 0.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
        ) {
            FluidFrostedGlassSurface(
                tintColor = containerColor,
                modifier = Modifier.matchParentSize()
            )
            Column(content = content)
        }
    }
}

@Composable
fun OneUiSectionHeader(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = OneUiColors.TextSecondary,
        modifier = modifier.padding(start = 20.dp, top = 16.dp, bottom = 8.dp)
    )
}

@Composable
fun OneUiDivider(horizontalInset: Dp = 20.dp) {
    HorizontalDivider(
        color = OneUiColors.Divider,
        thickness = 0.8.dp,
        modifier = Modifier.padding(horizontal = horizontalInset)
    )
}

@Composable
fun OneUiSubScreenTopBar(
    title: String,
    onBack: () -> Unit,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 6.dp, end = 8.dp, top = 6.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .oneUiBounceClickable(
                    scaleDown = 0.88f,
                    cornerRadius = 22.dp,
                    maxDragX = 5.dp,
                    maxDragY = 4.dp,
                    onClick = onBack
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = "Geri",
                tint = OneUiColors.TextPrimary,
                modifier = Modifier.size(30.dp)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = OneUiColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = 2.dp)
        )
        trailing()
    }
}

private fun computeThermalUnderGlow(tempC: Float): Pair<Color, Float> {
    if (tempC <= 35.0f) return Color.Transparent to 0f
    val yellow = Color(0xFFFDE047)
    val orange = Color(0xFFFB923C)
    val red = Color(0xFFEF4444)
    val deepCrimson = Color(0xFFB91C1C)

    return when {
        tempC <= 38.0f -> {
            val t = ((tempC - 35.0f) / 3.0f).coerceIn(0f, 1f)
            lerp(yellow, orange, t * 0.35f) to (t * 0.52f)
        }
        tempC <= 40.5f -> {
            val t = ((tempC - 38.0f) / 2.5f).coerceIn(0f, 1f)
            lerp(orange, red, t) to (0.52f + t * 0.24f)
        }
        tempC <= 42.0f -> {
            val t = ((tempC - 40.5f) / 1.5f).coerceIn(0f, 1f)
            lerp(red, deepCrimson, t * 0.35f) to (0.76f + t * 0.14f)
        }
        else -> {
            val t = ((tempC - 42.0f) / 4.5f).coerceIn(0f, 1f)
            lerp(red, deepCrimson, 0.35f + t * 0.65f) to (0.90f + t * 0.10f)
        }
    }
}

private fun computeBatteryLevelUnderGlow(levelPercent: Int): Pair<Color, Float> {
    if (levelPercent >= 70) return Color.Transparent to 0f
    val yellow = Color(0xFFFDE047)
    val orange = Color(0xFFFB923C)
    val red = Color(0xFFEF4444)

    return when {
        levelPercent >= 35 -> {
            val t = ((70f - levelPercent) / 35f).coerceIn(0f, 1f)
            yellow to (t * 0.42f)
        }
        levelPercent >= 20 -> {
            val t = ((35f - levelPercent) / 15f).coerceIn(0f, 1f)
            lerp(yellow, orange, t) to (0.42f + t * 0.30f)
        }
        else -> {
            val t = ((20f - levelPercent) / 18f).coerceIn(0f, 1f)
            lerp(orange, red, t) to (0.72f + t * 0.28f)
        }
    }
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun OneUiAnimatedGradientBar(
    progress: Float,
    startColor: Color,
    endColor: Color,
    height: Dp = 12.dp,
    modifier: Modifier = Modifier,
    shimmerDurationMs: Int = 3400,
    shimmerPhaseOffset: Float = 0f,
    sparkleSeed: Int = 1,
    thermalTempCelsius: Float? = null,
    batteryLevelPercent: Int? = null,
    healthVioletMode: Boolean = false
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0.04f, 1f),
        animationSpec = OneUiMotion.BarFillSpring,
        label = "oneui_bar_fill"
    )
    val infinite = rememberInfiniteTransition(label = "liquid_bar_shimmer_$sparkleSeed")
    val wavePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = shimmerDurationMs.coerceAtLeast(2400), easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_phase_$sparkleSeed"
    )
    val twinklePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = (shimmerDurationMs * 1.40f).roundToInt().coerceAtLeast(3000), easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "twinkle_phase_$sparkleSeed"
    )

    val shiftedWave = ((wavePhase + shimmerPhaseOffset) % 1f + 1f) % 1f
    val shimmerX = -0.30f + shiftedWave * 1.60f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(Color(0x28060914))
            .border(0.7.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animatedProgress)
                .fillMaxHeight()
                .clip(RoundedCornerShape(50))
                .drawWithContent {
                    drawContent()

                    val wSafe = size.width.coerceAtLeast(1f)
                    val hSafe = size.height.coerceAtLeast(1f)
                    val pillCorner = CornerRadius(hSafe * 0.5f, hSafe * 0.5f)

                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            0.0f to Color.White.copy(alpha = 0.13f),
                            0.48f to Color(0xFFE8F7FF).copy(alpha = 0.22f),
                            1.0f to Color.White.copy(alpha = 0.30f)
                        ),
                        cornerRadius = pillCorner
                    )

                    val (underGlowColor, underIntensity) = when {
                        thermalTempCelsius != null -> computeThermalUnderGlow(thermalTempCelsius)
                        batteryLevelPercent != null -> computeBatteryLevelUnderGlow(batteryLevelPercent)
                        healthVioletMode -> Color(0xFF9333EA) to (0.34f * animatedProgress.coerceIn(0.4f, 1f))
                        else -> Color.Transparent to 0f
                    }

                    if (underIntensity > 0.01f) {
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                0.0f to Color.Transparent,
                                0.36f to underGlowColor.copy(alpha = 0.11f * underIntensity),
                                0.76f to underGlowColor.copy(alpha = 0.28f * underIntensity),
                                1.0f to underGlowColor.copy(alpha = 0.42f * underIntensity)
                            ),
                            cornerRadius = pillCorner
                        )
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.44f to underGlowColor.copy(alpha = 0.09f * underIntensity),
                                1.0f to underGlowColor.copy(alpha = 0.46f * underIntensity)
                            ),
                            cornerRadius = pillCorner
                        )
                        val tipR = (hSafe * 2.1f).coerceAtLeast(1f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    underGlowColor.copy(alpha = 0.48f * underIntensity),
                                    underGlowColor.copy(alpha = 0.16f * underIntensity),
                                    Color.Transparent
                                ),
                                center = Offset((wSafe - hSafe * 0.35f).coerceAtLeast(0f), hSafe * 0.85f),
                                radius = tipR
                            ),
                            radius = tipR,
                            center = Offset((wSafe - hSafe * 0.35f).coerceAtLeast(0f), hSafe * 0.85f)
                        )
                    }

                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = 0.50f),
                            0.24f to Color.White.copy(alpha = 0.16f),
                            0.48f to Color.Transparent,
                            0.78f to Color(0xFF040712).copy(alpha = 0.22f),
                            0.94f to Color.White.copy(alpha = 0.20f),
                            1.0f to Color.White.copy(alpha = 0.34f)
                        ),
                        cornerRadius = pillCorner
                    )

                    val tipGlowR = (hSafe * 1.65f).coerceAtLeast(1f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.44f),
                                Color(0xFFBAE6FD).copy(alpha = 0.18f),
                                Color.Transparent
                            ),
                            center = Offset((wSafe - hSafe * 0.35f).coerceAtLeast(0f), hSafe * 0.48f),
                            radius = tipGlowR
                        ),
                        radius = tipGlowR,
                        center = Offset((wSafe - hSafe * 0.35f).coerceAtLeast(0f), hSafe * 0.48f)
                    )

                    val cx = wSafe * shimmerX
                    val waveHalf = wSafe * 0.30f
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.18f),
                                Color.White.copy(alpha = 0.32f),
                                Color.White.copy(alpha = 0.12f),
                                Color.Transparent
                            ),
                            startX = cx - waveHalf,
                            endX = cx + waveHalf
                        )
                    )

                    val count = 135
                    for (i in 0 until count) {
                        val h1 = abs(sin((i + 1) * 12.9898f + sparkleSeed * 78.233f) * 43758.5453f) % 1f
                        val h2 = abs(sin((i + 1) * 93.9898f + sparkleSeed * 19.191f) * 28461.1234f) % 1f
                        val h3 = abs(sin((i + 1) * 41.1234f + sparkleSeed * 53.711f) * 19384.4211f) % 1f

                        val normX = 0.015f + h1 * 0.97f
                        val px = wSafe * normX
                        val py = hSafe * (0.12f + h2 * 0.76f)

                        val speedMul = when (i % 4) {
                            0 -> 3f
                            1 -> 2f
                            else -> 1f
                        }
                        val breathe = (0.5f + 0.5f * sin(twinklePhase * speedMul + h3 * 6.28318f)).pow(3.2f)

                        val distToWave = (normX - shimmerX) / 0.22f
                        val waveBoost = exp(-distToWave * distToWave)

                        val coreAlpha = (0.09f + breathe * 0.46f + waveBoost * (0.28f + breathe * 0.28f))
                            .coerceIn(0f, 0.92f)
                        val r = (0.20.dp.toPx() + h3 * 0.24.dp.toPx()) * (0.86f + waveBoost * 0.34f)

                        val starColor = when (i % 6) {
                            0 -> Color(0xFFE0F2FE)
                            1 -> Color(0xFFFEF9C3)
                            2 -> Color(0xFFD1FAE5)
                            else -> Color.White
                        }

                        if (coreAlpha > 0.38f) {
                            drawCircle(
                                color = starColor.copy(alpha = coreAlpha * 0.24f),
                                radius = r * 2.3f,
                                center = Offset(px, py)
                            )
                        }

                        drawCircle(
                            color = starColor.copy(alpha = coreAlpha),
                            radius = r,
                            center = Offset(px, py)
                        )
                    }

                    val strokeW = 0.95.dp.toPx()
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.76f),
                                Color(0xFFBAE6FD).copy(alpha = 0.34f),
                                Color.White.copy(alpha = 0.58f)
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(wSafe, hSafe)
                        ),
                        topLeft = Offset(strokeW * 0.5f, strokeW * 0.5f),
                        size = Size((wSafe - strokeW).coerceAtLeast(1f), (hSafe - strokeW).coerceAtLeast(1f)),
                        cornerRadius = pillCorner,
                        style = Stroke(width = strokeW)
                    )
                }
        )
    }
}

@Composable
fun OneUiPillarRow(
    icon: ImageVector,
    categoryLabel: String,
    bigValue: String,
    rightMeta: String,
    barProgress: Float,
    barStart: Color,
    barEnd: Color,
    shimmerDurationMs: Int = 3400,
    shimmerPhaseOffset: Float = 0f,
    sparkleSeed: Int = 1,
    thermalTempCelsius: Float? = null,
    batteryLevelPercent: Int? = null,
    healthVioletMode: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .oneUiBounceClickable(
                scaleDown = 0.962f,
                cornerRadius = 24.dp,
                maxDragX = 9.dp,
                maxDragY = 7.5.dp,
                onClick = onClick
            )
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = OneUiColors.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = categoryLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = OneUiColors.TextSecondary
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            FluidRollingText(
                text = bigValue,
                style = TextStyle(
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = OneUiColors.TextPrimary
            )
            if (rightMeta.isNotBlank()) {
                Text(
                    text = rightMeta,
                    style = MaterialTheme.typography.labelMedium,
                    color = OneUiColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        OneUiAnimatedGradientBar(
            progress = barProgress,
            startColor = barStart,
            endColor = barEnd,
            height = 12.dp,
            shimmerDurationMs = shimmerDurationMs,
            shimmerPhaseOffset = shimmerPhaseOffset,
            sparkleSeed = sparkleSeed,
            thermalTempCelsius = thermalTempCelsius,
            batteryLevelPercent = batteryLevelPercent,
            healthVioletMode = healthVioletMode
        )
    }
}

@Composable
fun OneUiRowItem(
    title: String,
    subtitle: String? = null,
    subtitleColor: Color = OneUiColors.TextSecondary,
    trailingText: String? = null,
    trailingColor: Color = OneUiColors.TextPrimary,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val baseMod = modifier.fillMaxWidth()
    val mod = if (onClick != null) {
        baseMod
            .oneUiBounceClickable(
                scaleDown = 0.964f,
                cornerRadius = 24.dp,
                maxDragX = 9.dp,
                maxDragY = 7.5.dp,
                onClick = onClick
            )
            .padding(horizontal = 20.dp, vertical = 16.dp)
    } else {
        baseMod.padding(horizontal = 20.dp, vertical = 15.dp)
    }

    Row(
        modifier = mod,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = OneUiColors.TextPrimary
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = subtitleColor
                )
            }
        }
        if (!trailingText.isNullOrBlank()) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = trailingText,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = trailingColor
            )
        }
    }
}

@Composable
fun OneUiSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val currentChecked by rememberUpdatedState(checked)
    val currentOnCheckedChange by rememberUpdatedState(onCheckedChange)

    val progressAnim = remember { Animatable(if (checked) 1f else 0f) }
    val pressAnim = remember { Animatable(0f) }
    val stretchAnim = remember { Animatable(0f) }
    val dragOffXAnim = remember { Animatable(0f) }
    val dragOffYAnim = remember { Animatable(0f) }

    var isDragging by remember { mutableStateOf(false) }
    var lastCommittedChecked by remember { mutableStateOf(checked) }

    val maxPullXPx = with(density) { 8.dp.toPx() }
    val maxPullYPx = with(density) { 7.dp.toPx() }
    val wobbleSpring = remember { spring<Float>(dampingRatio = 0.38f, stiffness = 310f) }

    LaunchedEffect(checked) {
        val changedExternally = checked != lastCommittedChecked
        lastCommittedChecked = checked
        if (!isDragging) {
            val target = if (checked) 1f else 0f
            coroutineScope {
                launch {
                    progressAnim.animateTo(targetValue = target, animationSpec = wobbleSpring)
                }
                if (changedExternally) {
                    launch {
                        stretchAnim.snapTo(if (checked) 0.58f else -0.58f)
                        stretchAnim.animateTo(0f, OneUiMotion.PressBounceSpring)
                    }
                    launch {
                        pressAnim.animateTo(0.65f, tween(65))
                        pressAnim.animateTo(0f, OneUiMotion.PressBounceSpring)
                    }
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .size(width = 56.dp, height = 34.dp)
            .graphicsLayer {
                clip = false
                val p = pressAnim.value
                val ox = dragOffXAnim.value
                val oy = dragOffYAnim.value
                val normX = (ox / maxPullXPx.coerceAtLeast(1f)).coerceIn(-1f, 1f)
                val normY = (oy / maxPullYPx.coerceAtLeast(1f)).coerceIn(-1f, 1f)
                val baseScale = 1f - 0.06f * p
                translationX = ox
                translationY = oy
                scaleX = (baseScale + abs(stretchAnim.value) * 0.08f + abs(normX) * 0.08f - abs(normY) * 0.04f)
                    .coerceIn(0.86f, 1.18f)
                scaleY = (baseScale - abs(stretchAnim.value) * 0.04f + abs(normY) * 0.09f - abs(normX) * 0.03f)
                    .coerceIn(0.86f, 1.16f)
            }
            .pointerInput(Unit) {
                val touchSlop = viewConfiguration.touchSlop * 0.5f
                val travelPx = (size.width - size.height).toFloat().coerceAtLeast(1f)
                var pressJob: Job? = null
                var progJob: Job? = null
                var stretchJob: Job? = null
                var offXJob: Job? = null
                var offYJob: Job? = null

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()

                    val startX = down.position.x
                    val startY = down.position.y
                    val startProg = progressAnim.value
                    var dragged = false
                    var lastCrossedHalf = startProg >= 0.5f

                    isDragging = true
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                    pressJob?.cancel()
                    stretchJob?.cancel()
                    offXJob?.cancel()
                    offYJob?.cancel()
                    pressJob = scope.launch {
                        pressAnim.animateTo(1f, spring(dampingRatio = 0.56f, stiffness = 420f))
                    }

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: event.changes.firstOrNull()
                            ?: break

                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        change.consume()

                        val dx = change.position.x - startX
                        val dy = change.position.y - startY
                        if (!dragged && abs(dx) > touchSlop) {
                            dragged = true
                        }

                        val rubberY = maxPullYPx * tanh(dy / (maxPullYPx * 3.2f).coerceAtLeast(1f))
                        offYJob?.cancel()
                        offYJob = scope.launch { dragOffYAnim.snapTo(rubberY) }

                        if (dragged) {
                            val rawProg = startProg + (dx / travelPx)
                            val clampedProg = rawProg.coerceIn(0f, 1f)
                            val overPull = rawProg - clampedProg
                            val rubberX = maxPullXPx * tanh(overPull * 1.45f)
                            val stretchVal = (
                                (dx / travelPx).coerceIn(-1f, 1f) * 0.55f +
                                    tanh(overPull * 1.8f) * 0.70f
                                ).coerceIn(-1.2f, 1.2f)

                            val crossedHalf = clampedProg >= 0.5f
                            if (crossedHalf != lastCrossedHalf) {
                                lastCrossedHalf = crossedHalf
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }

                            progJob?.cancel()
                            stretchJob?.cancel()
                            offXJob?.cancel()
                            progJob = scope.launch { progressAnim.snapTo(clampedProg) }
                            stretchJob = scope.launch { stretchAnim.snapTo(stretchVal) }
                            offXJob = scope.launch { dragOffXAnim.snapTo(rubberX) }
                        } else {
                            val gentleX = maxPullXPx * 0.65f * tanh(dx / (maxPullXPx * 3.0f).coerceAtLeast(1f))
                            offXJob?.cancel()
                            offXJob = scope.launch { dragOffXAnim.snapTo(gentleX) }
                        }
                    }

                    val targetChecked = if (dragged) {
                        progressAnim.value >= 0.5f
                    } else {
                        !currentChecked
                    }

                    if (targetChecked != currentChecked) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        lastCommittedChecked = targetChecked
                        currentOnCheckedChange(targetChecked)
                    }

                    isDragging = false
                    pressJob?.cancel()
                    progJob?.cancel()
                    stretchJob?.cancel()
                    offXJob?.cancel()
                    offYJob?.cancel()

                    pressJob = scope.launch {
                        pressAnim.animateTo(0f, OneUiMotion.PressBounceSpring)
                    }
                    progJob = scope.launch {
                        progressAnim.animateTo(
                            targetValue = if (targetChecked) 1f else 0f,
                            animationSpec = wobbleSpring
                        )
                    }
                    stretchJob = scope.launch {
                        if (!dragged) {
                            stretchAnim.snapTo(if (targetChecked) 0.65f else -0.65f)
                        }
                        stretchAnim.animateTo(0f, OneUiMotion.PressBounceSpring)
                    }
                    offXJob = scope.launch {
                        dragOffXAnim.animateTo(0f, OneUiMotion.PressBounceSpring)
                    }
                    offYJob = scope.launch {
                        dragOffYAnim.animateTo(0f, OneUiMotion.PressBounceSpring)
                    }
                }
            }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { clip = false }
        ) {
            val rawProg = progressAnim.value
            val colorProg = rawProg.coerceIn(0f, 1f)
            val press = pressAnim.value.coerceIn(0f, 1.2f)
            val stretch = stretchAnim.value.coerceIn(-1.2f, 1.2f)

            val trackH = size.height
            val trackW = size.width
            val trackCorner = CornerRadius(trackH * 0.5f, trackH * 0.5f)

            val offTrackStart = Color(0x783C4658)
            val offTrackEnd = Color(0x784E5A6E)
            val onTrackStart = Color(0xFF0D9488)
            val onTrackEnd = Color(0xFF34D399)

            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        lerp(offTrackStart, onTrackStart, colorProg),
                        lerp(offTrackEnd, onTrackEnd, colorProg)
                    )
                ),
                size = Size(trackW, trackH),
                cornerRadius = trackCorner
            )
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = 0.24f),
                    0.46f to Color.Transparent,
                    1.0f to Color.Black.copy(alpha = 0.16f)
                ),
                size = Size(trackW, trackH),
                cornerRadius = trackCorner
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.22f + colorProg * 0.24f),
                size = Size(trackW, trackH),
                cornerRadius = trackCorner,
                style = Stroke(width = 0.9.dp.toPx())
            )

            val pad = 3.dp.toPx()
            val baseDiam = (trackH - pad * 2f).coerceAtLeast(1f)
            val extraStretchW = baseDiam * (press * 0.18f + abs(stretch) * 0.30f)
            val thumbW = (baseDiam + extraStretchW).coerceAtMost(trackW - pad * 2f)
            val thumbH = (baseDiam * (1f - abs(stretch) * 0.09f)).coerceAtLeast(baseDiam * 0.82f)
            val maxLeft = (trackW - pad - thumbW).coerceAtLeast(pad)
            val thumbLeft = (pad + (maxLeft - pad) * rawProg)
                .coerceIn(pad - 1.5.dp.toPx(), maxLeft + 1.5.dp.toPx())
            val thumbTop = (trackH - thumbH) * 0.5f
            val thumbCorner = CornerRadius(thumbH * 0.5f, thumbH * 0.5f)

            drawRoundRect(
                color = Color.Black.copy(alpha = 0.20f),
                topLeft = Offset(thumbLeft, thumbTop + 1.dp.toPx()),
                size = Size(thumbW, thumbH),
                cornerRadius = thumbCorner
            )
            val thumbColor = lerp(Color(0xFFE6EDF5), Color.White, colorProg)
            drawRoundRect(
                color = thumbColor,
                topLeft = Offset(thumbLeft, thumbTop),
                size = Size(thumbW, thumbH),
                cornerRadius = thumbCorner
            )
        }
    }
}

@Composable
fun OneUiSwitchRow(
    title: String,
    subtitle: String? = null,
    subtitleColor: Color = OneUiColors.TextSecondary,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .oneUiBounceClickable(
                scaleDown = 0.966f,
                cornerRadius = 24.dp,
                maxDragX = 8.dp,
                maxDragY = 6.5.dp,
                onClick = { onCheckedChange(!checked) }
            )
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = OneUiColors.TextPrimary
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = subtitleColor
                )
            }
        }
        OneUiSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun OneUiPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = OneUiColors.SamsungBlue,
    contentColor: Color = Color.White
) {
    val pillShape = RoundedCornerShape(50)
    val bgColor = if (enabled) containerColor else containerColor.copy(alpha = 0.55f)
    val txtColor = if (enabled) contentColor else contentColor.copy(alpha = 0.65f)

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 46.dp)
            .oneUiBounceClickable(
                enabled = enabled,
                scaleDown = 0.91f,
                cornerRadius = 50.dp,
                maxDragX = 9.dp,
                maxDragY = 6.dp,
                onClick = onClick
            )
            .clip(pillShape)
            .background(bgColor)
            .border(1.1.dp, Color.White.copy(alpha = 0.42f), pillShape)
            .padding(horizontal = 24.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = txtColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

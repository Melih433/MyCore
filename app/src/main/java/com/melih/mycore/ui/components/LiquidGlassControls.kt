package com.melih.mycore.ui.components

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.melih.mycore.ui.theme.OneUiColors
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tanh

@Stable
class LiquidDockPhysicsState {
    var dockBoundsInRoot by mutableStateOf(Rect.Zero)
    var dropACenter by mutableStateOf(Offset.Zero)
    var dropAHalfSize by mutableStateOf(Size.Zero)
    var dropBCenter by mutableStateOf(Offset.Zero)
    var dropBHalfSize by mutableStateOf(Size.Zero)
    var smoothK by mutableFloatStateOf(0f)
    var lift by mutableFloatStateOf(0f)
    var isVisible by mutableStateOf(true)
}

val LocalLiquidDockPhysics = compositionLocalOf<LiquidDockPhysicsState?> { null }

@Composable
fun rememberLiquidDockPhysicsState(): LiquidDockPhysicsState = remember { LiquidDockPhysicsState() }

/**
 * MainActivity'de arka plan + ekran içeriğini `content` içine,
 * `MyCoreLiquidDock`'u ise `dock` içine koyduğunda arka plandaki tüm kartlar
 * ve simli barlar gerçek zamanlı olarak cam dock'un ve su damlasının altından geçip kırılır.
 */
@Composable
fun LiquidDockBackdropHost(
    modifier: Modifier = Modifier,
    dockVisible: Boolean = true,
    dock: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    val physics = rememberLiquidDockPhysicsState()
    LaunchedEffect(dockVisible) {
        physics.isVisible = dockVisible
    }

    CompositionLocalProvider(LocalLiquidDockPhysics provides physics) {
        Box(modifier = modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .liquidDockBackdropRefraction(physics),
                content = content
            )
            if (dockVisible) {
                dock()
            }
        }
    }
}

private const val TRUE_BACKDROP_LIQUID_DOCK_AGSL = """
    uniform shader composable;
    uniform float2 iResolution;
    uniform float4 uDockRect;
    uniform float4 uDropA;
    uniform float4 uDropB;
    uniform float uSmoothK;
    uniform float uLift;
    uniform float uActive;

    float sdRoundBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r);
        return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
    }

    float smin(float a, float b, float k) {
        if (k <= 0.5) return min(a, b);
        float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);
        return mix(b, a, h) - k * h * (1.0 - h);
    }

    float evalDrop(float2 p) {
        float rA = min(uDropA.z, uDropA.w);
        float dA = sdRoundBox(p - uDropA.xy, uDropA.zw, rA);
        float rB = min(uDropB.z, uDropB.w);
        float dB = sdRoundBox(p - uDropB.xy, uDropB.zw, rB);
        return smin(dA, dB, uSmoothK);
    }

    half4 sampleFrosted(float2 uv, float spread) {
        half4 c0 = composable.eval(clamp(uv, float2(0.0), iResolution));
        half4 c1 = composable.eval(clamp(uv + float2(spread, spread * 0.6), float2(0.0), iResolution));
        half4 c2 = composable.eval(clamp(uv + float2(-spread, spread * 0.6), float2(0.0), iResolution));
        half4 c3 = composable.eval(clamp(uv + float2(spread, -spread * 0.6), float2(0.0), iResolution));
        half4 c4 = composable.eval(clamp(uv + float2(-spread, -spread * 0.6), float2(0.0), iResolution));
        return (c0 * 0.28 + (c1 + c2 + c3 + c4) * 0.18);
    }

    half4 main(float2 fragCoord) {
        if (uActive < 0.5 || uDockRect.z < 2.0) {
            return composable.eval(fragCoord);
        }

        float dockR = min(uDockRect.z, uDockRect.w);
        float dDock = sdRoundBox(fragCoord - uDockRect.xy, uDockRect.zw, dockR);

        if (dDock > 28.0) {
            return composable.eval(fragCoord);
        }

        half4 bg = composable.eval(fragCoord);

        float dockShadow = exp(-max(dDock, 0.0) * 0.11) * 0.34;
        float3 outRgb = bg.rgb * (1.0 - dockShadow);
        float outA = bg.a;

        if (dDock < 1.5) {
            float dockMask = 1.0 - smoothstep(-1.2, 1.2, dDock);
            float2 dp = fragCoord - uDockRect.xy;
            float dockEdge = exp(min(dDock, 0.0) * 0.16);
            float2 dockNorm = normalize(dp / max(uDockRect.zw, float2(1.0)) + float2(0.0001));
            float2 dockSample = fragCoord - dockNorm * (dockEdge * 4.5);

            half4 frosted = sampleFrosted(dockSample, 5.5);
            float localY = clamp((dp.y + uDockRect.w) / max(uDockRect.w * 2.0, 1.0), 0.0, 1.0);
            float topSheen = exp(-localY * 5.2) * 0.16;
            float rimDock = exp(-abs(dDock + 0.8) * 1.45) * 0.36;

            float3 tint = float3(0.05, 0.09, 0.17);
            float3 dockRgb = mix(frosted.rgb, tint, 0.34) + float3(0.85, 0.94, 1.0) * (topSheen + rimDock);
            outRgb = mix(outRgb, dockRgb, dockMask);
        }

        float dDrop = evalDrop(fragCoord);
        if (dDrop < 10.0) {
            float dropShadow = exp(-max(dDrop, 0.0) * 0.24) * (0.14 + uLift * 0.18);
            outRgb *= (1.0 - dropShadow);
        }

        if (dDrop < 1.4) {
            float dropMask = 1.0 - smoothstep(-1.0, 1.0, dDrop);

            float eps = 1.6;
            float nx = evalDrop(fragCoord + float2(eps, 0.0)) - evalDrop(fragCoord - float2(eps, 0.0));
            float ny = evalDrop(fragCoord + float2(0.0, eps)) - evalDrop(fragCoord - float2(0.0, eps));
            float2 n = normalize(float2(nx, ny) + float2(0.0001));

            float edgeFactor = exp(min(dDrop, 0.0) * 0.13);
            float2 relP = fragCoord - uDropA.xy;

            float zoom = 0.085 + uLift * 0.065;
            float refractAmt = (10.5 + uLift * 7.5) * edgeFactor;
            float2 lensPos = fragCoord - relP * zoom - n * refractAmt;

            float chroma = (1.8 + uLift * 1.9) * edgeFactor;
            half4 sR = composable.eval(clamp(lensPos + n * chroma, float2(0.0), iResolution));
            half4 sG = composable.eval(clamp(lensPos, float2(0.0), iResolution));
            half4 sB = composable.eval(clamp(lensPos - n * chroma, float2(0.0), iResolution));
            float3 refRgb = float3(sR.r, sG.g, sB.b);

            float2 lightDir = normalize(float2(-0.30, -0.95));
            float specTop = pow(max(dot(n, lightDir), 0.0001), 2.5) * edgeFactor;
            float specBottom = pow(max(dot(n, -lightDir), 0.0001), 3.2) * edgeFactor * 0.52;
            float rim = exp(-abs(dDrop + 0.85) * 1.55);

            float localY = clamp((relP.y + uDropA.w) / max(uDropA.w * 2.0, 1.0), 0.0, 1.0);
            float topGloss = exp(-localY * 4.4) * (0.20 + uLift * 0.08);
            float bottomGlow = exp(-(1.0 - localY) * 6.0) * 0.10;

            float3 glassTint = float3(0.88, 0.96, 1.0);
            float3 lensRgb = mix(refRgb, glassTint, 0.14 + uLift * 0.04 + topGloss * 0.45 + bottomGlow * 0.35);

            float specEnergy = clamp(specTop * 0.62 + specBottom * 0.28 + rim * (0.68 + uLift * 0.22), 0.0, 0.94);
            lensRgb = clamp(lensRgb + float3(1.0, 0.99, 1.0) * specEnergy, 0.0, 1.0);

            outRgb = mix(outRgb, lensRgb, dropMask);
        }

        return half4(clamp(outRgb, 0.0, 1.0), outA);
    }
"""

fun Modifier.liquidDockBackdropRefraction(
    physicsState: LiquidDockPhysicsState
): Modifier = composed {
    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RuntimeShader(TRUE_BACKDROP_LIQUID_DOCK_AGSL)
        } else null
    }
    var containerBounds by remember { mutableStateOf(Rect.Zero) }

    this
        .onGloballyPositioned { coords ->
            containerBounds = coords.boundsInRoot()
        }
        .graphicsLayer {
            if (
                shader != null &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                physicsState.isVisible &&
                physicsState.dockBoundsInRoot.width > 4f &&
                containerBounds.width > 4f
            ) {
                val w = size.width.coerceAtLeast(1f)
                val h = size.height.coerceAtLeast(1f)
                val offX = containerBounds.left
                val offY = containerBounds.top

                val dockRect = physicsState.dockBoundsInRoot
                val dockCx = dockRect.center.x - offX
                val dockCy = dockRect.center.y - offY
                val dockHw = dockRect.width * 0.5f
                val dockHh = dockRect.height * 0.5f

                val aCx = physicsState.dropACenter.x - offX
                val aCy = physicsState.dropACenter.y - offY
                val aHw = physicsState.dropAHalfSize.width.coerceAtLeast(1f)
                val aHh = physicsState.dropAHalfSize.height.coerceAtLeast(1f)

                val bCx = physicsState.dropBCenter.x - offX
                val bCy = physicsState.dropBCenter.y - offY
                val bHw = physicsState.dropBHalfSize.width.coerceAtLeast(1f)
                val bHh = physicsState.dropBHalfSize.height.coerceAtLeast(1f)

                shader.setFloatUniform("iResolution", w, h)
                shader.setFloatUniform("uDockRect", dockCx, dockCy, dockHw, dockHh)
                shader.setFloatUniform("uDropA", aCx, aCy, aHw, aHh)
                shader.setFloatUniform("uDropB", bCx, bCy, bHw, bHh)
                shader.setFloatUniform("uSmoothK", physicsState.smoothK)
                shader.setFloatUniform("uLift", physicsState.lift)
                shader.setFloatUniform("uActive", 1f)

                renderEffect = AndroidRenderEffect
                    .createRuntimeShaderEffect(shader, "composable")
                    .asComposeRenderEffect()
            } else {
                renderEffect = null
            }
        }
}

private const val APPLE_LIQUID_LENS_AGSL = """
    uniform shader composable;
    uniform float2 iResolution;
    uniform float4 uPill;
    uniform float uRadius;
    uniform float uLift;
    uniform float2 uDeform;
    uniform float uShiftY;

    float sdRoundBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r);
        return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
    }

    half4 main(float2 fragCoord) {
        float2 p = fragCoord - uPill.xy;
        float r = min(uRadius, min(uPill.z, uPill.w));
        float d = sdRoundBox(p, uPill.zw, r);

        half4 bg = composable.eval(fragCoord);

        float shadow = exp(-max(d, 0.0) * 0.20) * (0.08 + uLift * 0.14);
        float shadowA = shadow * 0.65;
        float3 outRgb = bg.rgb * (1.0 - shadowA);
        float outA = clamp(bg.a + shadowA * (1.0 - bg.a), 0.0, 1.0);

        if (d > 1.2) {
            return half4(outRgb, outA);
        }

        float mask = 1.0 - smoothstep(-1.1, 1.1, d);
        float eps = 1.5;
        float nx = sdRoundBox(p + float2(eps, 0.0), uPill.zw, r) - sdRoundBox(p - float2(eps, 0.0), uPill.zw, r);
        float ny = sdRoundBox(p + float2(0.0, eps), uPill.zw, r) - sdRoundBox(p - float2(0.0, eps), uPill.zw, r);
        float2 n = normalize(float2(nx, ny) + float2(0.0001));

        float edgeFactor = exp(min(d, 0.0) * 0.14);
        float2 deformedP = float2(p.x / max(uDeform.x, 0.78), p.y / max(uDeform.y, 0.78));
        float2 baseSample = uPill.xy + deformedP - float2(0.0, uShiftY * 0.45);
        float2 centerZoom = -deformedP * (0.060 + uLift * 0.050);
        float refractStrength = (6.8 + uLift * 6.0) * edgeFactor;
        float2 samplePos = baseSample + centerZoom - n * refractStrength;

        float chroma = (1.25 + uLift * 1.45) * edgeFactor;
        half4 sR = composable.eval(clamp(samplePos + n * chroma, float2(0.0), iResolution));
        half4 sG = composable.eval(clamp(samplePos, float2(0.0), iResolution));
        half4 sB = composable.eval(clamp(samplePos - n * chroma, float2(0.0), iResolution));
        float3 refRgb = float3(sR.r, sG.g, sB.b);
        float refA = clamp((sR.a + sG.a + sB.a) / 3.0, 0.0, 1.0);

        float2 lightDir = normalize(float2(-0.32, -0.95));
        float specTop = pow(max(dot(n, lightDir), 0.0001), 2.8) * edgeFactor;
        float specBottom = pow(max(dot(n, -lightDir), 0.0001), 3.4) * edgeFactor * 0.45;
        float rim = exp(-abs(d + 0.9) * 1.45);
        float localY = clamp((p.y + uPill.w) / max(uPill.w * 2.0, 1.0), 0.0, 1.0);
        float topSheen = exp(-localY * 4.6) * (0.14 + uLift * 0.06);
        float bottomBounce = exp(-(1.0 - localY) * 6.5) * 0.07;

        float tintA = 0.11 + uLift * 0.04 + topSheen * 0.52 + bottomBounce * 0.42;
        float3 tintCol = float3(0.95, 0.98, 1.0);
        float3 glassRgb = tintCol * tintA + refRgb * (1.0 - tintA);
        float glassA = tintA + refA * (1.0 - tintA);

        float specEnergy = clamp(specTop * 0.55 + specBottom * 0.24 + rim * (0.58 + uLift * 0.22), 0.0, 0.88);
        glassRgb = clamp(glassRgb + float3(1.0, 0.99, 1.0) * specEnergy, 0.0, 1.0);
        glassA = clamp(glassA + specEnergy * (1.0 - glassA), 0.0, 1.0);

        float3 finalRgb = mix(outRgb, glassRgb, mask);
        float finalA = mix(outA, glassA, mask);
        return half4(clamp(finalRgb, 0.0, 1.0), clamp(finalA, 0.0, 1.0));
    }
"""

private class LensDragState(
    var targetIndex: Float,
    var velX: Float = 0f,
    var targetDragY: Float = 0f,
    var snappedIndex: Float = targetIndex
)

@Composable
fun LiquidGlassSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (options.isEmpty()) return

    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val currentOptions by rememberUpdatedState(options)
    val currentSelected by rememberUpdatedState(selectedIndex.coerceIn(0, options.lastIndex))
    val currentOnSelect by rememberUpdatedState(onSelectIndex)

    var outerSize by remember { mutableStateOf(IntSize.Zero) }
    var drawIndex by remember { mutableFloatStateOf(currentSelected.toFloat()) }
    var drawLift by remember { mutableFloatStateOf(0f) }
    var drawStretchX by remember { mutableFloatStateOf(0f) }
    var drawDragY by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var hasInteracted by remember { mutableStateOf(false) }

    val dragState = remember { LensDragState(currentSelected.toFloat()) }
    val lensShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RuntimeShader(APPLE_LIQUID_LENS_AGSL)
        } else null
    }

    val vPadDp = 8.dp
    val hPadDp = 4.dp
    val vPadPx = with(density) { vPadDp.toPx() }
    val hPadPx = with(density) { hPadDp.toPx() }
    val innerTrackPadPx = with(density) { 3.dp.toPx() }
    val maxDragYPx = with(density) { 5.5.dp.toPx() }

    LaunchedEffect(currentSelected) {
        if (!isDragging) {
            dragState.targetIndex = currentSelected.toFloat()
            dragState.snappedIndex = currentSelected.toFloat()
            if (abs(drawIndex - currentSelected.toFloat()) > 0.004f) {
                val a = Animatable(drawIndex)
                a.animateTo(
                    targetValue = currentSelected.toFloat(),
                    animationSpec = spring(dampingRatio = 0.66f, stiffness = 360f)
                ) { drawIndex = this.value }
            }
        }
    }

    LaunchedEffect(isDragging) {
        if (isDragging) {
            var lastNanos = 0L
            while (isActive) {
                withFrameNanos { nanos ->
                    val dt = if (lastNanos == 0L) 0.008f else ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                    lastNanos = nanos

                    val posAlpha = 1f - exp(-28f * dt)
                    val liftAlpha = 1f - exp(-20f * dt)
                    val stretchAlpha = 1f - exp(-18f * dt)

                    val prev = drawIndex
                    drawIndex += (dragState.targetIndex - drawIndex) * posAlpha
                    drawLift += (1f - drawLift) * liftAlpha
                    drawDragY += (dragState.targetDragY - drawDragY) * posAlpha

                    val lag = (dragState.targetIndex - prev) * 2.1f
                    val desiredStretch = (dragState.velX * 0.36f + lag).coerceIn(-1.0f, 1.0f)
                    drawStretchX += (desiredStretch - drawStretchX) * stretchAlpha
                    dragState.velX *= exp(-15f * dt)
                }
            }
        } else if (hasInteracted) {
            val calmSettle = spring<Float>(dampingRatio = 0.64f, stiffness = 360f)
            val snap = dragState.snappedIndex
            coroutineScope {
                launch {
                    val a = Animatable(drawIndex)
                    a.animateTo(snap, calmSettle) { drawIndex = this.value }
                }
                launch {
                    val a = Animatable(drawLift)
                    a.animateTo(0f, calmSettle) { drawLift = this.value }
                }
                launch {
                    val a = Animatable(drawStretchX)
                    a.animateTo(0f, calmSettle) { drawStretchX = this.value }
                }
                launch {
                    val a = Animatable(drawDragY)
                    a.animateTo(0f, calmSettle) { drawDragY = this.value }
                }
            }
        }
    }

    val containerShape = RoundedCornerShape(50)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(62.dp)
            .onSizeChanged { outerSize = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()

                    val count = currentOptions.size.coerceAtLeast(1)
                    val trackLeft = hPadPx
                    val trackW = (size.width.toFloat() - hPadPx * 2f).coerceAtLeast(1f)
                    val segW = trackW / count
                    val localDownX = (down.position.x - trackLeft).coerceIn(0f, trackW)
                    val downIdx = ((localDownX / segW).toInt()).coerceIn(0, count - 1)

                    hasInteracted = true
                    isDragging = true
                    dragState.velX = 0f
                    dragState.targetDragY = 0f

                    val startedOnSelected = downIdx == currentSelected
                    val grabOffsetPx = if (startedOnSelected) {
                        localDownX - ((drawIndex + 0.5f) * segW)
                    } else 0f

                    var lastHapticIdx = downIdx
                    if (!startedOnSelected) {
                        dragState.targetIndex = downIdx.toFloat()
                        dragState.snappedIndex = downIdx.toFloat()
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentOnSelect(downIdx)
                    } else {
                        dragState.targetIndex = drawIndex
                        dragState.snappedIndex = downIdx.toFloat()
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }

                    val downY = down.position.y
                    var prevX = down.position.x
                    var prevMs = down.uptimeMillis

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
                        val dtMs = (change.uptimeMillis - prevMs).coerceAtLeast(1L)
                        val dx = curX - prevX
                        prevX = curX
                        prevMs = change.uptimeMillis

                        dragState.velX = dragState.velX * 0.52f + ((dx / dtMs.toFloat()) * 0.72f).coerceIn(-1.4f, 1.4f) * 0.48f

                        val dy = curY - downY
                        dragState.targetDragY = maxDragYPx * tanh(dy / (maxDragYPx * 4.5f).coerceAtLeast(1f))

                        val effectiveCenter = (curX - trackLeft) - grabOffsetPx
                        val rawIdx = (effectiveCenter / segW) - 0.5f
                        val clamped = rawIdx.coerceIn(0f, (count - 1).toFloat())
                        val overPull = rawIdx - clamped
                        val rubber = clamped + 0.10f * tanh(overPull * 2.2f)
                        val snapped = clamped.roundToInt().coerceIn(0, count - 1)

                        dragState.targetIndex = rubber
                        dragState.snappedIndex = snapped.toFloat()

                        if (snapped != lastHapticIdx) {
                            lastHapticIdx = snapped
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnSelect(snapped)
                        }
                    }

                    val finalIdx = dragState.snappedIndex.roundToInt().coerceIn(0, count - 1)
                    dragState.snappedIndex = finalIdx.toFloat()
                    dragState.targetDragY = 0f
                    if (finalIdx != currentSelected) {
                        currentOnSelect(finalIdx)
                    }
                    isDragging = false
                }
            }
            .graphicsLayer {
                clip = false
                if (lensShader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && outerSize.width > 0 && outerSize.height > 0) {
                    val w = outerSize.width.toFloat()
                    val h = outerSize.height.toFloat()
                    val count = currentOptions.size.coerceAtLeast(1)

                    val trackW = (w - hPadPx * 2f).coerceAtLeast(1f)
                    val trackH = (h - vPadPx * 2f).coerceAtLeast(1f)
                    val usableW = (trackW - innerTrackPadPx * 2f).coerceAtLeast(1f)
                    val segW = usableW / count

                    val stretchX = abs(drawStretchX).coerceIn(0f, 1.0f)
                    val normY = abs(drawDragY / maxDragYPx.coerceAtLeast(1f)).coerceIn(0f, 1.0f)
                    val lift = drawLift.coerceIn(0f, 1.1f)

                    val deformX = (1f + stretchX * 0.13f - normY * 0.05f + lift * 0.035f).coerceIn(0.90f, 1.18f)
                    val deformY = (1f - stretchX * 0.07f + normY * 0.09f + lift * 0.045f).coerceIn(0.90f, 1.15f)

                    val baseHalfW = segW * 0.5f
                    val baseHalfH = (trackH - innerTrackPadPx * 2f) * 0.5f

                    val halfW = (baseHalfW * deformX).coerceAtMost((w * 0.5f) - 2f)
                    val halfH = (baseHalfH * deformY).coerceAtMost((h * 0.5f) - 2f)

                    val rawCx = hPadPx + innerTrackPadPx + (drawIndex + 0.5f) * segW
                    val cx = rawCx.coerceIn(halfW + 2f, (w - halfW - 2f).coerceAtLeast(halfW + 2f))
                    val cy = (h * 0.5f + drawDragY).coerceIn(halfH + 2f, (h - halfH - 2f).coerceAtLeast(halfH + 2f))

                    lensShader.setFloatUniform("iResolution", w, h)
                    lensShader.setFloatUniform("uPill", cx, cy, halfW, halfH)
                    lensShader.setFloatUniform("uRadius", halfH)
                    lensShader.setFloatUniform("uLift", lift)
                    lensShader.setFloatUniform("uDeform", deformX, deformY)
                    lensShader.setFloatUniform("uShiftY", drawDragY)

                    renderEffect = AndroidRenderEffect
                        .createRuntimeShaderEffect(lensShader, "composable")
                        .asComposeRenderEffect()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = hPadDp, vertical = vPadDp)
                .fillMaxHeight()
                .clip(containerShape)
                .background(Color(0x28081220))
                .border(0.85.dp, Color.White.copy(alpha = 0.16f), containerShape)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                options.forEachIndexed { idx, label ->
                    val proximity = (1f - abs(drawIndex - idx.toFloat())).coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = 13.5.sp,
                            fontWeight = if (proximity > 0.5f) FontWeight.Bold else FontWeight.Medium,
                            color = lerp(OneUiColors.TextSecondary, Color.White, proximity),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

data class DockTabItem(
    val label: String,
    val icon: ImageVector
)

@Composable
fun MyCoreLiquidDock(
    items: List<DockTabItem>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
    physicsState: LiquidDockPhysicsState? = LocalLiquidDockPhysics.current
) {
    if (items.isEmpty()) return

    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val currentItems by rememberUpdatedState(items)
    val currentSelected by rememberUpdatedState(selectedIndex.coerceIn(0, items.lastIndex))
    val currentOnSelect by rememberUpdatedState(onSelectIndex)

    var dockBoundsInRoot by remember { mutableStateOf(Rect.Zero) }
    var isDragging by remember { mutableStateOf(false) }
    var anchorIndex by remember { mutableIntStateOf(currentSelected) }
    var fingerSlot by remember { mutableFloatStateOf(currentSelected.toFloat()) }
    var dragYTarget by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(currentSelected, isDragging) {
        if (!isDragging) {
            anchorIndex = currentSelected
            fingerSlot = currentSelected.toFloat()
            dragYTarget = 0f
        }
    }

    val leadSlot by animateFloatAsState(
        targetValue = if (isDragging) fingerSlot else anchorIndex.toFloat(),
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 460f),
        label = "dock_lead_slot"
    )
    val trailSlot by animateFloatAsState(
        targetValue = if (isDragging) {
            anchorIndex.toFloat() + (fingerSlot - anchorIndex.toFloat()) * 0.42f
        } else {
            anchorIndex.toFloat()
        },
        animationSpec = spring(dampingRatio = 0.44f, stiffness = 210f),
        label = "dock_trail_slot"
    )
    val animLift by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = tween(150),
        label = "dock_lift"
    )
    val animDragY by animateFloatAsState(
        targetValue = dragYTarget,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 340f),
        label = "dock_drag_y"
    )

    val vPadDp = 8.dp
    val hPadDp = 4.dp
    val vPadPx = with(density) { vPadDp.toPx() }
    val hPadPx = with(density) { hPadDp.toPx() }
    val innerTrackPadPx = with(density) { 4.dp.toPx() }
    val maxDragYPx = with(density) { 6.dp.toPx() }
    val smoothKBasePx = with(density) { 18.dp.toPx() }

    SideEffect {
        if (physicsState != null && dockBoundsInRoot.width > 4f && dockBoundsInRoot.height > 4f) {
            val count = currentItems.size.coerceAtLeast(1)
            val capsuleLeft = dockBoundsInRoot.left + hPadPx
            val capsuleTop = dockBoundsInRoot.top + vPadPx
            val capsuleW = (dockBoundsInRoot.width - hPadPx * 2f).coerceAtLeast(1f)
            val capsuleH = (dockBoundsInRoot.height - vPadPx * 2f).coerceAtLeast(1f)

            val usableW = (capsuleW - innerTrackPadPx * 2f).coerceAtLeast(1f)
            val slotW = usableW / count
            val baseHalfW = slotW * 0.49f
            val baseHalfH = (capsuleH - innerTrackPadPx * 2f) * 0.48f

            val separation = abs(leadSlot - trailSlot).coerceIn(0f, 1.5f)
            val stretchX = (1f + separation * 0.22f + animLift * 0.04f).coerceIn(0.92f, 1.32f)
            val squashY = (1f / sqrt(stretchX) + animLift * 0.04f).coerceIn(0.84f, 1.12f)

            val aCx = capsuleLeft + innerTrackPadPx + (leadSlot + 0.5f) * slotW
            val bCx = capsuleLeft + innerTrackPadPx + (trailSlot + 0.5f) * slotW
            val cy = capsuleTop + capsuleH * 0.5f + animDragY

            physicsState.dockBoundsInRoot = Rect(
                left = capsuleLeft,
                top = capsuleTop,
                right = capsuleLeft + capsuleW,
                bottom = capsuleTop + capsuleH
            )
            physicsState.dropACenter = Offset(aCx, cy)
            physicsState.dropAHalfSize = Size(baseHalfW * stretchX, baseHalfH * squashY)
            physicsState.dropBCenter = Offset(bCx, cy)
            physicsState.dropBHalfSize = Size(
                baseHalfW * (0.84f - separation * 0.10f).coerceAtLeast(0.55f),
                baseHalfH * (0.90f - separation * 0.08f).coerceAtLeast(0.65f)
            )
            physicsState.smoothK = smoothKBasePx * (0.65f + separation * 0.95f + animLift * 0.25f)
            physicsState.lift = animLift
        }
    }

    val dockShape = RoundedCornerShape(50)
    val useBackdropShader = physicsState != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(76.dp)
            .onGloballyPositioned { coords ->
                dockBoundsInRoot = coords.boundsInRoot()
            }
            .pointerInput(currentItems.size) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val count = currentItems.size.coerceAtLeast(1)
                    val trackW = (size.width.toFloat() - hPadPx * 2f).coerceAtLeast(1f)
                    val slotW = trackW / count
                    val startLocalX = (down.position.x - hPadPx).coerceIn(0f, trackW)
                    val downY = down.position.y
                    val tappedIdx = (startLocalX / slotW).toInt().coerceIn(0, count - 1)

                    var moved = false
                    var lastHapticIdx = anchorIndex

                    if (tappedIdx == anchorIndex) {
                        isDragging = true
                        fingerSlot = ((startLocalX / slotW) - 0.5f).coerceIn(0f, (count - 1).toFloat())
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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

                        val dxTotal = abs(change.position.x - (startLocalX + hPadPx))
                        if (dxTotal > 10f) {
                            moved = true
                            if (!isDragging) isDragging = true
                        }

                        if (isDragging) {
                            val localX = (change.position.x - hPadPx).coerceIn(0f, trackW)
                            val curSlot = ((localX / slotW) - 0.5f).coerceIn(0f, (count - 1).toFloat())
                            fingerSlot = curSlot

                            val dy = change.position.y - downY
                            dragYTarget = maxDragYPx * tanh(dy / (maxDragYPx * 4.2f).coerceAtLeast(1f))

                            val snapped = curSlot.roundToInt().coerceIn(0, count - 1)
                            if (snapped != lastHapticIdx) {
                                lastHapticIdx = snapped
                                anchorIndex = snapped
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                currentOnSelect(snapped)
                            }
                            change.consume()
                        }
                    }

                    isDragging = false
                    dragYTarget = 0f

                    if (!moved && tappedIdx != anchorIndex) {
                        anchorIndex = tappedIdx
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentOnSelect(tappedIdx)
                    } else {
                        currentOnSelect(anchorIndex)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = hPadDp, vertical = vPadDp)
                .fillMaxHeight()
                .clip(dockShape)
                .background(if (useBackdropShader) Color.Transparent else Color(0x520A1222))
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.34f),
                            Color.White.copy(alpha = 0.10f),
                            Color.White.copy(alpha = 0.20f)
                        )
                    ),
                    shape = dockShape
                )
        ) {
            if (!useBackdropShader) {
                Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {
                    val count = currentItems.size.coerceAtLeast(1)
                    val slotW = size.width / count
                    val left = (leadSlot * slotW).coerceIn(0f, size.width - slotW)
                    val cr = CornerRadius(size.height * 0.5f, size.height * 0.5f)
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.28f),
                                Color.White.copy(alpha = 0.08f),
                                Color.White.copy(alpha = 0.16f)
                            )
                        ),
                        topLeft = Offset(left, 0f),
                        size = Size(slotW, size.height),
                        cornerRadius = cr
                    )
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.62f),
                        topLeft = Offset(left, 0f),
                        size = Size(slotW, size.height),
                        cornerRadius = cr,
                        style = Stroke(width = 1.1.dp.toPx())
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { idx, item ->
                    val proximity = (1f - abs(leadSlot - idx.toFloat())).coerceIn(0f, 1f)
                    val itemColor = lerp(OneUiColors.TextSecondary, Color.White, proximity)
                    val itemScale = 1f + proximity * (0.04f + animLift * 0.04f)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .graphicsLayer {
                                scaleX = itemScale
                                scaleY = itemScale
                            },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = itemColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = item.label,
                            fontSize = 13.5.sp,
                            fontWeight = if (proximity > 0.5f) FontWeight.Bold else FontWeight.Medium,
                            color = itemColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

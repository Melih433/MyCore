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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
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

/**
 * Gerçek şeffaf iOS / ColorOS Aktif Su Damlası Merceği (AGSL):
 * - Saf kristal şeffaf cam (sabit renkli boya yok, içi asla siyahlaşmaz).
 * - Kapsül uzayıp esnedikçe altındaki yazı ve ikonlar mercek içinde optik olarak büyür ve esner.
 * - Kavisli kenarlarda doğal RGB prizma (gökkuşağı) kırılması ve üstte keskin su parıltısı oluşturur.
 */
private const val APPLE_LIQUID_LENS_AGSL = """
    uniform shader composable;
    uniform float2 iResolution;
    uniform float4 uPill;      // xy = merkez, zw = yarı genişlik / yarı yükseklik
    uniform float uRadius;
    uniform float uLift;       // 0..1 basılı tutunca yükselme ve mercek gücü
    uniform float2 uDeform;    // x = yatay esneme, y = dikey esneme
    uniform float uShiftY;     // dikey parmak çekişi (px)

    float sdRoundBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r);
        return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
    }

    half4 main(float2 fragCoord) {
        float2 p = fragCoord - uPill.xy;
        float r = min(uRadius, min(uPill.z, uPill.w));
        float d = sdRoundBox(p, uPill.zw, r);

        half4 bg = composable.eval(fragCoord);

        // Kapsül dışı: yumuşak cam gölgesi + doğal arka plan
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

        // Aktif su damlası merceği: kapsül esnedikçe içindeki yazı/ikon da esner
        float edgeFactor = exp(min(d, 0.0) * 0.14);
        float2 deformedP = float2(
            p.x / max(uDeform.x, 0.78),
            p.y / max(uDeform.y, 0.78)
        );
        float2 baseSample = uPill.xy + deformedP - float2(0.0, uShiftY * 0.45);
        float2 centerZoom = -deformedP * (0.060 + uLift * 0.050);
        float refractStrength = (6.8 + uLift * 6.0) * edgeFactor;
        float2 samplePos = baseSample + centerZoom - n * refractStrength;

        // Yazı ve kenarlarda doğal RGB prizma (gökkuşağı) ışık kırılması
        float chroma = (1.25 + uLift * 1.45) * edgeFactor;
        half4 sR = composable.eval(clamp(samplePos + n * chroma, float2(0.0), iResolution));
        half4 sG = composable.eval(clamp(samplePos, float2(0.0), iResolution));
        half4 sB = composable.eval(clamp(samplePos - n * chroma, float2(0.0), iResolution));
        float3 refRgb = float3(sR.r, sG.g, sB.b);
        float refA = clamp((sR.a + sG.a + sB.a) / 3.0, 0.0, 1.0);

        // Saf şeffaf kristal su camı parıltısı (premultiplied SrcOver)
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

/**
 * MyCore Yüzen Şeffaf Su Damlası Alt Barı (Apple / ColorOS Liquid Glass):
 * - 3 aşamalı gerçek yüzey gerilimi:
 *   1. Önce hareket yönündeki uç uzar (arka kuyruk olduğu yerde tutunur)
 *   2. Devam ettikçe gövde esner
 *   3. Eşiğe gelince yüzey gerilimi kopar, titreşimle yan sekmeye zıplayıp yaylanarak oturur.
 * - AGSL aktif mercek sayesinde damla saf şeffaf su görünür; altındaki yazı ve ikonlar
 *   esnerken kenarlarda ince optik RGB gökkuşağı kırılması oluşur.
 */
@Composable
fun MyCoreLiquidDock(
    items: List<DockTabItem>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return

    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val currentItems by rememberUpdatedState(items)
    val currentSelected by rememberUpdatedState(selectedIndex.coerceIn(0, items.lastIndex))
    val currentOnSelect by rememberUpdatedState(onSelectIndex)

    var outerSize by remember { mutableStateOf(IntSize.Zero) }
    var isDragging by remember { mutableStateOf(false) }
    var anchorIndex by remember { mutableIntStateOf(currentSelected) }
    var fingerSlot by remember { mutableFloatStateOf(currentSelected.toFloat()) }
    var dragYTarget by remember { mutableFloatStateOf(0f) }
    var moveDir by remember { mutableIntStateOf(0) }
    var landingCooldown by remember { mutableStateOf(false) }

    LaunchedEffect(currentSelected, isDragging) {
        if (!isDragging) {
            if (currentSelected != anchorIndex) {
                moveDir = if (currentSelected > anchorIndex) 1 else -1
                anchorIndex = currentSelected
            }
            fingerSlot = currentSelected.toFloat()
            dragYTarget = 0f
        }
    }

    val (targetLeft, targetRight) = remember(isDragging, anchorIndex, fingerSlot, landingCooldown) {
        if (!isDragging || landingCooldown) {
            anchorIndex.toFloat() to (anchorIndex + 1).toFloat()
        } else {
            val pull = (fingerSlot - anchorIndex.toFloat()).coerceIn(-0.60f, 0.60f)
            if (pull >= 0f) {
                val leadStretch = pull * 0.72f
                val tailCreep = ((pull - 0.16f).coerceAtLeast(0f)) * 0.42f
                (anchorIndex.toFloat() + tailCreep) to ((anchorIndex + 1).toFloat() + leadStretch)
            } else {
                val leadStretch = pull * 0.72f
                val tailCreep = ((pull + 0.16f).coerceAtMost(0f)) * 0.42f
                (anchorIndex.toFloat() + leadStretch) to ((anchorIndex + 1).toFloat() + tailCreep)
            }
        }
    }

    val leadSpring = remember { spring<Float>(dampingRatio = 0.62f, stiffness = 480f) }
    val tailSpring = remember { spring<Float>(dampingRatio = 0.50f, stiffness = 250f) }

    val animLeft by animateFloatAsState(
        targetValue = targetLeft,
        animationSpec = if (moveDir < 0) leadSpring else tailSpring,
        label = "dock_left"
    )
    val animRight by animateFloatAsState(
        targetValue = targetRight,
        animationSpec = if (moveDir > 0) leadSpring else tailSpring,
        label = "dock_right"
    )
    val animLift by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = tween(160),
        label = "dock_lift"
    )
    val animDragY by animateFloatAsState(
        targetValue = dragYTarget,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 360f),
        label = "dock_drag_y"
    )

    val lensShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RuntimeShader(APPLE_LIQUID_LENS_AGSL)
        } else null
    }

    val vPadDp = 8.dp
    val hPadDp = 4.dp
    val vPadPx = with(density) { vPadDp.toPx() }
    val hPadPx = with(density) { hPadDp.toPx() }
    val innerTrackPadPx = with(density) { 4.dp.toPx() }
    val maxDragYPx = with(density) { 5.dp.toPx() }

    val dropletCenterSlot = (animLeft + animRight) * 0.5f - 0.5f
    val dropletWidthSlots = (animRight - animLeft).coerceAtLeast(0.86f)
    val dockShape = RoundedCornerShape(50)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(76.dp)
            .onSizeChanged { outerSize = it }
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
                    var lastX = down.position.x

                    if (tappedIdx == anchorIndex) {
                        isDragging = true
                        landingCooldown = false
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
                        val dxStep = change.position.x - lastX
                        lastX = change.position.x

                        if (dxTotal > 12f) {
                            moved = true
                            if (!isDragging) {
                                isDragging = true
                                landingCooldown = false
                            }
                        }

                        if (isDragging) {
                            val localX = (change.position.x - hPadPx).coerceIn(0f, trackW)
                            val curSlot = ((localX / slotW) - 0.5f).coerceIn(0f, (count - 1).toFloat())
                            fingerSlot = curSlot

                            val dy = change.position.y - downY
                            dragYTarget = maxDragYPx * tanh(dy / (maxDragYPx * 4.5f).coerceAtLeast(1f))

                            if (landingCooldown) {
                                val crossedCenter = (moveDir > 0 && curSlot >= anchorIndex.toFloat()) ||
                                    (moveDir < 0 && curSlot <= anchorIndex.toFloat())
                                val reversed = (moveDir > 0 && dxStep < -4f && curSlot < anchorIndex - 0.40f) ||
                                    (moveDir < 0 && dxStep > 4f && curSlot > anchorIndex + 0.40f)
                                if (crossedCenter || reversed) {
                                    landingCooldown = false
                                }
                            }

                            val pull = curSlot - anchorIndex.toFloat()
                            val breakThreshold = 0.50f

                            if (!landingCooldown && pull > breakThreshold && anchorIndex < count - 1) {
                                moveDir = 1
                                anchorIndex += 1
                                landingCooldown = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                currentOnSelect(anchorIndex)
                            } else if (!landingCooldown && pull < -breakThreshold && anchorIndex > 0) {
                                moveDir = -1
                                anchorIndex -= 1
                                landingCooldown = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                currentOnSelect(anchorIndex)
                            }

                            change.consume()
                        }
                    }

                    isDragging = false
                    landingCooldown = false
                    dragYTarget = 0f

                    if (!moved && tappedIdx != anchorIndex) {
                        moveDir = if (tappedIdx > anchorIndex) 1 else -1
                        anchorIndex = tappedIdx
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentOnSelect(tappedIdx)
                    } else {
                        currentOnSelect(anchorIndex)
                    }
                }
            }
            .graphicsLayer {
                clip = false
                if (lensShader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && outerSize.width > 0 && outerSize.height > 0) {
                    val w = outerSize.width.toFloat()
                    val h = outerSize.height.toFloat()
                    val count = currentItems.size.coerceAtLeast(1)

                    val trackW = (w - hPadPx * 2f).coerceAtLeast(1f)
                    val trackH = (h - vPadPx * 2f).coerceAtLeast(1f)
                    val usableW = (trackW - innerTrackPadPx * 2f).coerceAtLeast(1f)
                    val slotW = usableW / count

                    val rawLeft = hPadPx + innerTrackPadPx + animLeft * slotW
                    val rawRight = hPadPx + innerTrackPadPx + animRight * slotW
                    val baseHalfW = slotW * 0.5f
                    val baseHalfH = (trackH - innerTrackPadPx * 2f) * 0.5f

                    val stretchRatio = ((rawRight - rawLeft) / slotW.coerceAtLeast(1f)).coerceIn(0.88f, 1.38f)
                    val normY = abs(animDragY / maxDragYPx.coerceAtLeast(1f)).coerceIn(0f, 1f)

                    val deformX = (stretchRatio + animLift * 0.03f - normY * 0.04f).coerceIn(0.90f, 1.38f)
                    val deformY = ((1f / sqrt(stretchRatio)) + animLift * 0.04f + normY * 0.08f).coerceIn(0.84f, 1.16f)

                    val halfW = ((rawRight - rawLeft) * 0.5f * (1f + animLift * 0.025f)).coerceIn(baseHalfW * 0.85f, (w * 0.5f) - 2f)
                    val halfH = (baseHalfH * deformY).coerceAtMost((h * 0.5f) - 2f)

                    val cx = ((rawLeft + rawRight) * 0.5f).coerceIn(halfW + 2f, (w - halfW - 2f).coerceAtLeast(halfW + 2f))
                    val cy = (h * 0.5f + animDragY).coerceIn(halfH + 2f, (h - halfH - 2f).coerceAtLeast(halfH + 2f))

                    lensShader.setFloatUniform("iResolution", w, h)
                    lensShader.setFloatUniform("uPill", cx, cy, halfW, halfH)
                    lensShader.setFloatUniform("uRadius", halfH)
                    lensShader.setFloatUniform("uLift", animLift)
                    lensShader.setFloatUniform("uDeform", deformX, deformY)
                    lensShader.setFloatUniform("uShiftY", animDragY)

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
                .clip(dockShape)
                .background(Color(0x420A1222))
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.26f),
                            Color.White.copy(alpha = 0.08f),
                            Color.White.copy(alpha = 0.16f)
                        )
                    ),
                    shape = dockShape
                )
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {
                    val count = currentItems.size.coerceAtLeast(1)
                    val slotW = size.width / count
                    val left = (animLeft * slotW).coerceIn(0f, size.width - slotW * 0.6f)
                    val right = (animRight * slotW).coerceIn(left + slotW * 0.6f, size.width)
                    val pillW = (right - left).coerceAtLeast(1f)
                    val pillH = (size.height / sqrt(dropletWidthSlots)).coerceIn(size.height * 0.84f, size.height)
                    val top = (size.height - pillH) * 0.5f
                    val cr = CornerRadius(pillH * 0.5f, pillH * 0.5f)
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.24f),
                                Color.White.copy(alpha = 0.05f),
                                Color.White.copy(alpha = 0.14f)
                            ),
                            startY = top,
                            endY = top + pillH
                        ),
                        topLeft = Offset(left, top),
                        size = Size(pillW, pillH),
                        cornerRadius = cr
                    )
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.55f),
                        topLeft = Offset(left, top),
                        size = Size(pillW, pillH),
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
                    val proximity = (1f - abs(dropletCenterSlot - idx.toFloat())).coerceIn(0f, 1f)
                    val itemColor = lerp(OneUiColors.TextSecondary, Color.White, proximity)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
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

package com.melih.mycore.ui.theme

import android.content.Context
import android.content.ContextWrapper
import android.graphics.RuntimeShader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlin.math.cos
import kotlin.math.sin

@Immutable
data class FluidTiltState(
    val x: Float = 0f,
    val y: Float = 0f
)

val LocalFluidTilt = compositionLocalOf { FluidTiltState() }

@Stable
class GlassPointerState {
    var activeOwnerId by mutableIntStateOf(0)
    var windowPosition by mutableStateOf(Offset.Unspecified)
    var strength by mutableFloatStateOf(0f)
}

val LocalGlassPointer = compositionLocalOf<GlassPointerState?> { null }

private tailrec fun Context.findLifecycleOwner(): LifecycleOwner? = when (this) {
    is LifecycleOwner -> this
    is ContextWrapper -> baseContext.findLifecycleOwner()
    else -> null
}

@Composable
fun FluidTiltProvider(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val glassPointer = remember { GlassPointerState() }
    var rawX by remember { mutableFloatStateOf(0f) }
    var rawY by remember { mutableFloatStateOf(0f) }

    DisposableEffect(context) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        if (sm == null || sensor == null) {
            return@DisposableEffect onDispose {}
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val gx = (event.values[0] / 9.81f).coerceIn(-1f, 1f)
                val gy = (event.values[1] / 9.81f).coerceIn(-1f, 1f)
                rawX = rawX * 0.80f + (-gx) * 0.20f
                rawY = rawY * 0.80f + (gy - 0.5f).coerceIn(-1f, 1f) * 0.20f
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }

        var registered = false
        fun register() {
            if (!registered) {
                sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
                registered = true
            }
        }
        fun unregister() {
            if (registered) {
                sm.unregisterListener(listener)
                registered = false
            }
        }

        val lifecycle = context.findLifecycleOwner()?.lifecycle
        if (lifecycle != null) {
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                register()
            }
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> register()
                    Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> unregister()
                    else -> Unit
                }
            }
            lifecycle.addObserver(observer)
            onDispose {
                lifecycle.removeObserver(observer)
                unregister()
            }
        } else {
            register()
            onDispose { unregister() }
        }
    }

    val smoothX by animateFloatAsState(
        targetValue = rawX,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "tilt_x"
    )
    val smoothY by animateFloatAsState(
        targetValue = rawY,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "tilt_y"
    )

    CompositionLocalProvider(
        LocalFluidTilt provides FluidTiltState(smoothX, smoothY),
        LocalGlassPointer provides glassPointer,
        content = content
    )
}

// Canlı, renk geçişi net hissedilen çok katmanlı Aurora Sıvı Renk Motoru:
// Safir mavi, canlı turkuaz, zümrüt yeşim, ölçülü kraliyet indigosu ve hafif gün batımı mercanı
// 18 saniyelik dikişsiz döngüyle belirgin ama göz yormayan bir cam derinliğiyle akar.
private const val AMBIENT_MESH_AGSL = """
    uniform float2 iResolution;
    uniform float iTime;
    uniform float2 iTilt;
    uniform float uWarmBias;
    uniform float uChargeBias;

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(iResolution, float2(1.0));
        float t = iTime;

        float2 warp = float2(
            sin(uv.y * 3.2 + t) * 0.068 + cos(uv.x * 2.5 - t) * 0.042,
            cos(uv.x * 3.0 + t) * 0.060 + sin(uv.y * 2.4 + t * 2.0) * 0.030
        );
        float2 wuv = uv + warp + iTilt * float2(0.042, 0.030);

        float2 p1 = float2(
            0.22 + 0.34 * sin(t) + iTilt.x * 0.11,
            0.16 + 0.18 * cos(t) + iTilt.y * 0.07
        );
        float2 p2 = float2(
            0.80 + 0.28 * cos(t + 1.35) - iTilt.x * 0.10,
            0.34 + 0.24 * sin(t + 1.05) - iTilt.y * 0.07
        );
        float2 p3 = float2(
            0.24 + 0.32 * sin(t + 3.05) + iTilt.x * 0.08,
            0.70 + 0.20 * cos(t * 2.0 + 0.6)
        );
        float2 p4 = float2(
            0.78 + 0.28 * cos(t + 4.35) - iTilt.x * 0.08,
            0.84 + 0.16 * sin(t + 2.35)
        );
        float2 p5 = float2(
            0.50 + 0.30 * cos(t + 2.15) + iTilt.x * 0.07,
            0.48 + 0.22 * sin(t * 2.0 + 1.65) - iTilt.y * 0.06
        );

        float d1 = length((wuv - p1) * float2(1.0, 1.18));
        float d2 = length((wuv - p2) * float2(1.0, 1.15));
        float d3 = length((wuv - p3) * float2(1.02, 1.15));
        float d4 = length((wuv - p4) * float2(1.0, 1.18));
        float d5 = length((wuv - p5) * float2(1.08, 1.04));

        float g1 = exp(-d1 * d1 * 2.35);
        float g2 = exp(-d2 * d2 * 2.55);
        float g3 = exp(-d3 * d3 * 2.70);
        float g4 = exp(-d4 * d4 * 2.85);
        float g5 = exp(-d5 * d5 * 3.10);

        float wA = 0.5 + 0.5 * sin(t);
        float wB = 0.5 + 0.5 * sin(t + 2.094395);
        float wC = 0.5 + 0.5 * sin(t + 4.188790);
        float wD = 0.5 + 0.5 * cos(t * 2.0 + 0.9);

        float3 oceanSapphire = float3(0.08, 0.36, 0.80);
        float3 auroraTeal    = float3(0.04, 0.64, 0.68);
        float3 emeraldJade   = float3(0.08, 0.60, 0.42);
        float3 royalIndigo   = float3(0.38, 0.24, 0.78);
        float3 glacierCyan   = float3(0.18, 0.54, 0.78);
        float3 sunsetCoral   = float3(0.76, 0.30, 0.34);

        float3 c1 = mix(oceanSapphire, auroraTeal, wA);
        float3 c2 = mix(auroraTeal, emeraldJade, wB);
        float3 c3 = mix(royalIndigo, glacierCyan, wC);
        float3 c4 = mix(emeraldJade, royalIndigo, wD * 0.82);
        float3 c5 = mix(glacierCyan, sunsetCoral * 0.62, (0.5 + 0.5 * sin(t + 1.2)) * 0.48);

        c1 = mix(c1, auroraTeal * 1.18, uChargeBias * 0.28);
        c2 = mix(c2, emeraldJade * 1.18, uChargeBias * 0.30);
        c3 = mix(c3, sunsetCoral, uWarmBias * 0.58);
        c5 = mix(c5, sunsetCoral, uWarmBias * 0.45);

        float3 base = float3(0.024, 0.036, 0.064);
        float3 rawCol = base
            + c1 * (g1 * 0.64)
            + c2 * (g2 * 0.58)
            + c3 * (g3 * 0.52)
            + c4 * (g4 * 0.46)
            + c5 * (g5 * 0.34);

        // Yumuşak sıvı cam ışık dalgası
        float ribbonCoord = uv.x * 1.35 + uv.y * 0.85 + iTilt.x * 0.24 + iTilt.y * 0.15;
        float glassWave1 = pow(0.5 + 0.5 * sin(ribbonCoord * 3.8 + t), 3.0);
        float glassWave2 = pow(0.5 + 0.5 * cos((uv.x * 0.9 - uv.y * 1.4) * 3.2 - t), 4.0);
        rawCol += float3(0.72, 0.90, 1.0) * (glassWave1 * 0.068 + glassWave2 * 0.048);

        float3 compressed = rawCol / (float3(1.0) + rawCol * 0.46);
        float luma = dot(compressed, float3(0.299, 0.587, 0.114));
        float3 col = mix(float3(luma), compressed, 0.96) * 0.96;

        float vig = 1.0 - smoothstep(0.48, 1.20, length((uv - float2(0.5)) * float2(1.0, 1.15))) * 0.14;
        col *= vig;

        return half4(clamp(col, 0.0, 1.0), 1.0);
    }
"""

private const val LIQUID_GLASS_AGSL = """
    uniform float2 iResolution;
    uniform float2 iTilt;
    uniform float4 uTint;

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(iResolution, float2(1.0));

        float topArc = exp(-uv.y * 8.5) * 0.23;
        float topWide = exp(-uv.y * 2.8) * 0.06;
        float bottomBounce = exp(-(1.0 - uv.y) * 9.5) * 0.12;

        float leftEdge = exp(-uv.x * 16.0);
        float rightEdge = exp(-(1.0 - uv.x) * 16.0);
        float3 prismatic = float3(
            leftEdge * 0.065 + rightEdge * 0.050,
            (leftEdge + rightEdge) * 0.072,
            rightEdge * 0.105 + leftEdge * 0.065
        );

        float2 lightPos = float2(0.36 + iTilt.x * 0.42, 0.16 + iTilt.y * 0.28);
        float spec = exp(-length((uv - lightPos) * float2(1.0, 2.2)) * 2.6) * 0.14;

        float3 rgb = uTint.rgb + prismatic + float3(topArc + topWide + bottomBounce + spec);
        float alpha = clamp(uTint.a + topArc * 0.52 + bottomBounce * 0.36 + spec * 0.32, 0.0, 0.90);
        return half4(clamp(rgb, 0.0, 1.0) * alpha, alpha);
    }
"""

@Composable
fun rememberFluidMeshTimePhase(): Float {
    val infinite = rememberInfiniteTransition(label = "fluid_mesh")
    val timePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 6.2831855f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "mesh_time"
    )
    return timePhase
}

@Composable
fun FluidAmbientMeshBackground(
    isCharging: Boolean,
    tempCelsius: Float,
    modifier: Modifier = Modifier,
    sharedTimePhase: Float? = null
) {
    val tilt = LocalFluidTilt.current
    val timePhase = if (sharedTimePhase != null) sharedTimePhase else rememberFluidMeshTimePhase()

    val chargeBias by animateFloatAsState(
        targetValue = if (isCharging) 1f else 0f,
        animationSpec = tween(durationMillis = 1200),
        label = "bg_charge_bias"
    )
    val warmBias by animateFloatAsState(
        targetValue = ((tempCelsius - 39f) / 6f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 1200),
        label = "bg_warm_bias"
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember { RuntimeShader(AMBIENT_MESH_AGSL) }
        Canvas(modifier = modifier.fillMaxSize()) {
            shader.setFloatUniform("iResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
            shader.setFloatUniform("iTime", timePhase)
            shader.setFloatUniform("iTilt", tilt.x, tilt.y)
            shader.setFloatUniform("uWarmBias", warmBias)
            shader.setFloatUniform("uChargeBias", chargeBias)
            drawRect(brush = ShaderBrush(shader))
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF060A14))
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val c1 = Offset(
                    size.width * (0.24f + 0.24f * sin(timePhase)),
                    size.height * (0.16f + 0.14f * cos(timePhase))
                )
                val c2 = Offset(
                    size.width * (0.76f + 0.22f * cos(timePhase)),
                    size.height * (0.40f + 0.16f * sin(timePhase))
                )
                val c3 = Offset(
                    size.width * (0.30f + 0.24f * sin(timePhase + 2.4f)),
                    size.height * (0.74f + 0.14f * cos(timePhase))
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF1A62C4).copy(alpha = 0.52f), Color.Transparent),
                        center = c1,
                        radius = size.maxDimension * 0.56f
                    ),
                    center = c1,
                    radius = size.maxDimension * 0.56f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF0D9BA8).copy(alpha = 0.50f), Color.Transparent),
                        center = c2,
                        radius = size.maxDimension * 0.54f
                    ),
                    center = c2,
                    radius = size.maxDimension * 0.54f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF563BBF).copy(alpha = 0.44f), Color.Transparent),
                        center = c3,
                        radius = size.maxDimension * 0.50f
                    ),
                    center = c3,
                    radius = size.maxDimension * 0.50f
                )
            }
        }
    }
}

@Composable
fun FluidFrostedGlassSurface(
    tintColor: Color,
    modifier: Modifier = Modifier
) {
    val tilt = LocalFluidTilt.current
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember { RuntimeShader(LIQUID_GLASS_AGSL) }
        Canvas(modifier = modifier) {
            shader.setFloatUniform("iResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
            shader.setFloatUniform("iTilt", tilt.x, tilt.y)
            shader.setFloatUniform("uTint", tintColor.red, tintColor.green, tintColor.blue, tintColor.alpha)
            drawRect(brush = ShaderBrush(shader))
        }
    } else {
        Box(
            modifier = modifier.background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.16f),
                        tintColor,
                        Color.White.copy(alpha = 0.07f)
                    )
                )
            )
        )
    }
}

@Composable
fun FluidRollingText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = 1
) {
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            (slideInVertically(
                animationSpec = spring(
                    dampingRatio = 0.72f,
                    stiffness = Spring.StiffnessMediumLow
                )
            ) { it / 2 } + fadeIn(tween(180))) togetherWith
                (slideOutVertically(
                    animationSpec = tween(160)
                ) { -it / 2 } + fadeOut(tween(140)))
        },
        label = "fluid_rolling_text",
        modifier = modifier
    ) { value ->
        Text(
            text = value,
            style = style,
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis
        )
    }
}

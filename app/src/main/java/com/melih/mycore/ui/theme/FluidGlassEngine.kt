package com.melih.mycore.ui.theme

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.tanh

@Immutable
data class FluidTiltState(
    val x: Float = 0f,
    val y: Float = 0f
)

class GlassPointerState {
    var activeOwnerId by mutableIntStateOf(0)
    var windowPosition by mutableStateOf(Offset.Unspecified)
    var strength by mutableFloatStateOf(0f)
}

val LocalFluidTilt = compositionLocalOf { FluidTiltState() }
val LocalGlassPointer = compositionLocalOf<GlassPointerState?> { null }

object OneUiColors {
    val BgTop = Color(0xFF060B16)
    val BgBottom = Color(0xFF0B1528)
    val CardBg = Color(0x52101E34)
    val CardBgElevated = Color(0x66162844)
    val SamsungBlue = Color(0xFF38BDF8)
    val TealAccent = Color(0xFF2DD4BF)
    val VioletAccent = Color(0xFFC084FC)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFFCBD5E1)
    val Divider = Color(0x26FFFFFF)
    val GlassBorderBright = Color(0xCCFFFFFF)
    val GlassBorderMid = Color(0x52BAE6FD)
    val DangerRed = Color(0xFFF87171)
    val SuccessGreen = Color(0xFF34D399)
    val WarningAmber = Color(0xFFFBBF24)
}

object OneUiMotion {
    val PressBounceSpring = spring<Float>(
        dampingRatio = 0.46f,
        stiffness = 340f
    )
    val BarFillSpring = spring<Float>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = 220f
    )
    val SmoothEasing = CubicBezierEasing(0.22f, 0.85f, 0.36f, 1.0f)
}

private val MyCoreTypography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

private const val LIQUID_CAUSTIC_BACKGROUND_AGSL = """
    uniform float2 iResolution;
    uniform float uTime;
    uniform float2 uTilt;

    float waveField(float2 p, float t) {
        float w1 = sin(p.x * 3.1 + t * 0.72 + cos(p.y * 2.4 - t * 0.54));
        float w2 = cos(p.y * 3.7 - t * 0.61 + sin(p.x * 2.9 + t * 0.48));
        float w3 = sin((p.x + p.y) * 2.2 - t * 0.42);
        return (w1 + w2 + w3) / 3.0;
    }

    half4 main(float2 fragCoord) {
        float2 res = max(iResolution, float2(1.0));
        float2 uv = fragCoord / res;
        float2 aspectUv = float2((uv.x - 0.5) * (res.x / max(res.y, 1.0)), uv.y - 0.5);
        float2 shifted = aspectUv + uTilt * float2(0.22, 0.18);

        float baseGrad = smoothstep(0.0, 1.0, uv.y);
        float3 deepOcean = mix(float3(0.024, 0.047, 0.094), float3(0.043, 0.086, 0.165), baseGrad);

        float2 orb1Center = float2(-0.36 + uTilt.x * 0.24, -0.26 + uTilt.y * 0.20);
        float2 orb2Center = float2(0.42 - uTilt.x * 0.20, 0.14 - uTilt.y * 0.18);
        float2 orb3Center = float2(-0.08 + uTilt.x * 0.15, 0.36 + uTilt.y * 0.15);

        float orb1 = exp(-dot(shifted - orb1Center, shifted - orb1Center) * 3.2);
        float orb2 = exp(-dot(shifted - orb2Center, shifted - orb2Center) * 2.8);
        float orb3 = exp(-dot(shifted - orb3Center, shifted - orb3Center) * 3.5);

        float field = waveField(shifted * 1.65, uTime);
        float caustic = pow(clamp(1.0 - abs(field) * 1.45, 0.0, 1.0), 3.6);

        float3 col = deepOcean;
        col += float3(0.06, 0.34, 0.56) * orb1 * 0.65;
        col += float3(0.05, 0.38, 0.36) * orb2 * 0.55;
        col += float3(0.22, 0.14, 0.44) * orb3 * 0.48;
        col += mix(float3(0.32, 0.80, 0.98), float3(0.45, 0.96, 0.84), clamp(uv.x, 0.0, 1.0)) * caustic * 0.24;

        return half4(clamp(col, 0.0, 1.0), 1.0);
    }
"""

private const val FROSTED_SURFACE_AGSL = """
    uniform float2 iResolution;
    uniform float2 iTilt;
    uniform float4 uTint;

    float hash21(float2 p) {
        return fract(sin(dot(floor(p), float2(127.1, 311.7))) * 43758.5453123);
    }

    half4 main(float2 fragCoord) {
        float2 res = max(iResolution, float2(1.0));
        float2 uv = fragCoord / res;
        float grain = hash21(fragCoord * 0.72) * 0.035;

        float topSheen = exp(-uv.y * 6.2) * 0.18;
        float bottomRim = exp(-(1.0 - uv.y) * 8.0) * 0.09;
        float leftRefract = exp(-uv.x * 18.0);
        float rightRefract = exp(-(1.0 - uv.x) * 18.0);

        float2 specCenter = clamp(float2(0.32 + iTilt.x * 0.36, 0.14 + iTilt.y * 0.26), float2(0.05), float2(0.95));
        float distSpec = length((uv - specCenter) * float2(1.0, 1.85));
        float specHighlight = exp(-distSpec * distSpec * 3.4) * 0.16;

        float3 prismTint = float3(
            leftRefract * 0.06 + rightRefract * 0.04,
            (leftRefract + rightRefract) * 0.07,
            rightRefract * 0.10 + leftRefract * 0.06
        );

        float3 surfaceRgb = mix(uTint.rgb, float3(0.84, 0.94, 1.0), 0.14 + grain) +
            prismTint +
            float3(topSheen + bottomRim + specHighlight);

        float alpha = clamp(uTint.a + topSheen * 0.35 + specHighlight * 0.25 + grain * 0.4, 0.12, 0.92);
        return half4(clamp(surfaceRgb, 0.0, 1.0) * alpha, alpha);
    }
"""

@Composable
fun rememberGyroTiltState(): FluidTiltState {
    val context = LocalContext.current
    var targetX by remember { mutableFloatStateOf(0f) }
    var targetY by remember { mutableFloatStateOf(0f) }
    var smoothX by remember { mutableFloatStateOf(0f) }
    var smoothY by remember { mutableFloatStateOf(0f) }

    DisposableEffect(context) {
        val sm = context.getSystemService(android.content.Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                val values = event?.values ?: return
                if (values.size < 2) return
                val nx = tanh((-values[0] / 5.5f).toDouble()).toFloat().coerceIn(-1f, 1f)
                val ny = tanh(((values[1] - 4.5f) / 6.0f).toDouble()).toFloat().coerceIn(-1f, 1f)
                targetX = nx
                targetY = ny
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        if (sm != null && sensor != null) {
            try {
                sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
            } catch (_: Exception) {
            }
        }

        onDispose {
            try {
                sm?.unregisterListener(listener)
            } catch (_: Exception) {
            }
        }
    }

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                val dt = if (lastNanos == 0L) 0.016f else ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = nanos
                val alpha = 1f - exp(-10f * dt)
                smoothX += (targetX - smoothX) * alpha
                smoothY += (targetY - smoothY) * alpha
            }
        }
    }

    return FluidTiltState(x = smoothX, y = smoothY)
}

@Composable
fun MyCoreLiquidGlassTheme(
    content: @Composable () -> Unit
) {
    val tilt = rememberGyroTiltState()
    val glassPointer = remember { GlassPointerState() }
    val colorScheme = darkColorScheme(
        primary = OneUiColors.SamsungBlue,
        secondary = OneUiColors.TealAccent,
        tertiary = OneUiColors.VioletAccent,
        background = OneUiColors.BgTop,
        surface = OneUiColors.CardBg,
        onPrimary = Color(0xFF04101A),
        onBackground = OneUiColors.TextPrimary,
        onSurface = OneUiColors.TextPrimary
    )

    CompositionLocalProvider(
        LocalFluidTilt provides tilt,
        LocalGlassPointer provides glassPointer
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MyCoreTypography,
            content = content
        )
    }
}

@Composable
fun LiquidGlassBackdrop(
    modifier: Modifier = Modifier
) {
    val tilt = LocalFluidTilt.current
    val infinite = rememberInfiniteTransition(label = "liquid_glass_backdrop")
    val timeSec by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI * 4.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "backdrop_time"
    )
    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RuntimeShader(LIQUID_CAUSTIC_BACKGROUND_AGSL)
        } else null
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        if (shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shader.setFloatUniform("iResolution", w, h)
            shader.setFloatUniform("uTime", timeSec)
            shader.setFloatUniform("uTilt", tilt.x, tilt.y)
            drawRect(brush = ShaderBrush(shader))
        } else {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(OneUiColors.BgTop, OneUiColors.BgBottom)
                )
            )
            val c1 = Offset(w * (0.24f + tilt.x * 0.08f), h * (0.22f + tilt.y * 0.06f))
            val c2 = Offset(w * (0.78f - tilt.x * 0.08f), h * (0.52f - tilt.y * 0.06f))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x3838BDF8), Color.Transparent),
                    center = c1,
                    radius = maxOf(w, h) * 0.55f
                ),
                center = c1,
                radius = maxOf(w, h) * 0.55f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x2E2DD4BF), Color.Transparent),
                    center = c2,
                    radius = maxOf(w, h) * 0.50f
                ),
                center = c2,
                radius = maxOf(w, h) * 0.50f
            )
        }
    }
}

@Composable
fun FluidFrostedGlassSurface(
    tintColor: Color,
    modifier: Modifier = Modifier
) {
    val tilt = LocalFluidTilt.current
    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RuntimeShader(FROSTED_SURFACE_AGSL)
        } else null
    }

    Canvas(modifier = modifier) {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        if (shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shader.setFloatUniform("iResolution", w, h)
            shader.setFloatUniform("iTilt", tilt.x, tilt.y)
            shader.setFloatUniform("uTint", tintColor.red, tintColor.green, tintColor.blue, tintColor.alpha)
            drawRect(brush = ShaderBrush(shader))
        } else {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.14f),
                        tintColor,
                        Color.White.copy(alpha = 0.05f)
                    )
                )
            )
        }
    }
}

@Composable
fun FluidRollingText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier
) {
    var displayedText by remember { mutableStateOf(text) }
    val pulse = remember { Animatable(0f) }

    LaunchedEffect(text) {
        if (text != displayedText) {
            pulse.snapTo(1f)
            displayedText = text
            pulse.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.55f, stiffness = 380f)
            )
        }
    }

    Box(modifier = modifier) {
        Text(
            text = displayedText,
            style = style.copy(color = color),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.graphicsLayer {
                val p = pulse.value
                translationY = -p * 5f
                val s = 1f + p * 0.03f
                scaleX = s
                scaleY = s
            }
        )
    }
}

internal fun createPlatformBlurEffect(radius: Float): androidx.compose.ui.graphics.RenderEffect? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || radius <= 0.1f) return null
    return AndroidRenderEffect.createBlurEffect(radius, radius, android.graphics.Shader.TileMode.CLAMP)
        .asComposeRenderEffect()
}

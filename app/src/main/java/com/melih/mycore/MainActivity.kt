package com.melih.mycore

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class ColorEngineTheme(val label: String) {
    AUTO("Auto"),
    CYAN("Ocean"),
    AURORA("Aurora"),
    EMBER("Ember")
}

data class EnginePalette(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val accent: Color
)

data class TelemetrySnapshot(
    val batteryPercent: Int = 0,
    val batteryTempC: Float = 0f,
    val batteryVoltageMv: Int = 0,
    val currentMa: Int = 0,
    val powerWatts: Float = 0f,
    val isCharging: Boolean = false,
    val chargeSource: String = "Battery",
    val batteryHealth: String = "Good",
    val usedRamGb: Float = 0f,
    val freeRamGb: Float = 0f,
    val totalRamGb: Float = 0f,
    val ramPercent: Int = 0
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color(0xFF050811),
                    surface = Color(0xFF0F172A),
                    primary = Color(0xFF38BDF8)
                )
            ) {
                MyCoreDashboard()
            }
        }
    }
}

@Composable
fun MyCoreDashboard() {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    var stats by remember { mutableStateOf(readTelemetry(context)) }
    var isLive by remember { mutableStateOf(true) }
    var heroExpanded by remember { mutableStateOf(false) }
    var ramExpanded by remember { mutableStateOf(false) }
    var selectedTheme by remember { mutableStateOf(ColorEngineTheme.AUTO) }
    var turboMotion by remember { mutableStateOf(false) }
    var pulseEnergy by remember { mutableFloatStateOf(0f) }

    val ramHistory = remember { mutableStateListOf<Float>() }
    val powerHistory = remember { mutableStateListOf<Float>() }

    LaunchedEffect(isLive) {
        while (isLive) {
            val fresh = readTelemetry(context)
            stats = fresh
            ramHistory.add(fresh.ramPercent.toFloat())
            if (ramHistory.size > 24) ramHistory.removeAt(0)
            powerHistory.add(fresh.powerWatts)
            if (powerHistory.size > 24) powerHistory.removeAt(0)
            delay(1500L)
        }
    }

    val targetPalette = remember(selectedTheme, stats.isCharging, stats.batteryTempC, stats.batteryPercent) {
        resolvePalette(selectedTheme, stats)
    }

    val primaryColor by animateColorAsState(targetPalette.primary, tween(900), label = "c1")
    val secondaryColor by animateColorAsState(targetPalette.secondary, tween(900), label = "c2")
    val tertiaryColor by animateColorAsState(targetPalette.tertiary, tween(900), label = "c3")
    val accentColor by animateColorAsState(targetPalette.accent, tween(600), label = "accent")

    fun triggerPulse() {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        pulseEnergy = 1f
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LiveAmbientColorEngine(
            primary = primaryColor,
            secondary = secondaryColor,
            tertiary = tertiaryColor,
            turboMode = turboMotion,
            pulseEnergy = pulseEnergy,
            onPulseDecay = { pulseEnergy = it }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "MyCore",
                        color = Color.White,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp
                    )
                    Text(
                        text = if (isLive) {
                            "${selectedTheme.label} Engine • ${if (turboMotion) "Turbo" else "Calm"}"
                        } else {
                            "Telemetry Paused"
                        },
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 13.sp
                    )
                }

                InteractivePill(
                    active = isLive,
                    accentColor = if (isLive) Color(0xFF22C55E) else Color(0xFFF59E0B),
                    onClick = {
                        isLive = !isLive
                        triggerPulse()
                    }
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (isLive) Color(0xFF22C55E) else Color(0xFFF59E0B))
                    )
                    Text(
                        text = if (isLive) "LIVE" else "PAUSED",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp
                    )
                }
            }

            // Interactive Battery Hero Card
            InteractiveGlassCard(
                accentBorder = accentColor.copy(alpha = if (heroExpanded) 0.55f else 0.22f),
                onClick = {
                    heroExpanded = !heroExpanded
                    triggerPulse()
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "CORE POWER",
                        color = accentColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp
                    )
                    Text(
                        text = if (stats.isCharging) "Charging • ${stats.chargeSource}" else "On Battery",
                        color = if (stats.isCharging) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.72f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = "${stats.batteryPercent}%",
                        color = Color.White,
                        fontSize = 48.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (heroExpanded) "Tap to collapse" else "Tap for live details",
                        color = Color.White.copy(alpha = 0.48f),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                LinearProgressIndicator(
                    progress = { (stats.batteryPercent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape),
                    color = accentColor,
                    trackColor = Color.White.copy(alpha = 0.12f),
                    strokeCap = StrokeCap.Round
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricPill(
                        label = "Temp",
                        value = String.format(Locale.US, "%.1f °C", stats.batteryTempC),
                        modifier = Modifier.weight(1f)
                    )
                    MetricPill(
                        label = "Voltage",
                        value = "${stats.batteryVoltageMv} mV",
                        modifier = Modifier.weight(1f)
                    )
                    MetricPill(
                        label = "Power",
                        value = String.format(Locale.US, "%.1f W", stats.powerWatts),
                        modifier = Modifier.weight(1f)
                    )
                }

                AnimatedVisibility(
                    visible = heroExpanded,
                    enter = fadeIn(tween(250)) + expandVertically(tween(300)),
                    exit = fadeOut(tween(200)) + shrinkVertically(tween(250))
                ) {
                    Column(modifier = Modifier.padding(top = 16.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Color.White.copy(alpha = 0.12f))
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MetricPill(
                                label = "Current",
                                value = "${abs(stats.currentMa)} mA",
                                modifier = Modifier.weight(1f)
                            )
                            MetricPill(
                                label = "Health",
                                value = stats.batteryHealth,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = "LIVE POWER FLOW (W)",
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        LiveSparkline(
                            samples = powerHistory,
                            lineColor = accentColor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                        )
                    }
                }
            }

            // Color Engine Interactive Controls
            GlassContainer {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "COLOR ENGINE",
                        color = Color.White.copy(alpha = 0.75f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp
                    )
                    InteractivePill(
                        active = turboMotion,
                        accentColor = accentColor,
                        onClick = {
                            turboMotion = !turboMotion
                            triggerPulse()
                        }
                    ) {
                        Text(
                            text = if (turboMotion) "TURBO FLOW" else "CALM FLOW",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ColorEngineTheme.entries.forEach { theme ->
                        val isSelected = selectedTheme == theme
                        InteractivePill(
                            active = isSelected,
                            accentColor = accentColor,
                            onClick = {
                                selectedTheme = theme
                                triggerPulse()
                            }
                        ) {
                            Text(
                                text = theme.label,
                                color = if (isSelected) Color.White else Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // Interactive Memory Card
            InteractiveGlassCard(
                accentBorder = secondaryColor.copy(alpha = if (ramExpanded) 0.55f else 0.22f),
                onClick = {
                    ramExpanded = !ramExpanded
                    triggerPulse()
                }
            ) {
                val ramProgress = if (stats.totalRamGb > 0f) {
                    (stats.usedRamGb / stats.totalRamGb).coerceIn(0f, 1f)
                } else 0f

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "MEMORY (RAM)",
                        color = Color(0xFFC4B5FD),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp
                    )
                    Text(
                        text = "${stats.ramPercent}% Used",
                        color = Color.White.copy(alpha = 0.75f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "%.1f / %.1f GB",
                            stats.usedRamGb,
                            stats.totalRamGb
                        ),
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (ramExpanded) "Hide graph" else "Tap for graph",
                        color = Color.White.copy(alpha = 0.48f),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                LinearProgressIndicator(
                    progress = { ramProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape),
                    color = Color(0xFFA78BFA),
                    trackColor = Color.White.copy(alpha = 0.12f),
                    strokeCap = StrokeCap.Round
                )

                AnimatedVisibility(
                    visible = ramExpanded,
                    enter = fadeIn(tween(250)) + expandVertically(tween(300)),
                    exit = fadeOut(tween(200)) + shrinkVertically(tween(250))
                ) {
                    Column(modifier = Modifier.padding(top = 16.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Color.White.copy(alpha = 0.12f))
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MetricPill(
                                label = "Available",
                                value = String.format(Locale.US, "%.1f GB", stats.freeRamGb),
                                modifier = Modifier.weight(1f)
                            )
                            MetricPill(
                                label = "Active",
                                value = String.format(Locale.US, "%.1f GB", stats.usedRamGb),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = "LIVE MEMORY TRACE (%)",
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        LiveSparkline(
                            samples = ramHistory,
                            lineColor = Color(0xFFA78BFA),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LiveAmbientColorEngine(
    primary: Color,
    secondary: Color,
    tertiary: Color,
    turboMode: Boolean,
    pulseEnergy: Float,
    onPulseDecay: (Float) -> Unit
) {
    var phase by remember { mutableFloatStateOf(0f) }
    val latestTurbo by rememberUpdatedState(turboMode)
    val latestPulse by rememberUpdatedState(pulseEnergy)

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceAtMost(0.05f)
                    val speed = (if (latestTurbo) 1.55f else 0.55f) + (latestPulse * 1.2f)
                    phase = (phase + dt * speed) % (2f * PI.toFloat() * 100f)
                    if (latestPulse > 0.005f) {
                        onPulseDecay((latestPulse - dt * 2.2f).coerceAtLeast(0f))
                    }
                }
                lastNanos = frameNanos
            }
        }
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        drawRect(color = Color(0xFF040710))

        val boost = 1f + (pulseEnergy * 0.22f)

        val orb1Center = Offset(
            x = w * (0.25f + 0.30f * sin(phase * 0.7f)),
            y = h * (0.18f + 0.14f * cos(phase * 0.5f))
        )
        val orb1Radius = (w * 0.85f * boost).coerceAtLeast(1f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = 0.42f + pulseEnergy * 0.16f), Color.Transparent),
                center = orb1Center,
                radius = orb1Radius
            ),
            radius = orb1Radius,
            center = orb1Center
        )

        val orb2Center = Offset(
            x = w * (0.78f + 0.25f * cos(phase * 0.6f)),
            y = h * (0.50f + 0.20f * sin(phase * 0.45f))
        )
        val orb2Radius = (w * 0.90f * boost).coerceAtLeast(1f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(secondary.copy(alpha = 0.36f + pulseEnergy * 0.14f), Color.Transparent),
                center = orb2Center,
                radius = orb2Radius
            ),
            radius = orb2Radius,
            center = orb2Center
        )

        val orb3Center = Offset(
            x = w * (0.45f + 0.32f * sin(phase * 0.4f + 2.1f)),
            y = h * (0.85f + 0.14f * cos(phase * 0.65f + 1.0f))
        )
        val orb3Radius = (w * 0.80f * boost).coerceAtLeast(1f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(tertiary.copy(alpha = 0.32f + pulseEnergy * 0.12f), Color.Transparent),
                center = orb3Center,
                radius = orb3Radius
            ),
            radius = orb3Radius,
            center = orb3Center
        )
    }
}

@Composable
fun InteractiveGlassCard(
    accentBorder: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.965f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "cardScale"
    )

    val glassBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = if (isPressed) 0.17f else 0.12f),
            Color.White.copy(alpha = 0.04f)
        )
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(26.dp))
            .background(glassBrush)
            .border(
                width = 1.dp,
                color = accentBorder,
                shape = RoundedCornerShape(26.dp)
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(20.dp)
    ) {
        content()
    }
}

@Composable
fun GlassContainer(content: @Composable () -> Unit) {
    val glassBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.10f),
            Color.White.copy(alpha = 0.04f)
        )
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(glassBrush)
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.16f),
                shape = RoundedCornerShape(24.dp)
            )
            .padding(16.dp)
    ) {
        content()
    }
}

@Composable
fun InteractivePill(
    active: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "pillScale"
    )

    Row(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(
                if (active) accentColor.copy(alpha = 0.24f)
                else Color.White.copy(alpha = 0.07f)
            )
            .border(
                width = 1.dp,
                color = if (active) accentColor.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.15f),
                shape = CircleShape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        content()
    }
}

@Composable
fun MetricPill(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Text(text = label, color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun LiveSparkline(
    samples: List<Float>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.22f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (samples.size < 2 || size.width <= 0f || size.height <= 0f) return@Canvas

            val minVal = (samples.minOrNull() ?: 0f) - 1f
            val maxVal = (samples.maxOrNull() ?: 1f) + 1f
            val range = (maxVal - minVal).coerceAtLeast(0.5f)
            val stepX = size.width / (samples.size - 1)

            val strokePath = Path()
            val fillPath = Path()

            samples.forEachIndexed { index, value ->
                val x = index * stepX
                val normY = ((value - minVal) / range).coerceIn(0f, 1f)
                val y = size.height - (normY * size.height)

                if (index == 0) {
                    strokePath.moveTo(x, y)
                    fillPath.moveTo(x, size.height)
                    fillPath.lineTo(x, y)
                } else {
                    strokePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }

            fillPath.lineTo(size.width, size.height)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(lineColor.copy(alpha = 0.30f), Color.Transparent)
                )
            )
            drawPath(
                path = strokePath,
                color = lineColor,
                style = Stroke(
                    width = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}

fun resolvePalette(theme: ColorEngineTheme, stats: TelemetrySnapshot): EnginePalette {
    return when (theme) {
        ColorEngineTheme.AUTO -> when {
            stats.batteryTempC >= 38f -> EnginePalette(
                primary = Color(0xFFEF4444),
                secondary = Color(0xFFF97316),
                tertiary = Color(0xFF7C2D12),
                accent = Color(0xFFFB923C)
            )
            stats.isCharging -> EnginePalette(
                primary = Color(0xFF06B6D4),
                secondary = Color(0xFF10B981),
                tertiary = Color(0xFF3B82F6),
                accent = Color(0xFF34D399)
            )
            stats.batteryPercent <= 20 -> EnginePalette(
                primary = Color(0xFFE11D48),
                secondary = Color(0xFFF43F5E),
                tertiary = Color(0xFF581C87),
                accent = Color(0xFFFB7185)
            )
            else -> EnginePalette(
                primary = Color(0xFF0284C7),
                secondary = Color(0xFF7C3AED),
                tertiary = Color(0xFF0F766E),
                accent = Color(0xFF38BDF8)
            )
        }
        ColorEngineTheme.CYAN -> EnginePalette(
            primary = Color(0xFF0284C7),
            secondary = Color(0xFF2563EB),
            tertiary = Color(0xFF06B6D4),
            accent = Color(0xFF38BDF8)
        )
        ColorEngineTheme.AURORA -> EnginePalette(
            primary = Color(0xFF10B981),
            secondary = Color(0xFF8B5CF6),
            tertiary = Color(0xFF06B6D4),
            accent = Color(0xFF34D399)
        )
        ColorEngineTheme.EMBER -> EnginePalette(
            primary = Color(0xFFF97316),
            secondary = Color(0xFFE11D48),
            tertiary = Color(0xFF9333EA),
            accent = Color(0xFFFB923C)
        )
    }
}

fun readTelemetry(context: Context): TelemetrySnapshot {
    val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
    val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
    val voltageMv = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
    val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL

    val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
    val chargeSource = when (plugged) {
        BatteryManager.BATTERY_PLUGGED_AC -> "AC Fast"
        BatteryManager.BATTERY_PLUGGED_USB -> "USB"
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
        else -> "Battery"
    }

    val healthCode = batteryIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_GOOD)
        ?: BatteryManager.BATTERY_HEALTH_GOOD
    val batteryHealth = when (healthCode) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
        BatteryManager.BATTERY_HEALTH_DEAD -> "Degraded"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "High Volt"
        BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
        else -> "Normal"
    }

    val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    val rawCurrent = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
    val currentMa = when {
        rawCurrent == Int.MIN_VALUE -> 0
        abs(rawCurrent) > 10000 -> rawCurrent / 1000
        else -> rawCurrent
    }
    val powerWatts = (abs(currentMa) * voltageMv) / 1_000_000f

    val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    activityManager.getMemoryInfo(memInfo)
    val totalGb = memInfo.totalMem / (1024f * 1024f * 1024f)
    val availGb = memInfo.availMem / (1024f * 1024f * 1024f)
    val usedGb = (totalGb - availGb).coerceAtLeast(0f)
    val ramPercent = if (totalGb > 0f) ((usedGb / totalGb) * 100f).toInt().coerceIn(0, 100) else 0

    return TelemetrySnapshot(
        batteryPercent = batteryPct,
        batteryTempC = tempTenths / 10f,
        batteryVoltageMv = voltageMv,
        currentMa = currentMa,
        powerWatts = powerWatts,
        isCharging = isCharging,
        chargeSource = chargeSource,
        batteryHealth = batteryHealth,
        usedRamGb = usedGb,
        freeRamGb = availGb,
        totalRamGb = totalGb,
        ramPercent = ramPercent
    )
}

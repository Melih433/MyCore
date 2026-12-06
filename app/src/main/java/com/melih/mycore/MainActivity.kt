package com.melih.mycore

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tanh

enum class MyCoreDestination(val label: String) {
    HUB("Merkez"),
    BATTERY("Pil"),
    ENGINE("Motor")
}

enum class ColorEngineTheme(val label: String) {
    AUTO("Otomatik"),
    LIQUID("Okyanus"),
    PRISM("Prizma"),
    EMBER("Alev")
}

data class EnginePalette(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val accent: Color
)

data class LiquidSettings(
    val theme: ColorEngineTheme = ColorEngineTheme.AUTO,
    val flowSpeed: Float = 1.0f,
    val prismStrength: Float = 1.0f,
    val elasticity: Float = 1.0f
)

data class BatterySnapshot(
    val percent: Int = 0,
    val tempC: Float = 0f,
    val voltageMv: Int = 0,
    val currentMa: Int = 0,
    val powerWatts: Float = 0f,
    val isCharging: Boolean = false,
    val statusText: String = "Deşarj",
    val chargeSource: String = "Pil",
    val health: String = "İyi",
    val technology: String = "Li-ion",
    val remainingMah: Int? = null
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
                    background = Color(0xFF040710),
                    surface = Color(0xFF0F172A),
                    primary = Color(0xFF38BDF8)
                )
            ) {
                MyCoreApp()
            }
        }
    }
}

@Composable
fun MyCoreApp() {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    var destination by remember { mutableStateOf(MyCoreDestination.HUB) }
    var settings by remember { mutableStateOf(LiquidSettings()) }
    var battery by remember { mutableStateOf(readBatterySnapshot(context)) }

    var globalTouch by remember { mutableStateOf(Offset.Unspecified) }
    var globalPulse by remember { mutableFloatStateOf(0f) }

    val powerHistory = remember { mutableStateListOf<Float>() }
    val tempHistory = remember { mutableStateListOf<Float>() }

    BackHandler(enabled = destination != MyCoreDestination.HUB) {
        destination = MyCoreDestination.HUB
        globalPulse = 0.8f
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    LaunchedEffect(Unit) {
        while (true) {
            val fresh = readBatterySnapshot(context)
            battery = fresh
            powerHistory.add(fresh.powerWatts)
            if (powerHistory.size > 26) powerHistory.removeAt(0)
            tempHistory.add(fresh.tempC)
            if (tempHistory.size > 26) tempHistory.removeAt(0)
            delay(1400L)
        }
    }

    val targetPalette = remember(settings.theme, battery.isCharging, battery.tempC, battery.percent) {
        resolvePalette(settings.theme, battery)
    }
    val primaryColor by animateColorAsState(targetPalette.primary, tween(850), label = "c1")
    val secondaryColor by animateColorAsState(targetPalette.secondary, tween(850), label = "c2")
    val tertiaryColor by animateColorAsState(targetPalette.tertiary, tween(850), label = "c3")
    val accentColor by animateColorAsState(targetPalette.accent, tween(600), label = "accent")

    fun pulse(at: Offset = Offset.Unspecified) {
        if (at != Offset.Unspecified) globalTouch = at
        globalPulse = 1f
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    globalTouch = down.position
                    globalPulse = 0.75f
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        globalTouch = change.position
                        if (globalPulse < 0.45f) globalPulse = 0.45f
                    }
                }
            }
    ) {
        LiveLiquidColorEngine(
            primary = primaryColor,
            secondary = secondaryColor,
            tertiary = tertiaryColor,
            flowSpeed = settings.flowSpeed,
            touchPoint = globalTouch,
            pulseEnergy = globalPulse,
            onPulseDecay = { globalPulse = it }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            AnimatedContent(
                targetState = destination,
                modifier = Modifier.weight(1f),
                transitionSpec = {
                    (fadeIn(tween(260)) + scaleIn(initialScale = 0.96f, animationSpec = tween(300)))
                        .togetherWith(
                            fadeOut(tween(180)) + scaleOut(targetScale = 0.98f, animationSpec = tween(220))
                        )
                },
                label = "pageTransition"
            ) { screen ->
                when (screen) {
                    MyCoreDestination.HUB -> HubScreen(
                        battery = battery,
                        settings = settings,
                        accentColor = accentColor,
                        onOpenBattery = {
                            pulse()
                            destination = MyCoreDestination.BATTERY
                        },
                        onOpenEngine = {
                            pulse()
                            destination = MyCoreDestination.ENGINE
                        },
                        onCycleTheme = {
                            val list = ColorEngineTheme.entries
                            val next = list[(list.indexOf(settings.theme) + 1) % list.size]
                            settings = settings.copy(theme = next)
                            pulse()
                        },
                        onTouchRipple = { pulse() }
                    )

                    MyCoreDestination.BATTERY -> BatteryDetailScreen(
                        battery = battery,
                        powerHistory = powerHistory,
                        tempHistory = tempHistory,
                        settings = settings,
                        accentColor = accentColor,
                        onBack = {
                            pulse()
                            destination = MyCoreDestination.HUB
                        },
                        onTouchRipple = { pulse() }
                    )

                    MyCoreDestination.ENGINE -> EngineStudioScreen(
                        settings = settings,
                        accentColor = accentColor,
                        onUpdateSettings = {
                            settings = it
                            globalPulse = 0.7f
                        },
                        onBack = {
                            pulse()
                            destination = MyCoreDestination.HUB
                        },
                        onTouchRipple = { pulse() }
                    )
                }
            }
        }

        LiquidFloatingDock(
            current = destination,
            accentColor = accentColor,
            prismStrength = settings.prismStrength,
            elasticity = settings.elasticity,
            onSelect = { target ->
                if (destination != target) {
                    destination = target
                }
                pulse()
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 14.dp)
        )
    }
}

@Composable
fun HubScreen(
    battery: BatterySnapshot,
    settings: LiquidSettings,
    accentColor: Color,
    onOpenBattery: () -> Unit,
    onOpenEngine: () -> Unit,
    onCycleTheme: () -> Unit,
    onTouchRipple: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Top Header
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
                    letterSpacing = (-0.6).sp
                )
                Text(
                    text = "Modüler Sistem Merkezi",
                    color = Color.White.copy(alpha = 0.60f),
                    fontSize = 13.sp
                )
            }

            LiquidGlassSurface(
                cornerRadius = 20.dp,
                prismStrength = settings.prismStrength,
                elasticity = settings.elasticity,
                accentColor = accentColor,
                onClick = onCycleTheme,
                onTouchStart = onTouchRipple,
                contentPaddingHorizontal = 14.dp,
                contentPaddingVertical = 9.dp
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                    Text(
                        text = settings.theme.label,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Unified General Hero Card
        LiquidGlassSurface(
            cornerRadius = 30.dp,
            prismStrength = settings.prismStrength,
            elasticity = settings.elasticity,
            accentColor = accentColor,
            onClick = onOpenBattery,
            onTouchStart = onTouchRipple,
            contentPaddingHorizontal = 22.dp,
            contentPaddingVertical = 22.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "GENEL DURUM",
                    color = accentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (battery.isCharging) Color(0xFF4ADE80) else accentColor)
                    )
                    Text(
                        text = if (battery.isCharging) "Şarj • ${battery.chargeSource}" else battery.statusText,
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = "${battery.percent}%",
                        color = Color.White,
                        fontSize = 56.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1.5).sp
                    )
                    Text(
                        text = String.format(
                            Locale.US,
                            "%.1f °C  •  %.1f W  •  %s",
                            battery.tempC,
                            battery.powerWatts,
                            battery.health
                        ),
                        color = Color.White.copy(alpha = 0.70f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.16f))
                        .border(1.dp, accentColor.copy(alpha = 0.45f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    BoltIcon(color = accentColor, modifier = Modifier.size(22.dp))
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            LinearProgressIndicator(
                progress = { (battery.percent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape),
                color = accentColor,
                trackColor = Color.White.copy(alpha = 0.12f),
                strokeCap = StrokeCap.Round
            )
        }

        // Good Lock Style Modules Section
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "EKLENTİLER",
                color = Color.White.copy(alpha = 0.58f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp
            )
            Text(
                text = "2 Aktif Modül",
                color = Color.White.copy(alpha = 0.42f),
                fontSize = 12.sp
            )
        }

        // Module 1: Battery Plugin
        GoodLockModuleCard(
            title = "Pil Merkezi",
            subtitle = "Akım, voltaj, sıcaklık, güç ve canlı grafik",
            badgeText = String.format(Locale.US, "%d%% • %.1f°C", battery.percent, battery.tempC),
            accentColor = Color(0xFF38BDF8),
            settings = settings,
            onClick = onOpenBattery,
            onTouchStart = onTouchRipple,
            icon = { BoltIcon(color = Color(0xFF38BDF8), modifier = Modifier.size(22.dp)) }
        )

        // Module 2: Liquid & Color Engine Plugin
        GoodLockModuleCard(
            title = "Cam & Renk Motoru",
            subtitle = "Prizma kırılması, su damlası esnekliği ve akış",
            badgeText = settings.theme.label,
            accentColor = Color(0xFFA78BFA),
            settings = settings,
            onClick = onOpenEngine,
            onTouchStart = onTouchRipple,
            icon = { DropletIcon(color = Color(0xFFA78BFA), modifier = Modifier.size(22.dp)) }
        )
    }
}

@Composable
fun GoodLockModuleCard(
    title: String,
    subtitle: String,
    badgeText: String,
    accentColor: Color,
    settings: LiquidSettings,
    onClick: () -> Unit,
    onTouchStart: () -> Unit,
    icon: @Composable () -> Unit
) {
    LiquidGlassSurface(
        cornerRadius = 26.dp,
        prismStrength = settings.prismStrength,
        elasticity = settings.elasticity,
        accentColor = accentColor,
        onClick = onClick,
        onTouchStart = onTouchStart,
        contentPaddingHorizontal = 18.dp,
        contentPaddingVertical = 18.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(accentColor.copy(alpha = 0.16f))
                    .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                icon()
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = badgeText,
                        color = accentColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    color = Color.White.copy(alpha = 0.62f),
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            ChevronRightIcon(
                color = Color.White.copy(alpha = 0.45f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
fun BatteryDetailScreen(
    battery: BatterySnapshot,
    powerHistory: List<Float>,
    tempHistory: List<Float>,
    settings: LiquidSettings,
    accentColor: Color,
    onBack: () -> Unit,
    onTouchRipple: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header with Back button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LiquidGlassSurface(
                cornerRadius = 18.dp,
                prismStrength = settings.prismStrength,
                elasticity = settings.elasticity,
                accentColor = accentColor,
                onClick = onBack,
                onTouchStart = onTouchRipple,
                contentPaddingHorizontal = 12.dp,
                contentPaddingVertical = 10.dp
            ) {
                ChevronLeftIcon(color = Color.White, modifier = Modifier.size(18.dp))
            }

            Column {
                Text(
                    text = "Pil Merkezi",
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (battery.isCharging) "Şarj Oluyor • ${battery.chargeSource}" else "Pil Kullanımında",
                    color = if (battery.isCharging) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.62f),
                    fontSize = 13.sp
                )
            }
        }

        // Main Battery Hero Readout
        LiquidGlassSurface(
            cornerRadius = 28.dp,
            prismStrength = settings.prismStrength,
            elasticity = settings.elasticity,
            accentColor = accentColor,
            onClick = null,
            onTouchStart = onTouchRipple,
            contentPaddingHorizontal = 22.dp,
            contentPaddingVertical = 20.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = "ŞARJ SEVİYESİ",
                        color = accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${battery.percent}%",
                        color = Color.White,
                        fontSize = 54.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1.5).sp
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = String.format(Locale.US, "%.2f W", battery.powerWatts),
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${abs(battery.currentMa)} mA",
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 13.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            LinearProgressIndicator(
                progress = { (battery.percent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(9.dp)
                    .clip(CircleShape),
                color = accentColor,
                trackColor = Color.White.copy(alpha = 0.12f),
                strokeCap = StrokeCap.Round
            )
        }

        // Detailed Metrics Grid (2x3)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BatteryMetricCard(
                label = "Sıcaklık",
                value = String.format(Locale.US, "%.1f °C", battery.tempC),
                accentColor = if (battery.tempC >= 38f) Color(0xFFFB923C) else accentColor,
                settings = settings,
                onTouchStart = onTouchRipple,
                modifier = Modifier.weight(1f)
            )
            BatteryMetricCard(
                label = "Voltaj",
                value = "${battery.voltageMv} mV",
                accentColor = accentColor,
                settings = settings,
                onTouchStart = onTouchRipple,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BatteryMetricCard(
                label = "Anlık Akım",
                value = "${abs(battery.currentMa)} mA",
                accentColor = accentColor,
                settings = settings,
                onTouchStart = onTouchRipple,
                modifier = Modifier.weight(1f)
            )
            BatteryMetricCard(
                label = "Kaynak",
                value = battery.chargeSource,
                accentColor = if (battery.isCharging) Color(0xFF4ADE80) else accentColor,
                settings = settings,
                onTouchStart = onTouchRipple,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BatteryMetricCard(
                label = "Pil Sağlığı",
                value = battery.health,
                accentColor = Color(0xFF34D399),
                settings = settings,
                onTouchStart = onTouchRipple,
                modifier = Modifier.weight(1f)
            )
            BatteryMetricCard(
                label = if (battery.remainingMah != null) "Kalan Kapasite" else "Teknoloji",
                value = if (battery.remainingMah != null) "${battery.remainingMah} mAh" else battery.technology,
                accentColor = Color(0xFFA78BFA),
                settings = settings,
                onTouchStart = onTouchRipple,
                modifier = Modifier.weight(1f)
            )
        }

        // Live Power Graph
        LiquidGlassSurface(
            cornerRadius = 24.dp,
            prismStrength = settings.prismStrength,
            elasticity = settings.elasticity,
            accentColor = accentColor,
            onClick = null,
            onTouchStart = onTouchRipple,
            contentPaddingHorizontal = 18.dp,
            contentPaddingVertical = 16.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "CANLI GÜÇ AKIŞI (W)",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.3.sp
                )
                Text(
                    text = String.format(Locale.US, "%.2f W", battery.powerWatts),
                    color = accentColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            LiveSparkline(
                samples = powerHistory,
                lineColor = accentColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
            )
        }

        // Live Temperature Graph
        LiquidGlassSurface(
            cornerRadius = 24.dp,
            prismStrength = settings.prismStrength,
            elasticity = settings.elasticity,
            accentColor = Color(0xFFFB923C),
            onClick = null,
            onTouchStart = onTouchRipple,
            contentPaddingHorizontal = 18.dp,
            contentPaddingVertical = 16.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "CANLI SICAKLIK (°C)",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.3.sp
                )
                Text(
                    text = String.format(Locale.US, "%.1f °C", battery.tempC),
                    color = Color(0xFFFB923C),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            LiveSparkline(
                samples = tempHistory,
                lineColor = Color(0xFFFB923C),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
            )
        }
    }
}

@Composable
fun BatteryMetricCard(
    label: String,
    value: String,
    accentColor: Color,
    settings: LiquidSettings,
    onTouchStart: () -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassSurface(
        modifier = modifier,
        cornerRadius = 22.dp,
        prismStrength = settings.prismStrength,
        elasticity = settings.elasticity,
        accentColor = accentColor,
        onClick = null,
        onTouchStart = onTouchStart,
        contentPaddingHorizontal = 16.dp,
        contentPaddingVertical = 14.dp
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.56f),
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = value,
            color = Color.White,
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun EngineStudioScreen(
    settings: LiquidSettings,
    accentColor: Color,
    onUpdateSettings: (LiquidSettings) -> Unit,
    onBack: () -> Unit,
    onTouchRipple: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LiquidGlassSurface(
                cornerRadius = 18.dp,
                prismStrength = settings.prismStrength,
                elasticity = settings.elasticity,
                accentColor = accentColor,
                onClick = onBack,
                onTouchStart = onTouchRipple,
                contentPaddingHorizontal = 12.dp,
                contentPaddingVertical = 10.dp
            ) {
                ChevronLeftIcon(color = Color.White, modifier = Modifier.size(18.dp))
            }

            Column {
                Text(
                    text = "Cam & Renk Motoru",
                    color = Color.White,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Optik kırılma ve su damlası fiziği",
                    color = Color.White.copy(alpha = 0.62f),
                    fontSize = 13.sp
                )
            }
        }

        // Interactive Test Droplet Pad
        LiquidGlassSurface(
            cornerRadius = 28.dp,
            prismStrength = settings.prismStrength,
            elasticity = settings.elasticity,
            accentColor = accentColor,
            onClick = null,
            onTouchStart = onTouchRipple,
            contentPaddingHorizontal = 22.dp,
            contentPaddingVertical = 26.dp
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "SIVI CAM TEST ALANI",
                    color = accentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Basılı tutup sağa-sola çek",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Gökkuşağı kırılması ve esnemeyi anlık hisset",
                    color = Color.White.copy(alpha = 0.60f),
                    fontSize = 12.sp
                )
            }
        }

        // Palette Selector
        LiquidGlassSurface(
            cornerRadius = 24.dp,
            prismStrength = settings.prismStrength,
            elasticity = settings.elasticity,
            accentColor = accentColor,
            onClick = null,
            onTouchStart = onTouchRipple,
            contentPaddingHorizontal = 18.dp,
            contentPaddingVertical = 16.dp
        ) {
            Text(
                text = "RENK PALETİ",
                color = Color.White.copy(alpha = 0.70f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp
            )
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ColorEngineTheme.entries.forEach { theme ->
                    val active = settings.theme == theme
                    LiquidGlassSurface(
                        modifier = Modifier.weight(1f),
                        cornerRadius = 16.dp,
                        prismStrength = if (active) settings.prismStrength * 1.2f else 0.4f,
                        elasticity = settings.elasticity,
                        accentColor = if (active) accentColor else Color.White.copy(alpha = 0.25f),
                        onClick = { onUpdateSettings(settings.copy(theme = theme)) },
                        onTouchStart = onTouchRipple,
                        contentPaddingHorizontal = 6.dp,
                        contentPaddingVertical = 10.dp
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = theme.label,
                                color = if (active) Color.White else Color.White.copy(alpha = 0.65f),
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Sliders for Flow Speed, Prism Refraction, Elasticity
        LiquidGlassSurface(
            cornerRadius = 24.dp,
            prismStrength = settings.prismStrength,
            elasticity = settings.elasticity,
            accentColor = accentColor,
            onClick = null,
            onTouchStart = onTouchRipple,
            contentPaddingHorizontal = 18.dp,
            contentPaddingVertical = 18.dp
        ) {
            EngineSliderRow(
                title = "Arka Plan Akış Hızı",
                valueLabel = String.format(Locale.US, "%.1fx", settings.flowSpeed),
                value = settings.flowSpeed,
                range = 0.3f..2.5f,
                accentColor = accentColor,
                onChange = { onUpdateSettings(settings.copy(flowSpeed = it)) }
            )
            Spacer(modifier = Modifier.height(14.dp))
            EngineSliderRow(
                title = "Gökkuşağı Kırılması",
                valueLabel = "${(settings.prismStrength * 100).toInt()}%",
                value = settings.prismStrength,
                range = 0.3f..1.6f,
                accentColor = accentColor,
                onChange = { onUpdateSettings(settings.copy(prismStrength = it)) }
            )
            Spacer(modifier = Modifier.height(14.dp))
            EngineSliderRow(
                title = "Su Damlası Esnekliği",
                valueLabel = "${(settings.elasticity * 100).toInt()}%",
                value = settings.elasticity,
                range = 0.4f..1.6f,
                accentColor = accentColor,
                onChange = { onUpdateSettings(settings.copy(elasticity = it)) }
            )
        }
    }
}

@Composable
fun EngineSliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accentColor: Color,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(text = valueLabel, color = accentColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = accentColor,
                inactiveTrackColor = Color.White.copy(alpha = 0.16f)
            )
        )
    }
}

/**
 * Core Liquid Glass Surface:
 * - Volume-preserving jelly stretch (scaleX/scaleY + rubber-band pull + 3D tilt)
 * - Finger-tracking magnifying lens flare + RGB chromatic rainbow dispersion
 * - Spring snap-back on release so card & text flex organically together
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    prismStrength: Float = 1f,
    elasticity: Float = 1f,
    accentColor: Color = Color(0xFF38BDF8),
    onClick: (() -> Unit)? = null,
    onTouchStart: (() -> Unit)? = null,
    contentPaddingHorizontal: Dp = 20.dp,
    contentPaddingVertical: Dp = 18.dp,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var isPressed by remember { mutableStateOf(false) }
    var touchPos by remember { mutableStateOf(Offset.Zero) }
    var dragDelta by remember { mutableStateOf(Offset.Zero) }

    val latestClick by rememberUpdatedState(onClick)
    val latestTouchStart by rememberUpdatedState(onTouchStart)

    val pullXTarget = if (isPressed) {
        tanh(dragDelta.x.toDouble() / 130.0).toFloat() * 24f * elasticity
    } else 0f
    val pullYTarget = if (isPressed) {
        tanh(dragDelta.y.toDouble() / 130.0).toFloat() * 18f * elasticity
    } else 0f

    val jellySpring = spring<Float>(
        dampingRatio = 0.38f,
        stiffness = 280f
    )

    val animPullX by animateFloatAsState(pullXTarget, jellySpring, label = "pullX")
    val animPullY by animateFloatAsState(pullYTarget, jellySpring, label = "pullY")
    val touchGlow by animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec = tween(durationMillis = if (isPressed) 110 else 360),
        label = "touchGlow"
    )

    val pressMagnify = if (isPressed) 0.032f * elasticity else 0f
    val targetScaleX = 1f + pressMagnify + abs(animPullX) * 0.0042f - abs(animPullY) * 0.0020f
    val targetScaleY = 1f + pressMagnify + abs(animPullY) * 0.0042f - abs(animPullX) * 0.0020f

    val animScaleX by animateFloatAsState(targetScaleX, jellySpring, label = "sx")
    val animScaleY by animateFloatAsState(targetScaleY, jellySpring, label = "sy")

    val rotYTarget = if (isPressed && boxSize.width > 0) {
        ((touchPos.x / boxSize.width) - 0.5f) * 8f * elasticity
    } else 0f
    val rotXTarget = if (isPressed && boxSize.height > 0) {
        (0.5f - (touchPos.y / boxSize.height)) * 8f * elasticity
    } else 0f

    val animRotX by animateFloatAsState(rotXTarget, jellySpring, label = "rx")
    val animRotY by animateFloatAsState(rotYTarget, jellySpring, label = "ry")

    val shape = RoundedCornerShape(cornerRadius)
    val radiusPx = with(density) { cornerRadius.toPx() }

    Column(
        modifier = modifier
            .onSizeChanged { boxSize = it }
            .graphicsLayer {
                translationX = animPullX
                translationY = animPullY
                scaleX = animScaleX
                scaleY = animScaleY
                rotationX = animRotX
                rotationY = animRotY
                cameraDistance = 14f * density.density
            }
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.14f + touchGlow * 0.07f),
                        Color.White.copy(alpha = 0.05f + touchGlow * 0.03f)
                    )
                )
            )
            .drawWithContent {
                drawContent()

                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@drawWithContent

                val center = Offset(w * 0.5f, h * 0.5f)
                val activePoint = if (touchPos == Offset.Zero) center else touchPos
                val prism = prismStrength.coerceIn(0.2f, 1.8f)

                // Top specular glass sheen
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.16f + touchGlow * 0.08f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = h * 0.45f
                    ),
                    cornerRadius = CornerRadius(radiusPx, radiusPx)
                )

                // Prismatic chromatic rainbow edge rim
                val rimAlpha = (0.28f + touchGlow * 0.55f) * prism.coerceAtMost(1.2f)
                drawRoundRect(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color(0xFF38BDF8).copy(alpha = rimAlpha),
                            Color(0xFFA855F7).copy(alpha = rimAlpha),
                            Color(0xFFF43F5E).copy(alpha = rimAlpha),
                            Color(0xFFFBBF24).copy(alpha = rimAlpha * 0.9f),
                            Color(0xFF34D399).copy(alpha = rimAlpha),
                            Color.White.copy(alpha = (0.35f + touchGlow * 0.55f)),
                            Color(0xFF38BDF8).copy(alpha = rimAlpha)
                        ),
                        center = Offset(
                            x = center.x + (activePoint.x - center.x) * 0.45f,
                            y = center.y + (activePoint.y - center.y) * 0.45f
                        )
                    ),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    style = Stroke(width = (1.2f + touchGlow * 1.1f).dp.toPx())
                )

                // Finger-following magnifying water droplet + RGB rainbow chromatic dispersion
                if (touchGlow > 0.01f) {
                    val dropletRadius = (minOf(w, h) * 0.62f).coerceIn(110f, 240f)
                    val dirX = ((activePoint.x - center.x) / w).coerceIn(-1f, 1f)
                    val dirY = ((activePoint.y - center.y) / h).coerceIn(-1f, 1f)
                    val dispShift = 10f * prism

                    // Red spectral channel offset outward
                    val redCenter = Offset(activePoint.x + dirX * dispShift + 5f, activePoint.y + dirY * dispShift + 4f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFFFF3B6B).copy(alpha = 0.24f * touchGlow * prism),
                                Color.Transparent
                            ),
                            center = redCenter,
                            radius = dropletRadius
                        ),
                        radius = dropletRadius,
                        center = redCenter,
                        blendMode = BlendMode.Screen
                    )

                    // Green spectral channel centered
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFF34D399).copy(alpha = 0.18f * touchGlow * prism),
                                Color.Transparent
                            ),
                            center = activePoint,
                            radius = dropletRadius * 0.92f
                        ),
                        radius = dropletRadius * 0.92f,
                        center = activePoint,
                        blendMode = BlendMode.Screen
                    )

                    // Cyan/Blue spectral channel offset inward
                    val blueCenter = Offset(activePoint.x - dirX * dispShift - 5f, activePoint.y - dirY * dispShift - 4f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFF38BDF8).copy(alpha = 0.28f * touchGlow * prism),
                                Color.Transparent
                            ),
                            center = blueCenter,
                            radius = dropletRadius * 0.88f
                        ),
                        radius = dropletRadius * 0.88f,
                        center = blueCenter,
                        blendMode = BlendMode.Screen
                    )

                    // Bright convex liquid droplet core specular highlight
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.34f * touchGlow),
                                accentColor.copy(alpha = 0.14f * touchGlow),
                                Color.Transparent
                            ),
                            center = activePoint,
                            radius = dropletRadius * 0.62f
                        ),
                        radius = dropletRadius * 0.62f,
                        center = activePoint,
                        blendMode = BlendMode.Screen
                    )

                    // Opposite-side caustic light bounce
                    val causticCenter = Offset(w - activePoint.x * 0.85f, h - activePoint.y * 0.85f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.20f * touchGlow * prism),
                                Color.Transparent
                            ),
                            center = causticCenter,
                            radius = dropletRadius * 0.7f
                        ),
                        radius = dropletRadius * 0.7f,
                        center = causticCenter,
                        blendMode = BlendMode.Screen
                    )
                }
            }
            .pointerInput(elasticity) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    touchPos = down.position
                    dragDelta = Offset.Zero
                    latestTouchStart?.invoke()

                    val start = down.position
                    var maxMove = 0f
                    var consumedByParent = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        touchPos = change.position
                        val delta = change.position - start
                        val dist = hypot(delta.x, delta.y)
                        if (dist > maxMove) maxMove = dist

                        if (change.isConsumed) {
                            consumedByParent = true
                            break
                        }
                        dragDelta = delta
                    }

                    isPressed = false
                    dragDelta = Offset.Zero
                    if (!consumedByParent && maxMove < 32f) {
                        latestClick?.invoke()
                    }
                }
            }
            .padding(horizontal = contentPaddingHorizontal, vertical = contentPaddingVertical)
    ) {
        content()
    }
}

/**
 * Floating iOS / ColorOS style Liquid Glass Bottom Dock:
 * Drag your finger horizontally across tabs to stretch the magnifying rainbow water droplet!
 */
@Composable
fun LiquidFloatingDock(
    current: MyCoreDestination,
    accentColor: Color,
    prismStrength: Float,
    elasticity: Float,
    onSelect: (MyCoreDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    val destinations = MyCoreDestination.entries
    val selectedIndex = destinations.indexOf(current).coerceAtLeast(0)
    var dockWidthPx by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    var velocityStretch by remember { mutableFloatStateOf(0f) }

    val latestSelect by rememberUpdatedState(onSelect)

    val targetFraction = if (isDragging) dragFraction else selectedIndex.toFloat()
    val animFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(dampingRatio = 0.48f, stiffness = 340f),
        label = "dockFraction"
    )
    val animDragGlow by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = tween(180),
        label = "dockGlow"
    )
    val animStretch by animateFloatAsState(
        targetValue = if (isDragging) (1f + abs(velocityStretch).coerceAtMost(0.22f) * elasticity) else 1f,
        animationSpec = spring(dampingRatio = 0.36f, stiffness = 280f),
        label = "dockStretch"
    )

    val dockShape = CircleShape

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(66.dp)
            .onSizeChanged { dockWidthPx = it.width.toFloat() }
            .clip(dockShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF141C2E).copy(alpha = 0.86f),
                        Color(0xFF0A0F1D).copy(alpha = 0.92f)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.28f),
                        accentColor.copy(alpha = 0.25f),
                        Color.White.copy(alpha = 0.14f)
                    )
                ),
                shape = dockShape
            )
            .pointerInput(destinations.size) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (dockWidthPx <= 0f) return@awaitEachGesture
                    val tabWidth = dockWidthPx / destinations.size
                    isDragging = true
                    var lastX = down.position.x
                    dragFraction = ((down.position.x / tabWidth) - 0.5f)
                        .coerceIn(0f, (destinations.size - 1).toFloat())

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val dx = change.position.x - lastX
                        lastX = change.position.x
                        velocityStretch = (dx / 38f).coerceIn(-0.25f, 0.25f)
                        dragFraction = ((change.position.x / tabWidth) - 0.5f)
                            .coerceIn(0f, (destinations.size - 1).toFloat())
                        change.consume()
                    }

                    val snappedIndex = (dragFraction + 0.5f).toInt().coerceIn(0, destinations.lastIndex)
                    isDragging = false
                    velocityStretch = 0f
                    latestSelect(destinations[snappedIndex])
                }
            }
            .padding(6.dp)
    ) {
        // Sliding Liquid Glass Droplet Indicator with Rainbow Refraction
        Canvas(modifier = Modifier.fillMaxSize()) {
            val count = destinations.size
            if (size.width <= 0f || size.height <= 0f) return@Canvas
            val slotWidth = size.width / count
            val pillW = (slotWidth * animStretch).coerceAtMost(size.width)
            val pillH = size.height * (1f - (animStretch - 1f) * 0.45f)
            val centerX = (animFraction + 0.5f) * slotWidth
            val left = (centerX - pillW / 2f).coerceIn(0f, size.width - pillW)
            val top = (size.height - pillH) / 2f
            val corner = pillH / 2f
            val prism = prismStrength.coerceIn(0.3f, 1.6f)

            // Chromatic RGB outer bloom under droplet
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFF38BDF8).copy(alpha = (0.28f + animDragGlow * 0.25f) * prism),
                        Color(0xFFA855F7).copy(alpha = (0.22f + animDragGlow * 0.22f) * prism),
                        Color(0xFFF43F5E).copy(alpha = (0.24f + animDragGlow * 0.22f) * prism)
                    ),
                    startX = left,
                    endX = left + pillW
                ),
                topLeft = Offset(left, top),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(corner, corner)
            )

            // Inner frosted glass body
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.28f + animDragGlow * 0.14f),
                        Color.White.copy(alpha = 0.08f)
                    ),
                    startY = top,
                    endY = top + pillH
                ),
                topLeft = Offset(left, top),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(corner, corner)
            )

            // Rainbow refractive border around the water droplet
            drawRoundRect(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color(0xFF38BDF8).copy(alpha = 0.85f * prism),
                        Color(0xFFA855F7).copy(alpha = 0.80f * prism),
                        Color(0xFFF43F5E).copy(alpha = 0.80f * prism),
                        Color(0xFFFBBF24).copy(alpha = 0.75f * prism),
                        Color.White.copy(alpha = 0.90f),
                        Color(0xFF38BDF8).copy(alpha = 0.85f * prism)
                    ),
                    center = Offset(left + pillW / 2f, top + pillH / 2f)
                ),
                topLeft = Offset(left, top),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(corner, corner),
                style = Stroke(width = (1.3f + animDragGlow * 0.8f).dp.toPx())
            )
        }

        // Tab labels that magnify & stretch when the droplet passes over them
        Row(modifier = Modifier.fillMaxSize()) {
            destinations.forEachIndexed { index, dest ->
                val proximity = (1f - abs(animFraction - index)).coerceIn(0f, 1f)
                val magnify = 1f + (proximity * (0.10f + animDragGlow * 0.08f))
                val labelColor = Color.White.copy(alpha = 0.52f + proximity * 0.48f)

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = magnify * (1f + (animStretch - 1f) * 0.35f * proximity)
                            scaleY = magnify
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when (dest) {
                        MyCoreDestination.HUB -> GridHubIcon(color = labelColor, modifier = Modifier.size(16.dp))
                        MyCoreDestination.BATTERY -> BoltIcon(color = labelColor, modifier = Modifier.size(16.dp))
                        MyCoreDestination.ENGINE -> DropletIcon(color = labelColor, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = dest.label,
                        color = labelColor,
                        fontSize = 13.sp,
                        fontWeight = if (proximity > 0.5f) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun LiveLiquidColorEngine(
    primary: Color,
    secondary: Color,
    tertiary: Color,
    flowSpeed: Float,
    touchPoint: Offset,
    pulseEnergy: Float,
    onPulseDecay: (Float) -> Unit
) {
    var phase by remember { mutableFloatStateOf(0f) }
    val latestSpeed by rememberUpdatedState(flowSpeed)
    val latestPulse by rememberUpdatedState(pulseEnergy)

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceAtMost(0.05f)
                    val speed = (0.65f * latestSpeed) + (latestPulse * 1.1f)
                    phase = (phase + dt * speed) % (2f * PI.toFloat() * 100f)
                    if (latestPulse > 0.005f) {
                        onPulseDecay((latestPulse - dt * 1.9f).coerceAtLeast(0f))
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

        val boost = 1f + pulseEnergy * 0.20f

        val c1 = Offset(
            x = w * (0.22f + 0.34f * sin(phase * 0.72f)),
            y = h * (0.16f + 0.16f * cos(phase * 0.52f))
        )
        val r1 = (w * 0.92f * boost).coerceAtLeast(1f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = 0.46f + pulseEnergy * 0.16f), Color.Transparent),
                center = c1,
                radius = r1
            ),
            radius = r1,
            center = c1
        )

        val c2 = Offset(
            x = w * (0.80f + 0.28f * cos(phase * 0.60f)),
            y = h * (0.52f + 0.22f * sin(phase * 0.44f))
        )
        val r2 = (w * 0.96f * boost).coerceAtLeast(1f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(secondary.copy(alpha = 0.40f + pulseEnergy * 0.14f), Color.Transparent),
                center = c2,
                radius = r2
            ),
            radius = r2,
            center = c2
        )

        val c3 = Offset(
            x = w * (0.44f + 0.34f * sin(phase * 0.46f + 2.1f)),
            y = h * (0.86f + 0.15f * cos(phase * 0.62f + 1.0f))
        )
        val r3 = (w * 0.88f * boost).coerceAtLeast(1f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(tertiary.copy(alpha = 0.36f + pulseEnergy * 0.14f), Color.Transparent),
                center = c3,
                radius = r3
            ),
            radius = r3,
            center = c3
        )

        // Interactive ambient bloom directly under finger
        if (touchPoint != Offset.Unspecified && pulseEnergy > 0.02f) {
            val touchRadius = (w * 0.55f * (0.8f + pulseEnergy * 0.4f)).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.14f * pulseEnergy),
                        primary.copy(alpha = 0.24f * pulseEnergy),
                        Color.Transparent
                    ),
                    center = touchPoint,
                    radius = touchRadius
                ),
                radius = touchRadius,
                center = touchPoint,
                blendMode = BlendMode.Screen
            )
        }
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
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black.copy(alpha = 0.24f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (size.width <= 0f || size.height <= 0f) return@Canvas
            if (samples.size < 2) {
                drawLine(
                    color = lineColor.copy(alpha = 0.45f),
                    start = Offset(0f, size.height * 0.5f),
                    end = Offset(size.width, size.height * 0.5f),
                    strokeWidth = 2.dp.toPx()
                )
                return@Canvas
            }

            val minVal = (samples.minOrNull() ?: 0f) - 0.5f
            val maxVal = (samples.maxOrNull() ?: 1f) + 0.5f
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
                    colors = listOf(lineColor.copy(alpha = 0.34f), Color.Transparent)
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

// Crisp Custom Vector Icons (No extra Gradle dependencies needed)

@Composable
fun BoltIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.58f, h * 0.08f)
            lineTo(w * 0.22f, h * 0.54f)
            lineTo(w * 0.48f, h * 0.54f)
            lineTo(w * 0.40f, h * 0.92f)
            lineTo(w * 0.78f, h * 0.44f)
            lineTo(w * 0.52f, h * 0.44f)
            close()
        }
        drawPath(path = path, color = color)
    }
}

@Composable
fun DropletIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.5f, h * 0.08f)
            cubicTo(w * 0.85f, h * 0.48f, w * 0.88f, h * 0.88f, w * 0.5f, h * 0.90f)
            cubicTo(w * 0.12f, h * 0.88f, w * 0.15f, h * 0.48f, w * 0.5f, h * 0.08f)
            close()
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun GridHubIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val s = size.minDimension
        val box = s * 0.36f
        val gap = s * 0.14f
        val offset = (s - (box * 2 + gap)) / 2f
        val r = CornerRadius(box * 0.32f, box * 0.32f)
        val stroke = Stroke(width = 1.8.dp.toPx())
        drawRoundRect(color, Offset(offset, offset), Size(box, box), r, style = stroke)
        drawRoundRect(color, Offset(offset + box + gap, offset), Size(box, box), r, style = stroke)
        drawRoundRect(color, Offset(offset, offset + box + gap), Size(box, box), r, style = stroke)
        drawRoundRect(color, Offset(offset + box + gap, offset + box + gap), Size(box, box), r, style = stroke)
    }
}

@Composable
fun ChevronRightIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val path = Path().apply {
            moveTo(size.width * 0.30f, size.height * 0.16f)
            lineTo(size.width * 0.72f, size.height * 0.50f)
            lineTo(size.width * 0.30f, size.height * 0.84f)
        }
        drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun ChevronLeftIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val path = Path().apply {
            moveTo(size.width * 0.68f, size.height * 0.18f)
            lineTo(size.width * 0.28f, size.height * 0.50f)
            lineTo(size.width * 0.68f, size.height * 0.82f)
        }
        drawPath(path, color, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

fun resolvePalette(theme: ColorEngineTheme, battery: BatterySnapshot): EnginePalette {
    return when (theme) {
        ColorEngineTheme.AUTO -> when {
            battery.tempC >= 38f -> EnginePalette(
                primary = Color(0xFFEF4444),
                secondary = Color(0xFFF97316),
                tertiary = Color(0xFF7C2D12),
                accent = Color(0xFFFB923C)
            )
            battery.isCharging -> EnginePalette(
                primary = Color(0xFF06B6D4),
                secondary = Color(0xFF10B981),
                tertiary = Color(0xFF3B82F6),
                accent = Color(0xFF34D399)
            )
            battery.percent <= 20 -> EnginePalette(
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
        ColorEngineTheme.LIQUID -> EnginePalette(
            primary = Color(0xFF0284C7),
            secondary = Color(0xFF2563EB),
            tertiary = Color(0xFF06B6D4),
            accent = Color(0xFF38BDF8)
        )
        ColorEngineTheme.PRISM -> EnginePalette(
            primary = Color(0xFF10B981),
            secondary = Color(0xFF8B5CF6),
            tertiary = Color(0xFFEC4899),
            accent = Color(0xFFC084FC)
        )
        ColorEngineTheme.EMBER -> EnginePalette(
            primary = Color(0xFFF97316),
            secondary = Color(0xFFE11D48),
            tertiary = Color(0xFF9333EA),
            accent = Color(0xFFFB923C)
        )
    }
}

fun readBatterySnapshot(context: Context): BatterySnapshot {
    val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val percent = if (level >= 0 && scale > 0) (level * 100) / scale else 0
    val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
    val voltageMv = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
    val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL

    val statusText = when (status) {
        BatteryManager.BATTERY_STATUS_CHARGING -> "Şarj Oluyor"
        BatteryManager.BATTERY_STATUS_FULL -> "Tam Dolu"
        BatteryManager.BATTERY_STATUS_DISCHARGING -> "Deşarj"
        else -> "Hazır"
    }

    val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
    val chargeSource = when (plugged) {
        BatteryManager.BATTERY_PLUGGED_AC -> "AC Hızlı"
        BatteryManager.BATTERY_PLUGGED_USB -> "USB"
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Kablosuz"
        else -> "Pil"
    }

    val healthCode = batteryIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_GOOD)
        ?: BatteryManager.BATTERY_HEALTH_GOOD
    val health = when (healthCode) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "İyi"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Aşırı Sıcak"
        BatteryManager.BATTERY_HEALTH_DEAD -> "Zayıf"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Yüksek Voltaj"
        BatteryManager.BATTERY_HEALTH_COLD -> "Soğuk"
        else -> "Normal"
    }

    val technology = batteryIntent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)
        ?.takeIf { it.isNotBlank() } ?: "Li-ion"

    val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    val rawCurrent = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
    val currentMa = when {
        rawCurrent == Int.MIN_VALUE -> 0
        abs(rawCurrent) > 10000 -> rawCurrent / 1000
        else -> rawCurrent
    }
    val powerWatts = (abs(currentMa) * voltageMv) / 1_000_000f

    val chargeCounter = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
    val remainingMah = if (chargeCounter > 0 && chargeCounter != Int.MIN_VALUE) {
        chargeCounter / 1000
    } else {
        null
    }

    return BatterySnapshot(
        percent = percent,
        tempC = tempTenths / 10f,
        voltageMv = voltageMv,
        currentMa = currentMa,
        powerWatts = powerWatts,
        isCharging = isCharging,
        statusText = statusText,
        chargeSource = chargeSource,
        health = health,
        technology = technology,
        remainingMah = remainingMah
    )
}

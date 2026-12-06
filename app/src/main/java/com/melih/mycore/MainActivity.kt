package com.melih.mycore

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.runtime.mutableIntStateOf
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
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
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
    val flowSpeed: Float = 0.85f,
    val prismStrength: Float = 1.0f,
    val elasticity: Float = 1.0f
)

data class BatterySnapshot(
    val percent: Int = 0,
    val tempC: Float = 0f,
    val thermalLabel: String = "Normal",
    val voltageMv: Int = 0,
    val powerWatts: Float = 0f,
    val smoothedWatts: Float = 0f,
    val peakWatts: Float = 0f,
    val isCharging: Boolean = false,
    val statusText: String = "Deşarj",
    val chargeSource: String = "Pil",
    val health: String = "İyi",
    val technology: String = "Li-ion",
    val remainingMah: Int? = null,
    val chargeEtaText: String? = null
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
    var battery by remember { mutableStateOf(readBatterySnapshot(context, previousSmoothedW = null, previousPeakW = 0f)) }

    val powerHistory = remember { mutableStateListOf<Float>() }
    val tempHistory = remember { mutableStateListOf<Float>() }

    BackHandler(enabled = destination != MyCoreDestination.HUB) {
        destination = MyCoreDestination.HUB
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    LaunchedEffect(Unit) {
        var lastSmoothed: Float? = null
        var sessionPeak = 0f
        var lastChargingState: Boolean? = null

        while (true) {
            val rawCheck = readBatterySnapshot(context, previousSmoothedW = null, previousPeakW = 0f)
            if (lastChargingState != null && lastChargingState != rawCheck.isCharging) {
                sessionPeak = 0f
                lastSmoothed = null
            }
            lastChargingState = rawCheck.isCharging

            val fresh = readBatterySnapshot(
                context = context,
                previousSmoothedW = lastSmoothed,
                previousPeakW = sessionPeak
            )
            lastSmoothed = fresh.smoothedWatts
            sessionPeak = fresh.peakWatts
            battery = fresh

            powerHistory.add(fresh.smoothedWatts)
            if (powerHistory.size > 28) powerHistory.removeAt(0)
            tempHistory.add(fresh.tempC)
            if (tempHistory.size > 28) tempHistory.removeAt(0)

            delay(1400L)
        }
    }

    val targetPalette = remember(settings.theme, battery.isCharging, battery.tempC, battery.percent) {
        resolvePalette(settings.theme, battery)
    }
    val primaryColor by animateColorAsState(targetPalette.primary, tween(1100), label = "c1")
    val secondaryColor by animateColorAsState(targetPalette.secondary, tween(1100), label = "c2")
    val tertiaryColor by animateColorAsState(targetPalette.tertiary, tween(1100), label = "c3")
    val accentColor by animateColorAsState(targetPalette.accent, tween(700), label = "accent")

    Box(modifier = Modifier.fillMaxSize()) {
        // Stable, glitch-free ambient color engine (independent of touch/dock drags)
        LiveLiquidColorEngine(
            primary = primaryColor,
            secondary = secondaryColor,
            tertiary = tertiaryColor,
            flowSpeed = settings.flowSpeed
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
                    (fadeIn(tween(240)) + scaleIn(initialScale = 0.975f, animationSpec = tween(260)))
                        .togetherWith(
                            fadeOut(tween(170)) + scaleOut(targetScale = 0.985f, animationSpec = tween(200))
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
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            destination = MyCoreDestination.BATTERY
                        },
                        onOpenEngine = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            destination = MyCoreDestination.ENGINE
                        },
                        onCycleTheme = {
                            val list = ColorEngineTheme.entries
                            val next = list[(list.indexOf(settings.theme) + 1) % list.size]
                            settings = settings.copy(theme = next)
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    )

                    MyCoreDestination.BATTERY -> BatteryDetailScreen(
                        battery = battery,
                        powerHistory = powerHistory,
                        tempHistory = tempHistory,
                        settings = settings,
                        accentColor = accentColor,
                        onBack = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            destination = MyCoreDestination.HUB
                        }
                    )

                    MyCoreDestination.ENGINE -> EngineStudioScreen(
                        settings = settings,
                        accentColor = accentColor,
                        onUpdateSettings = { settings = it },
                        onBack = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            destination = MyCoreDestination.HUB
                        }
                    )
                }
            }
        }

        LiquidFloatingDock(
            current = destination,
            prismStrength = settings.prismStrength,
            elasticity = settings.elasticity,
            onSelect = { target ->
                if (destination != target) {
                    destination = target
                }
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
    onCycleTheme: () -> Unit
) {
    var scrollLocked by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState(), enabled = !scrollLocked)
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
                onScrollLockChanged = { scrollLocked = it },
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
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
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
            onScrollLockChanged = { scrollLocked = it },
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
                        text = buildString {
                            append(String.format(Locale.US, "%.1f °C  •  %.1f W", battery.tempC, battery.smoothedWatts))
                            if (battery.remainingMah != null) {
                                append("  •  ${battery.remainingMah} mAh")
                            }
                        },
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.16f))
                        .border(1.dp, accentColor.copy(alpha = 0.40f), CircleShape),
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
            subtitle = "Şarj gücü, kalan mAh, sıcaklık ve canlı grafikler",
            badgeText = String.format(Locale.US, "%d%% • %.1f°C", battery.percent, battery.tempC),
            accentColor = Color(0xFF38BDF8),
            settings = settings,
            onClick = onOpenBattery,
            onScrollLockChanged = { scrollLocked = it },
            icon = { BoltIcon(color = Color(0xFF38BDF8), modifier = Modifier.size(22.dp)) }
        )

        // Module 2: Liquid & Color Engine Plugin
        GoodLockModuleCard(
            title = "Cam & Renk Motoru",
            subtitle = "Su damlası fiziği, ışık kırılması ve renk akışı",
            badgeText = settings.theme.label,
            accentColor = Color(0xFFA78BFA),
            settings = settings,
            onClick = onOpenEngine,
            onScrollLockChanged = { scrollLocked = it },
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
    onScrollLockChanged: (Boolean) -> Unit,
    icon: @Composable () -> Unit
) {
    LiquidGlassSurface(
        cornerRadius = 26.dp,
        prismStrength = settings.prismStrength,
        elasticity = settings.elasticity,
        accentColor = accentColor,
        onClick = onClick,
        onScrollLockChanged = onScrollLockChanged,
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
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = badgeText,
                        color = accentColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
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
    onBack: () -> Unit
) {
    var scrollLocked by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState(), enabled = !scrollLocked)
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
                onScrollLockChanged = { scrollLocked = it },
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
                    text = if (battery.isCharging) {
                        val eta = battery.chargeEtaText?.let { " • $it" } ?: ""
                        "Şarj Oluyor • ${battery.chargeSource}$eta"
                    } else {
                        "Pil Kullanımında • ${battery.thermalLabel}"
                    },
                    color = if (battery.isCharging) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.62f),
                    fontSize = 13.sp
                )
            }
        }

        // Main Battery Hero Readout (No mA, clean Watt & Charge Level)
        LiquidGlassSurface(
            cornerRadius = 28.dp,
            prismStrength = settings.prismStrength,
            elasticity = settings.elasticity,
            accentColor = accentColor,
            onClick = null,
            onScrollLockChanged = { scrollLocked = it },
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
                        text = if (battery.isCharging) "ŞARJ GÜCÜ" else "TÜKETİM",
                        color = Color.White.copy(alpha = 0.52f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = String.format(Locale.US, "%.2f W", battery.smoothedWatts),
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = String.format(Locale.US, "Zirve %.1f W", battery.peakWatts),
                        color = Color.White.copy(alpha = 0.58f),
                        fontSize = 12.sp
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

        // Detailed Metrics Grid (2x3, mA removed, live mAh & Peak Watt included)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BatteryMetricCard(
                label = "Sıcaklık",
                value = String.format(Locale.US, "%.1f °C", battery.tempC),
                subLabel = battery.thermalLabel,
                accentColor = if (battery.tempC >= 38f) Color(0xFFFB923C) else accentColor,
                settings = settings,
                onScrollLockChanged = { scrollLocked = it },
                modifier = Modifier.weight(1f)
            )
            BatteryMetricCard(
                label = "Voltaj",
                value = "${battery.voltageMv} mV",
                subLabel = String.format(Locale.US, "%.2f V", battery.voltageMv / 1000f),
                accentColor = accentColor,
                settings = settings,
                onScrollLockChanged = { scrollLocked = it },
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BatteryMetricCard(
                label = "Kalan Kapasite",
                value = battery.remainingMah?.let { "$it mAh" } ?: "Ölçülüyor",
                subLabel = "Anlık mevcut yük",
                accentColor = Color(0xFFA78BFA),
                settings = settings,
                onScrollLockChanged = { scrollLocked = it },
                modifier = Modifier.weight(1f)
            )
            BatteryMetricCard(
                label = "Kaynak",
                value = battery.chargeSource,
                subLabel = battery.chargeEtaText ?: battery.statusText,
                accentColor = if (battery.isCharging) Color(0xFF4ADE80) else accentColor,
                settings = settings,
                onScrollLockChanged = { scrollLocked = it },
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
                subLabel = battery.technology,
                accentColor = Color(0xFF34D399),
                settings = settings,
                onScrollLockChanged = { scrollLocked = it },
                modifier = Modifier.weight(1f)
            )
            BatteryMetricCard(
                label = "Zirve Güç",
                value = String.format(Locale.US, "%.2f W", battery.peakWatts),
                subLabel = if (battery.isCharging) "Oturum maks. şarj" else "Oturum maks. yük",
                accentColor = accentColor,
                settings = settings,
                onScrollLockChanged = { scrollLocked = it },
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
            onScrollLockChanged = { scrollLocked = it },
            contentPaddingHorizontal = 18.dp,
            contentPaddingVertical = 16.dp
        ) {
            val avgPower = if (powerHistory.isNotEmpty()) powerHistory.average().toFloat() else battery.smoothedWatts
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CANLI GÜÇ AKIŞI (W)",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.3.sp
                )
                Text(
                    text = String.format(Locale.US, "Ort %.1f W • %.2f W", avgPower, battery.smoothedWatts),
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
            onScrollLockChanged = { scrollLocked = it },
            contentPaddingHorizontal = 18.dp,
            contentPaddingVertical = 16.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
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
    subLabel: String,
    accentColor: Color,
    settings: LiquidSettings,
    onScrollLockChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassSurface(
        modifier = modifier,
        cornerRadius = 22.dp,
        prismStrength = settings.prismStrength,
        elasticity = settings.elasticity,
        accentColor = accentColor,
        onClick = null,
        onScrollLockChanged = onScrollLockChanged,
        contentPaddingHorizontal = 16.dp,
        contentPaddingVertical = 14.dp
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.56f),
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = value,
            color = Color.White,
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subLabel,
            color = Color.White.copy(alpha = 0.45f),
            fontSize = 11.sp,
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
    onBack: () -> Unit
) {
    var scrollLocked by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState(), enabled = !scrollLocked)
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
                onScrollLockChanged = { scrollLocked = it },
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

        // Dedicated Test Pad (always locks scroll so screen never wobbles while testing)
        LiquidGlassSurface(
            cornerRadius = 28.dp,
            prismStrength = settings.prismStrength,
            elasticity = settings.elasticity,
            accentColor = accentColor,
            onClick = null,
            alwaysLockScroll = true,
            onScrollLockChanged = { scrollLocked = it },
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
                    text = "Basılı tutup hafifçe gezdir",
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Ekran sabit kalır, cam kırılması parmağını izler",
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
            onScrollLockChanged = { scrollLocked = it },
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
                        prismStrength = if (active) settings.prismStrength else 0.35f,
                        elasticity = settings.elasticity,
                        accentColor = if (active) accentColor else Color.White.copy(alpha = 0.25f),
                        onClick = { onUpdateSettings(settings.copy(theme = theme)) },
                        onScrollLockChanged = { scrollLocked = it },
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
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        // Sliders
        LiquidGlassSurface(
            cornerRadius = 24.dp,
            prismStrength = settings.prismStrength,
            elasticity = settings.elasticity,
            accentColor = accentColor,
            onClick = null,
            onScrollLockChanged = { scrollLocked = it },
            contentPaddingHorizontal = 18.dp,
            contentPaddingVertical = 18.dp
        ) {
            EngineSliderRow(
                title = "Arka Plan Akış Hızı",
                valueLabel = String.format(Locale.US, "%.1fx", settings.flowSpeed),
                value = settings.flowSpeed,
                range = 0.3f..2.2f,
                accentColor = accentColor,
                onChange = { onUpdateSettings(settings.copy(flowSpeed = it)) }
            )
            Spacer(modifier = Modifier.height(14.dp))
            EngineSliderRow(
                title = "Optik Kırılma Şiddeti",
                valueLabel = "${(settings.prismStrength * 100).toInt()}%",
                value = settings.prismStrength,
                range = 0.3f..1.5f,
                accentColor = accentColor,
                onChange = { onUpdateSettings(settings.copy(prismStrength = it)) }
            )
            Spacer(modifier = Modifier.height(14.dp))
            EngineSliderRow(
                title = "Su Damlası Esnekliği",
                valueLabel = "${(settings.elasticity * 100).toInt()}%",
                value = settings.elasticity,
                range = 0.5f..1.4f,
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
 * Refined, restrained Liquid Glass Surface:
 * - Locks parent scroll automatically on hold (~130ms) so the screen stays rock-solid while playing
 * - Tight, subtle physics (small pull, minimal 3D tilt, damped spring — no wild bouncing)
 * - Clean transparent glass sheen + subtle finger-tracking specular refraction
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    prismStrength: Float = 1f,
    elasticity: Float = 1f,
    accentColor: Color = Color(0xFF38BDF8),
    onClick: (() -> Unit)? = null,
    alwaysLockScroll: Boolean = false,
    onScrollLockChanged: ((Boolean) -> Unit)? = null,
    contentPaddingHorizontal: Dp = 20.dp,
    contentPaddingVertical: Dp = 18.dp,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var isPressed by remember { mutableStateOf(false) }
    var isHoldLocked by remember { mutableStateOf(false) }
    var touchPos by remember { mutableStateOf(Offset.Zero) }
    var dragDelta by remember { mutableStateOf(Offset.Zero) }

    val latestClick by rememberUpdatedState(onClick)
    val latestScrollLock by rememberUpdatedState(onScrollLockChanged)

    // Hold-to-lock scroll so playing with a card never drags the whole screen
    LaunchedEffect(isPressed, alwaysLockScroll) {
        if (isPressed) {
            if (alwaysLockScroll) {
                isHoldLocked = true
                latestScrollLock?.invoke(true)
            } else {
                delay(130L)
                if (isPressed) {
                    isHoldLocked = true
                    latestScrollLock?.invoke(true)
                }
            }
        } else {
            if (isHoldLocked) {
                isHoldLocked = false
                latestScrollLock?.invoke(false)
            }
        }
    }

    // Controlled, refined pull (max ~6.5px instead of wild 24px)
    val pullXTarget = if (isPressed && isHoldLocked) {
        tanh(dragDelta.x.toDouble() / 160.0).toFloat() * 6.5f * elasticity
    } else 0f
    val pullYTarget = if (isPressed && isHoldLocked) {
        tanh(dragDelta.y.toDouble() / 160.0).toFloat() * 5.0f * elasticity
    } else 0f

    // Tight, well-damped spring (no excessive jelly wobble)
    val refinedSpring = spring<Float>(
        dampingRatio = 0.72f,
        stiffness = 440f
    )

    val animPullX by animateFloatAsState(pullXTarget, refinedSpring, label = "pullX")
    val animPullY by animateFloatAsState(pullYTarget, refinedSpring, label = "pullY")
    val touchGlow by animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec = tween(durationMillis = if (isPressed) 110 else 280),
        label = "touchGlow"
    )

    val targetScaleX = if (isPressed) {
        0.992f + abs(animPullX) * 0.0018f
    } else 1f
    val targetScaleY = if (isPressed) {
        0.992f + abs(animPullY) * 0.0018f
    } else 1f

    val animScaleX by animateFloatAsState(targetScaleX, refinedSpring, label = "sx")
    val animScaleY by animateFloatAsState(targetScaleY, refinedSpring, label = "sy")

    val rotYTarget = if (isPressed && isHoldLocked && boxSize.width > 0) {
        ((touchPos.x / boxSize.width) - 0.5f) * 2.6f * elasticity
    } else 0f
    val rotXTarget = if (isPressed && isHoldLocked && boxSize.height > 0) {
        (0.5f - (touchPos.y / boxSize.height)) * 2.6f * elasticity
    } else 0f

    val animRotX by animateFloatAsState(rotXTarget, refinedSpring, label = "rx")
    val animRotY by animateFloatAsState(rotYTarget, refinedSpring, label = "ry")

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
                cameraDistance = 16f * density.density
            }
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.13f + touchGlow * 0.05f),
                        Color.White.copy(alpha = 0.045f + touchGlow * 0.02f)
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
                val prism = prismStrength.coerceIn(0.2f, 1.5f)

                // Subtle top specular glass reflection
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.15f + touchGlow * 0.06f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = h * 0.42f
                    ),
                    cornerRadius = CornerRadius(radiusPx, radiusPx)
                )

                // Clean frosted glass border with delicate edge sheen (not loud rainbow)
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.28f + touchGlow * 0.26f),
                            Color.White.copy(alpha = 0.08f + touchGlow * 0.10f),
                            accentColor.copy(alpha = (0.14f + touchGlow * 0.22f) * prism.coerceAtMost(1.1f))
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(w, h)
                    ),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    style = Stroke(width = (1.0f + touchGlow * 0.5f).dp.toPx())
                )

                // Finger-tracking transparent water lens highlight + delicate spectral edge dispersion
                if (touchGlow > 0.01f) {
                    val dropletRadius = (minOf(w, h) * 0.52f).coerceIn(95f, 200f)
                    val dirX = ((activePoint.x - center.x) / w).coerceIn(-1f, 1f)
                    val dirY = ((activePoint.y - center.y) / h).coerceIn(-1f, 1f)
                    val dispShift = 6f * prism

                    // Subtle optical RGB rim dispersion
                    val redCenter = Offset(activePoint.x + dirX * dispShift + 3f, activePoint.y + dirY * dispShift + 2f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFFFF4D7D).copy(alpha = 0.11f * touchGlow * prism),
                                Color.Transparent
                            ),
                            center = redCenter,
                            radius = dropletRadius
                        ),
                        radius = dropletRadius,
                        center = redCenter,
                        blendMode = BlendMode.Screen
                    )

                    val blueCenter = Offset(activePoint.x - dirX * dispShift - 3f, activePoint.y - dirY * dispShift - 2f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFF38BDF8).copy(alpha = 0.13f * touchGlow * prism),
                                Color.Transparent
                            ),
                            center = blueCenter,
                            radius = dropletRadius * 0.9f
                        ),
                        radius = dropletRadius * 0.9f,
                        center = blueCenter,
                        blendMode = BlendMode.Screen
                    )

                    // Clear convex water specular gleam right under finger
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.24f * touchGlow),
                                Color.White.copy(alpha = 0.06f * touchGlow),
                                Color.Transparent
                            ),
                            center = activePoint,
                            radius = dropletRadius * 0.58f
                        ),
                        radius = dropletRadius * 0.58f,
                        center = activePoint,
                        blendMode = BlendMode.Screen
                    )
                }
            }
            .pointerInput(alwaysLockScroll) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startPos = down.position
                    val downTime = System.currentTimeMillis()
                    isPressed = true
                    touchPos = startPos
                    dragDelta = Offset.Zero

                    var maxMove = 0f
                    var yieldedToScroll = false

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break

                            val delta = change.position - startPos
                            val dist = hypot(delta.x, delta.y)
                            if (dist > maxMove) maxMove = dist

                            val elapsed = System.currentTimeMillis() - downTime

                            // If user immediately swipes vertically before hold lock kicks in -> release cleanly to page scroll
                            if (!alwaysLockScroll && !isHoldLocked && elapsed < 130L &&
                                abs(delta.y) > 20f && abs(delta.y) > abs(delta.x) * 1.15f
                            ) {
                                yieldedToScroll = true
                                isPressed = false
                                dragDelta = Offset.Zero
                                break
                            }

                            if (!alwaysLockScroll && !isHoldLocked && change.isConsumed) {
                                yieldedToScroll = true
                                isPressed = false
                                dragDelta = Offset.Zero
                                break
                            }

                            touchPos = change.position
                            dragDelta = delta

                            // Once hold-locked (or on test pad), consume movement so screen remains 100% still
                            if (alwaysLockScroll || isHoldLocked) {
                                change.consume()
                            }
                        }
                    } finally {
                        val wasTap = !yieldedToScroll && maxMove < 26f && (System.currentTimeMillis() - downTime) < 420L
                        isPressed = false
                        dragDelta = Offset.Zero
                        if (wasTap) {
                            latestClick?.invoke()
                        }
                    }
                }
            }
            .padding(horizontal = contentPaddingHorizontal, vertical = contentPaddingVertical)
    ) {
        content()
    }
}

/**
 * Pure Transparent Liquid Water Bottom Dock (Apple / ColorOS Liquid Glass style):
 * - Crystal-clear transparent water droplet (no solid rainbow paint)
 * - 3-stage surface-tension physics:
 *   1. Leading edge stretches out first while trailing tail holds onto the current tab
 *   2. Whole droplet stretches gently under tension
 *   3. Breaks free (snaps) with crisp haptic tick & settles on target tab with controlled bounce
 * - Text & icons stretch slightly and show delicate optical RGB rainbow chromatic dispersion inside the water lens
 */
@Composable
fun LiquidFloatingDock(
    current: MyCoreDestination,
    prismStrength: Float,
    elasticity: Float,
    onSelect: (MyCoreDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val destinations = MyCoreDestination.entries
    val selectedIndex = destinations.indexOf(current).coerceAtLeast(0)

    var dockWidthPx by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var anchorIndex by remember { mutableIntStateOf(selectedIndex) }
    var fingerSlot by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    var moveDir by remember { mutableIntStateOf(0) } // +1 moving right, -1 moving left
    var landingCooldown by remember { mutableStateOf(false) }

    val latestSelect by rememberUpdatedState(onSelect)

    LaunchedEffect(selectedIndex, isDragging) {
        if (!isDragging) {
            if (selectedIndex != anchorIndex) {
                moveDir = if (selectedIndex > anchorIndex) 1 else -1
                anchorIndex = selectedIndex
            }
            fingerSlot = selectedIndex.toFloat()
        }
    }

    // Compute asymmetric left/right edges for real surface-tension droplet physics
    val elast = elasticity.coerceIn(0.5f, 1.4f)
    val (targetLeft, targetRight) = remember(isDragging, anchorIndex, fingerSlot, landingCooldown, elast) {
        if (!isDragging || landingCooldown) {
            anchorIndex.toFloat() to (anchorIndex + 1).toFloat()
        } else {
            val pull = (fingerSlot - anchorIndex.toFloat()).coerceIn(-0.62f, 0.62f)
            if (pull >= 0f) {
                // Stage 1: Right edge stretches first; Stage 2: Tail starts yielding past 0.16
                val leadStretch = pull * 0.74f * elast
                val tailCreep = ((pull - 0.16f).coerceAtLeast(0f)) * 0.44f * elast
                (anchorIndex.toFloat() + tailCreep) to ((anchorIndex + 1).toFloat() + leadStretch)
            } else {
                // Stage 1: Left edge stretches first; Stage 2: Right tail yields past -0.16
                val leadStretch = pull * 0.74f * elast
                val tailCreep = ((pull + 0.16f).coerceAtMost(0f)) * 0.44f * elast
                (anchorIndex.toFloat() + leadStretch) to ((anchorIndex + 1).toFloat() + tailCreep)
            }
        }
    }

    // Asymmetric springs: leading edge moves quicker, trailing tail snaps in behind with liquid bounce!
    val leadSpring = spring<Float>(dampingRatio = 0.60f, stiffness = 500f)
    val tailSpring = spring<Float>(dampingRatio = 0.50f, stiffness = 250f)

    val leftSpring = if (moveDir < 0) leadSpring else tailSpring
    val rightSpring = if (moveDir > 0) leadSpring else tailSpring

    val animLeft by animateFloatAsState(targetLeft, leftSpring, label = "dropLeft")
    val animRight by animateFloatAsState(targetRight, rightSpring, label = "dropRight")
    val dragFocus by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = tween(160),
        label = "dragFocus"
    )

    val dropletCenterSlot = (animLeft + animRight) * 0.5f - 0.5f
    val dropletWidthSlots = (animRight - animLeft).coerceAtLeast(0.85f)
    val stretchAmount = (dropletWidthSlots - 1f).coerceAtLeast(0f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(66.dp)
            .onSizeChanged { dockWidthPx = it.width.toFloat() }
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF101726).copy(alpha = 0.74f),
                        Color(0xFF080D18).copy(alpha = 0.84f)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.24f),
                        Color.White.copy(alpha = 0.08f),
                        Color.White.copy(alpha = 0.14f)
                    )
                ),
                shape = CircleShape
            )
            .pointerInput(destinations.size) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (dockWidthPx <= 0f) return@awaitEachGesture
                    val slotWidth = dockWidthPx / destinations.size
                    val startX = down.position.x
                    val tappedIndex = (startX / slotWidth).toInt().coerceIn(0, destinations.lastIndex)

                    var moved = false
                    var lastX = startX

                    if (tappedIndex == anchorIndex) {
                        isDragging = true
                        landingCooldown = false
                        fingerSlot = ((startX / slotWidth) - 0.5f).coerceIn(0f, (destinations.size - 1).toFloat())
                    }

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break

                        val dxTotal = abs(change.position.x - startX)
                        val dxStep = change.position.x - lastX
                        lastX = change.position.x

                        if (dxTotal > 14f) {
                            moved = true
                            if (!isDragging) {
                                isDragging = true
                                landingCooldown = false
                            }
                        }

                        if (isDragging) {
                            val currentSlot = ((change.position.x / slotWidth) - 0.5f)
                                .coerceIn(0f, (destinations.size - 1).toFloat())
                            fingerSlot = currentSlot

                            // Clear post-snap cooldown once finger catches up to new anchor center or reverses
                            if (landingCooldown) {
                                val crossedCenter = (moveDir > 0 && currentSlot >= anchorIndex.toFloat()) ||
                                    (moveDir < 0 && currentSlot <= anchorIndex.toFloat())
                                val reversed = (moveDir > 0 && dxStep < -4f && currentSlot < anchorIndex - 0.42f) ||
                                    (moveDir < 0 && dxStep > 4f && currentSlot > anchorIndex + 0.42f)
                                if (crossedCenter || reversed) {
                                    landingCooldown = false
                                }
                            }

                            val pull = currentSlot - anchorIndex.toFloat()
                            val breakThreshold = 0.52f

                            // Stage 3: Surface tension breaks -> Detach & spring-snap to next tab!
                            if (!landingCooldown && pull > breakThreshold && anchorIndex < destinations.lastIndex) {
                                moveDir = 1
                                anchorIndex += 1
                                landingCooldown = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                latestSelect(destinations[anchorIndex])
                            } else if (!landingCooldown && pull < -breakThreshold && anchorIndex > 0) {
                                moveDir = -1
                                anchorIndex -= 1
                                landingCooldown = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                latestSelect(destinations[anchorIndex])
                            }

                            change.consume()
                        }
                    }

                    isDragging = false
                    landingCooldown = false
                    if (!moved && tappedIndex != anchorIndex) {
                        moveDir = if (tappedIndex > anchorIndex) 1 else -1
                        anchorIndex = tappedIndex
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        latestSelect(destinations[tappedIndex])
                    } else {
                        latestSelect(destinations[anchorIndex])
                    }
                }
            }
            .padding(6.dp)
    ) {
        // Crystal-Clear Transparent Water Droplet Lens (NO neon rainbow fill)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val count = destinations.size
            if (size.width <= 0f || size.height <= 0f) return@Canvas

            val slotW = size.width / count
            val rawLeft = (animLeft * slotW).coerceIn(0f, size.width - slotW * 0.6f)
            val rawRight = (animRight * slotW).coerceIn(rawLeft + slotW * 0.6f, size.width)
            val pillW = (rawRight - rawLeft).coerceAtLeast(1f)

            // Volume preservation: gently thins vertically as water stretches horizontally
            val heightRatio = (1f / sqrt(dropletWidthSlots)).coerceIn(0.84f, 1.03f)
            val pillH = (size.height * heightRatio).coerceAtLeast(1f)
            val top = (size.height - pillH) * 0.5f
            val corner = pillH * 0.5f

            // Subtle clear-water refraction interior (pure transparent glass, light top & bottom meniscus)
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.22f + dragFocus * 0.08f),
                        Color.White.copy(alpha = 0.05f + dragFocus * 0.02f),
                        Color.White.copy(alpha = 0.03f),
                        Color.White.copy(alpha = 0.14f + dragFocus * 0.06f)
                    ),
                    startY = top,
                    endY = top + pillH
                ),
                topLeft = Offset(rawLeft, top),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(corner, corner)
            )

            // Crisp top specular light reflection inside the curved water meniscus
            val specPadX = pillW * 0.14f
            val specH = pillH * 0.34f
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.32f + dragFocus * 0.14f),
                        Color.Transparent
                    ),
                    startY = top + 2f,
                    endY = top + 2f + specH
                ),
                topLeft = Offset(rawLeft + specPadX, top + 2f),
                size = Size((pillW - specPadX * 2f).coerceAtLeast(1f), specH),
                cornerRadius = CornerRadius(specH * 0.5f, specH * 0.5f)
            )

            // Crystal-clear glass rim (bright top-left & bottom-right light catch, transparent sides)
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.72f + dragFocus * 0.18f),
                        Color.White.copy(alpha = 0.16f),
                        Color.White.copy(alpha = 0.10f),
                        Color.White.copy(alpha = 0.45f + dragFocus * 0.15f)
                    ),
                    start = Offset(rawLeft, top),
                    end = Offset(rawLeft + pillW, top + pillH)
                ),
                topLeft = Offset(rawLeft, top),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(corner, corner),
                style = Stroke(width = (1.15f + dragFocus * 0.35f).dp.toPx())
            )
        }

        // Tab Labels: Magnify, stretch, and show delicate optical RGB rainbow fringe when inside the water droplet
        Row(modifier = Modifier.fillMaxSize()) {
            destinations.forEachIndexed { index, dest ->
                val overlap = (1f - abs(dropletCenterSlot - index) * 1.15f).coerceIn(0f, 1f)
                val magnify = 1f + overlap * (0.075f + dragFocus * 0.045f)
                val textStretchX = magnify * (1f + stretchAmount * 0.24f * overlap)
                val textAlpha = 0.54f + overlap * 0.46f

                // Optical chromatic aberration on text edges intensifies as droplet glides & stretches over the tab
                val chromaPx = (overlap * (0.65f + stretchAmount * 3.8f + dragFocus * 1.25f) * prismStrength)
                    .coerceIn(0f, 3.6f)

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = textStretchX
                            scaleY = magnify
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (chromaPx > 0.25f) {
                        // Left cyan spectral refraction fringe
                        DockTabContent(
                            dest = dest,
                            color = Color(0xFF38BDF8).copy(alpha = (0.48f * overlap * prismStrength).coerceIn(0f, 0.65f)),
                            bold = overlap > 0.5f,
                            modifier = Modifier.graphicsLayer { translationX = -chromaPx }
                        )
                        // Right magenta/red spectral refraction fringe
                        DockTabContent(
                            dest = dest,
                            color = Color(0xFFFF4D8D).copy(alpha = (0.44f * overlap * prismStrength).coerceIn(0f, 0.60f)),
                            bold = overlap > 0.5f,
                            modifier = Modifier.graphicsLayer { translationX = chromaPx }
                        )
                    }

                    // Primary crisp white text & icon on top
                    DockTabContent(
                        dest = dest,
                        color = Color.White.copy(alpha = textAlpha),
                        bold = overlap > 0.5f
                    )
                }
            }
        }
    }
}

@Composable
fun DockTabContent(
    dest: MyCoreDestination,
    color: Color,
    bold: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        when (dest) {
            MyCoreDestination.HUB -> GridHubIcon(color = color, modifier = Modifier.size(16.dp))
            MyCoreDestination.BATTERY -> BoltIcon(color = color, modifier = Modifier.size(16.dp))
            MyCoreDestination.ENGINE -> DropletIcon(color = color, modifier = Modifier.size(16.dp))
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = dest.label,
            color = color,
            fontSize = 13.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun LiveLiquidColorEngine(
    primary: Color,
    secondary: Color,
    tertiary: Color,
    flowSpeed: Float
) {
    var phase by remember { mutableFloatStateOf(0f) }
    val latestSpeed by rememberUpdatedState(flowSpeed)

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceAtMost(0.05f)
                    phase = (phase + dt * 0.55f * latestSpeed) % (2f * PI.toFloat() * 100f)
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

        val c1 = Offset(
            x = w * (0.22f + 0.30f * sin(phase * 0.70f)),
            y = h * (0.16f + 0.14f * cos(phase * 0.50f))
        )
        val r1 = (w * 0.90f).coerceAtLeast(1f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = 0.44f), Color.Transparent),
                center = c1,
                radius = r1
            ),
            radius = r1,
            center = c1
        )

        val c2 = Offset(
            x = w * (0.80f + 0.25f * cos(phase * 0.58f)),
            y = h * (0.52f + 0.20f * sin(phase * 0.42f))
        )
        val r2 = (w * 0.94f).coerceAtLeast(1f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(secondary.copy(alpha = 0.38f), Color.Transparent),
                center = c2,
                radius = r2
            ),
            radius = r2,
            center = c2
        )

        val c3 = Offset(
            x = w * (0.44f + 0.30f * sin(phase * 0.44f + 2.1f)),
            y = h * (0.86f + 0.14f * cos(phase * 0.60f + 1.0f))
        )
        val r3 = (w * 0.86f).coerceAtLeast(1f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(tertiary.copy(alpha = 0.34f), Color.Transparent),
                center = c3,
                radius = r3
            ),
            radius = r3,
            center = c3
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

// Crisp Custom Vector Icons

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

fun readBatterySnapshot(
    context: Context,
    previousSmoothedW: Float?,
    previousPeakW: Float
): BatterySnapshot {
    val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val percent = if (level >= 0 && scale > 0) (level * 100) / scale else 0
    val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
    val tempC = tempTenths / 10f
    val thermalLabel = when {
        tempC < 25f -> "Serin"
        tempC < 34f -> "Normal"
        tempC < 39f -> "Ilık"
        else -> "Sıcak"
    }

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
    val rawWatts = (abs(currentMa) * voltageMv) / 1_000_000f

    // EMA smoothing filter for stable Watt readings (prevents erratic 1s jumps)
    val smoothedWatts = if (previousSmoothedW == null) {
        rawWatts
    } else {
        previousSmoothedW * 0.62f + rawWatts * 0.38f
    }
    val peakWatts = max(previousPeakW, rawWatts)

    val chargeCounter = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
    val remainingMah = if (chargeCounter > 0 && chargeCounter != Int.MIN_VALUE) {
        chargeCounter / 1000
    } else {
        null
    }

    val chargeEtaText = if (isCharging && status != BatteryManager.BATTERY_STATUS_FULL && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val etaMs = batteryManager.computeChargeTimeRemaining()
        if (etaMs > 0L) {
            val totalMins = (etaMs / 60_000L).toInt().coerceAtLeast(1)
            val hrs = totalMins / 60
            val mins = totalMins % 60
            if (hrs > 0) "~${hrs}s ${mins}dk kaldı" else "~${mins} dk kaldı"
        } else {
            null
        }
    } else {
        null
    }

    return BatterySnapshot(
        percent = percent,
        tempC = tempC,
        thermalLabel = thermalLabel,
        voltageMv = voltageMv,
        powerWatts = rawWatts,
        smoothedWatts = smoothedWatts,
        peakWatts = peakWatts,
        isCharging = isCharging,
        statusText = statusText,
        chargeSource = chargeSource,
        health = health,
        technology = technology,
        remainingMah = remainingMah,
        chargeEtaText = chargeEtaText
    )
}

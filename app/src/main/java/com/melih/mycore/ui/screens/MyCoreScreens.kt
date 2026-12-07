package com.melih.mycore.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.melih.mycore.data.BatteryLogEntry
import com.melih.mycore.data.BatterySnapshot
import com.melih.mycore.data.LivePollConfig
import com.melih.mycore.data.NightResistanceConfig
import com.melih.mycore.shizuku.ShizukuConnectionState
import com.melih.mycore.ui.components.*
import com.melih.mycore.ui.theme.LiquidGlassBackdrop
import com.melih.mycore.ui.theme.OneUiColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class MyCoreTab(val label: String) {
    OVERVIEW("Genel"),
    LOGS("Kayıtlar"),
    SETTINGS("Ayarlar")
}

enum class MyCoreSubScreen {
    NONE,
    BATTERY_DETAIL,
    THERMAL_DETAIL,
    CHARGE_DETAIL,
    HEALTH_DETAIL,
    RAW_DUMP
}

@Composable
fun MyCoreRootScreen(
    snapshot: BatterySnapshot,
    shizukuState: ShizukuConnectionState,
    isRefreshing: Boolean,
    logs: List<BatteryLogEntry>,
    liveConfig: LivePollConfig,
    nightResistanceConfig: NightResistanceConfig,
    thermalGuardEnabled: Boolean,
    thermalThresholdC: Float,
    thermalCooldownMin: Int,
    autoLogEnabled: Boolean,
    autoLogIntervalMin: Int,
    forceMicro: Boolean,
    fullWaitInSeconds: Boolean,
    onRefreshNow: () -> Unit,
    onRequestShizuku: () -> Unit,
    onLoadFullDump: suspend () -> String,
    onUpdateLiveConfig: (LivePollConfig) -> Unit,
    onUpdateNightResistanceConfig: (NightResistanceConfig) -> Unit,
    onToggleThermalGuard: (Boolean) -> Unit,
    onUpdateThermalThreshold: (Float) -> Unit,
    onUpdateThermalCooldown: (Int) -> Unit,
    onToggleAutoLog: (Boolean) -> Unit,
    onUpdateAutoLogInterval: (Int) -> Unit,
    onToggleForceMicro: (Boolean) -> Unit,
    onToggleFullWaitSeconds: (Boolean) -> Unit,
    onExportCsv: () -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableStateOf(MyCoreTab.OVERVIEW) }
    var activeSubScreen by remember { mutableStateOf(MyCoreSubScreen.NONE) }
    val dockPhysics = rememberLiquidDockPhysicsState()

    LaunchedEffect(activeSubScreen) {
        dockPhysics.isVisible = (activeSubScreen == MyCoreSubScreen.NONE)
    }

    val dockItems = remember {
        listOf(
            DockTabItem(MyCoreTab.OVERVIEW.label, Icons.Rounded.Home),
            DockTabItem(MyCoreTab.LOGS.label, Icons.Rounded.History),
            DockTabItem(MyCoreTab.SETTINGS.label, Icons.Rounded.Settings)
        )
    }

    CompositionLocalProvider(LocalLiquidDockPhysics provides dockPhysics) {
        Box(modifier = modifier.fillMaxSize()) {
            // 1. Katman: Arka plan + kayan içerik (Alt dock bölgesi gerçek zamanlı AGSL ile kırılır)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .liquidDockBackdropRefraction(dockPhysics)
            ) {
                LiquidGlassBackdrop(modifier = Modifier.fillMaxSize())

                OneUiDiagonalBlurReveal(
                    modifier = Modifier.fillMaxSize(),
                    durationMillis = 520
                ) {
                    AnimatedContent(
                        targetState = activeSubScreen,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "mycore_subscreen_anim"
                    ) { sub ->
                        if (sub != MyCoreSubScreen.NONE) {
                            MyCoreSubDetailScreen(
                                subScreen = sub,
                                snapshot = snapshot,
                                shizukuState = shizukuState,
                                onBack = { activeSubScreen = MyCoreSubScreen.NONE },
                                onLoadFullDump = onLoadFullDump,
                                onOpenRawDump = { activeSubScreen = MyCoreSubScreen.RAW_DUMP }
                            )
                        } else {
                            when (selectedTab) {
                                MyCoreTab.OVERVIEW -> OverviewTabContent(
                                    snapshot = snapshot,
                                    shizukuState = shizukuState,
                                    isRefreshing = isRefreshing,
                                    onRefreshNow = onRefreshNow,
                                    onRequestShizuku = onRequestShizuku,
                                    onOpenSubScreen = { activeSubScreen = it },
                                    modifier = Modifier.fillMaxSize().fluidTopEdgeFade(12.dp)
                                )
                                MyCoreTab.LOGS -> LogsTabContent(
                                    logs = logs,
                                    onExportCsv = onExportCsv,
                                    onExportJson = onExportJson,
                                    onImportJson = onImportJson,
                                    onClearLogs = onClearLogs,
                                    modifier = Modifier.fillMaxSize().fluidTopEdgeFade(12.dp)
                                )
                                MyCoreTab.SETTINGS -> SettingsTabContent(
                                    shizukuState = shizukuState,
                                    liveConfig = liveConfig,
                                    nightResistanceConfig = nightResistanceConfig,
                                    thermalGuardEnabled = thermalGuardEnabled,
                                    thermalThresholdC = thermalThresholdC,
                                    thermalCooldownMin = thermalCooldownMin,
                                    autoLogEnabled = autoLogEnabled,
                                    autoLogIntervalMin = autoLogIntervalMin,
                                    forceMicro = forceMicro,
                                    fullWaitInSeconds = fullWaitInSeconds,
                                    onRequestShizuku = onRequestShizuku,
                                    onUpdateLiveConfig = onUpdateLiveConfig,
                                    onUpdateNightResistanceConfig = onUpdateNightResistanceConfig,
                                    onToggleThermalGuard = onToggleThermalGuard,
                                    onUpdateThermalThreshold = onUpdateThermalThreshold,
                                    onUpdateThermalCooldown = onUpdateThermalCooldown,
                                    onToggleAutoLog = onToggleAutoLog,
                                    onUpdateAutoLogInterval = onUpdateAutoLogInterval,
                                    onToggleForceMicro = onToggleForceMicro,
                                    onToggleFullWaitSeconds = onToggleFullWaitSeconds,
                                    onOpenRawDump = { activeSubScreen = MyCoreSubScreen.RAW_DUMP },
                                    modifier = Modifier.fillMaxSize().fluidTopEdgeFade(12.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 2. Katman: Yüzer Liquid Glass Dock ikon/metin ve dokunma katmanı
            if (activeSubScreen == MyCoreSubScreen.NONE) {
                MyCoreLiquidDock(
                    items = dockItems,
                    selectedIndex = selectedTab.ordinal,
                    onSelectIndex = { idx ->
                        selectedTab = MyCoreTab.entries[idx]
                    },
                    physicsState = dockPhysics,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun OverviewTabContent(
    snapshot: BatterySnapshot,
    shizukuState: ShizukuConnectionState,
    isRefreshing: Boolean,
    onRefreshNow: () -> Unit,
    onRequestShizuku: () -> Unit,
    onOpenSubScreen: (MyCoreSubScreen) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(
            top = 16.dp,
            bottom = 112.dp,
            start = 16.dp,
            end = 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "MyCore",
                        style = MaterialTheme.typography.titleLarge,
                        color = OneUiColors.TextPrimary
                    )
                    Text(
                        text = "${snapshot.sourceLabel} •${shizukuState.statusText}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (shizukuState.isBinderAlive) OneUiColors.SuccessGreen else OneUiColors.TextSecondary
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!shizukuState.isBinderAlive) {
                        OneUiPillButton(
                            text = "Shizuku",
                            onClick = onRequestShizuku,
                            containerColor = OneUiColors.SamsungBlue.copy(alpha = 0.85f)
                        )
                    }
                    OneUiPillButton(
                        text = if (isRefreshing) "Yenileniyor" else "Yenile",
                        onClick = onRefreshNow,
                        enabled = !isRefreshing,
                        containerColor = OneUiColors.TealAccent.copy(alpha = 0.85f)
                    )
                }
            }
        }

        item {
            OneUiCard {
                OneUiPillarRow(
                    icon = Icons.Rounded.BatteryChargingFull,
                    categoryLabel = "Pil Seviyesi & Durum",
                    bigValue = "%${snapshot.levelPercent}",
                    rightMeta = "${snapshot.statusText} •${String.format(Locale.US, "%.2f", snapshot.voltageVolts)} V",
                    barProgress = snapshot.levelPercent / 100f,
                    barStart = OneUiColors.SamsungBlue,
                    barEnd = OneUiColors.TealAccent,
                    sparkleSeed = 1,
                    batteryLevelPercent = snapshot.levelPercent,
                    onClick = { onOpenSubScreen(MyCoreSubScreen.BATTERY_DETAIL) }
                )

                OneUiDivider()

                OneUiPillarRow(
                    icon = Icons.Rounded.Thermostat,
                    categoryLabel = "Termal Durum",
                    bigValue = String.format(Locale.US, "%.1f °C", snapshot.tempCelsius),
                    rightMeta = snapshot.deepData.recordMaxTempC?.let {
                        String.format(Locale.US, "Maks: %.1f°C", it)
                    } ?: "Canlı sensör",
                    barProgress = ((snapshot.tempCelsius - 20f) / 30f).coerceIn(0.08f, 1f),
                    barStart = OneUiColors.TealAccent,
                    barEnd = OneUiColors.DangerRed,
                    shimmerPhaseOffset = 0.25f,
                    sparkleSeed = 2,
                    thermalTempCelsius = snapshot.tempCelsius,
                    onClick = { onOpenSubScreen(MyCoreSubScreen.THERMAL_DETAIL) }
                )

                OneUiDivider()

                OneUiPillarRow(
                    icon = Icons.Rounded.Bolt,
                    categoryLabel = "Akım & Şarj Gücü",
                    bigValue = String.format(Locale.US, "%.0f mA", snapshot.currentNowMa),
                    rightMeta = String.format(Locale.US, "%.1f W • %s", abs(snapshot.powerWatts), snapshot.chargeProtocolDisplay),
                    barProgress = (abs(snapshot.currentNowMa) / 6_000f).coerceIn(0.06f, 1f),
                    barStart = OneUiColors.SamsungBlue,
                    barEnd = OneUiColors.VioletAccent,
                    shimmerPhaseOffset = 0.5f,
                    sparkleSeed = 3,
                    onClick = { onOpenSubScreen(MyCoreSubScreen.CHARGE_DETAIL) }
                )

                OneUiDivider()

                OneUiPillarRow(
                    icon = Icons.Rounded.Favorite,
                    categoryLabel = "Pil Sağlığı & Döngü",
                    bigValue = snapshot.deepData.healthAsocPercent?.let {
                        String.format(Locale.US, "%.1f%%", it)
                    } ?: "—",
                    rightMeta = snapshot.deepData.cycleCount?.let { "$it döngü" } ?: "Shizuku verisi",
                    barProgress = ((snapshot.deepData.healthAsocPercent ?: 85f) / 100f).coerceIn(0.1f, 1f),
                    barStart = OneUiColors.VioletAccent,
                    barEnd = OneUiColors.SamsungBlue,
                    shimmerPhaseOffset = 0.75f,
                    sparkleSeed = 4,
                    healthVioletMode = true,
                    onClick = { onOpenSubScreen(MyCoreSubScreen.HEALTH_DETAIL) }
                )
            }
        }

        item {
            OneUiCard {
                OneUiRowItem(
                    title = "Şarj Oturumu",
                    subtitle = if (snapshot.lastChargeSession.active) {
                        "Aktif • Başlangıç %${snapshot.lastChargeSession.startLevelPercent} • Zirve ${String.format(Locale.US, "%.1f", snapshot.lastChargeSession.peakPowerW)} W"
                    } else {
                        "${snapshot.lastChargeSession.protocolLabel} • Zirve ${String.format(Locale.US, "%.0f", snapshot.lastChargeSession.peakCurrentMa

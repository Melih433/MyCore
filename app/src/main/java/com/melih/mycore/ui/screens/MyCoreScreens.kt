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
                        text = "${snapshot.sourceLabel} • ${shizukuState.statusText}",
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
                    rightMeta = "${snapshot.statusText} • ${String.format(Locale.US, "%.2f", snapshot.voltageVolts)} V",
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
                        "${snapshot.lastChargeSession.protocolLabel} • Zirve ${String.format(Locale.US, "%.0f", snapshot.lastChargeSession.peakCurrentMa)} mA"
                    },
                    trailingText = "Tam dolum: ${snapshot.fullWaitFormatted}",
                    onClick = { onOpenSubScreen(MyCoreSubScreen.CHARGE_DETAIL) }
                )
                OneUiDivider()
                OneUiRowItem(
                    title = "İç Direnç & Gece Ortalaması",
                    subtitle = snapshot.nightAverageResistanceMohm?.let {
                        String.format(Locale.US, "Gece ort: %.1f mΩ (%d örnek)", it, snapshot.nightSampleCount)
                    } ?: "Gece direnç örneği bekleniyor",
                    trailingText = snapshot.measuredResistanceMohm?.let {
                        String.format(Locale.US, "%.1f mΩ", it)
                    } ?: snapshot.modelResistanceMohm?.let {
                        String.format(Locale.US, "~%.1f mΩ", it)
                    } ?: "—",
                    onClick = { onOpenSubScreen(MyCoreSubScreen.HEALTH_DETAIL) }
                )
            }
        }
    }
}

@Composable
private fun LogsTabContent(
    logs: List<BatteryLogEntry>,
    onExportCsv: () -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val formatter = remember { SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault()) }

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
                Text(
                    text = "Kayıtlar & Yedek (${logs.size})",
                    style = MaterialTheme.typography.titleLarge,
                    color = OneUiColors.TextPrimary
                )
                OneUiPillButton(
                    text = "Temizle",
                    onClick = onClearLogs,
                    enabled = logs.isNotEmpty(),
                    containerColor = OneUiColors.DangerRed.copy(alpha = 0.85f)
                )
            }
        }

        item {
            OneUiCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onExportCsv,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("CSV", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onExportJson,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Yedek JSON", maxLines = 1)
                    }
                    Button(
                        onClick = onImportJson,
                        colors = ButtonDefaults.buttonColors(containerColor = OneUiColors.SamsungBlue),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Geri Yükle", maxLines = 1)
                    }
                }
            }
        }

        if (logs.isEmpty()) {
            item {
                OneUiCard {
                    OneUiRowItem(
                        title = "Henüz kayıt bulunmuyor",
                        subtitle = "Otomatik kayıt açabilir veya canlı yenilemelerle veri toplayabilirsin."
                    )
                }
            }
        } else {
            items(logs, key = { "${it.timestampMillis}_${it.triggerType}" }) { entry ->
                OneUiCard {
                    OneUiRowItem(
                        title = "%${entry.levelPercent} • ${String.format(Locale.US, "%.1f°C", entry.tempCelsius)} • ${String.format(Locale.US, "%.0f mA", entry.currentNowMa)}",
                        subtitle = "${formatter.format(Date(entry.timestampMillis))} • ${entry.triggerType}${if (entry.shizukuSuccess) " • Shizuku" else ""}",
                        trailingText = entry.resistanceMohm?.let { String.format(Locale.US, "%.1f mΩ", it) }
                            ?: String.format(Locale.US, "%.2f V", entry.voltageVolts)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsTabContent(
    shizukuState: ShizukuConnectionState,
    liveConfig: LivePollConfig,
    nightResistanceConfig: NightResistanceConfig,
    thermalGuardEnabled: Boolean,
    thermalThresholdC: Float,
    thermalCooldownMin: Int,
    autoLogEnabled: Boolean,
    autoLogIntervalMin: Int,
    forceMicro: Boolean,
    fullWaitInSeconds: Boolean,
    onRequestShizuku: () -> Unit,
    onUpdateLiveConfig: (LivePollConfig) -> Unit,
    onUpdateNightResistanceConfig: (NightResistanceConfig) -> Unit,
    onToggleThermalGuard: (Boolean) -> Unit,
    onUpdateThermalThreshold: (Float) -> Unit,
    onUpdateThermalCooldown: (Int) -> Unit,
    onToggleAutoLog: (Boolean) -> Unit,
    onUpdateAutoLogInterval: (Int) -> Unit,
    onToggleForceMicro: (Boolean) -> Unit,
    onToggleFullWaitSeconds: (Boolean) -> Unit,
    onOpenRawDump: () -> Unit,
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
            Text(
                text = "Ayarlar",
                style = MaterialTheme.typography.titleLarge,
                color = OneUiColors.TextPrimary,
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            )
        }

        item {
            OneUiSectionHeader("Shizuku & Canlı Yenileme")
            OneUiCard {
                OneUiRowItem(
                    title = "Shizuku Bağlantı Durumu",
                    subtitle = shizukuState.statusText,
                    trailingText = if (shizukuState.isBinderAlive) "Bağlı" else "Bağlan",
                    trailingColor = if (shizukuState.isBinderAlive) OneUiColors.SuccessGreen else OneUiColors.SamsungBlue,
                    onClick = onRequestShizuku
                )
                OneUiDivider()
                OneUiSwitchRow(
                    title = "Canlı Yoklama",
                    subtitle = if (liveConfig.enabled) {
                        "Her ${liveConfig.value} ${if (liveConfig.isSeconds) "sn" else "dk"}"
                    } else {
                        "Kapalı"
                    },
                    checked = liveConfig.enabled,
                    onCheckedChange = { onUpdateLiveConfig(liveConfig.copy(enabled = it)) }
                )
                OneUiDivider()
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Text(
                        text = "Yoklama Aralığı: ${liveConfig.value} ${if (liveConfig.isSeconds) "sn" else "dk"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OneUiColors.TextPrimary
                    )
                    OneUiLiquidSlider(
                        value = liveConfig.value.toFloat(),
                        valueRange = 2f..60f,
                        step = 1f,
                        onValueChange = { onUpdateLiveConfig(liveConfig.copy(value = it.toInt())) }
                    )
                }
                OneUiDivider()
                OneUiRowItem(
                    title = "Ham Pil Dump Görüntüle",
                    subtitle = "Shizuku üzerinden filtrelenmiş/tam dump çıktısı",
                    trailingText = "Aç",
                    onClick = onOpenRawDump
                )
            }
        }

        item {
            OneUiSectionHeader("Termal Koruma & Otomatik Kayıt")
            OneUiCard {
                OneUiSwitchRow(
                    title = "Termal Koruma Servisi",
                    subtitle = "Arka planda sıcaklık ve şarj oturumu takibi",
                    checked = thermalGuardEnabled,
                    onCheckedChange = onToggleThermalGuard
                )
                OneUiDivider()
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Text(
                        text = String.format(Locale.US, "Termal Uyarı Eşiği: %.1f °C", thermalThresholdC),
                        style = MaterialTheme.typography.bodyMedium,
                        color = OneUiColors.TextPrimary
                    )
                    OneUiLiquidSlider(
                        value = thermalThresholdC,
                        valueRange = 34f..48f,
                        step = 0.5f,
                        onValueChange = onUpdateThermalThreshold
                    )
                }
                OneUiDivider()
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Text(
                        text = "Uyarı Bekleme Süresi: $thermalCooldownMin dk",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OneUiColors.TextPrimary
                    )
                    OneUiLiquidSlider(
                        value = thermalCooldownMin.toFloat(),
                        valueRange = 5f..60f,
                        step = 5f,
                        onValueChange = { onUpdateThermalCooldown(it.toInt()) }
                    )
                }
                OneUiDivider()
                OneUiSwitchRow(
                    title = "Otomatik Kayıt (WorkManager)",
                    subtitle = "Her $autoLogIntervalMin dakikada bir kayıt ekler",
                    checked = autoLogEnabled,
                    onCheckedChange = onToggleAutoLog
                )
                OneUiDivider()
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Text(
                        text = "Otomatik Kayıt Aralığı: $autoLogIntervalMin dk",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OneUiColors.TextPrimary
                    )
                    OneUiLiquidSlider(
                        value = autoLogIntervalMin.toFloat(),
                        valueRange = 15f..180f,
                        step = 15f,
                        onValueChange = { onUpdateAutoLogInterval(it.toInt()) }
                    )
                }
            }
        }

        item {
            OneUiSectionHeader("Gece Direnç & Ölçüm Birimleri")
            OneUiCard {
                OneUiSwitchRow(
                    title = "Gece Direnç Örnekleme",
                    subtitle = String.format(
                        Locale.US,
                        "%02d:%02d - %02d:%02d • %d dk aralık",
                        nightResistanceConfig.startHour,
                        nightResistanceConfig.startMinute,
                        nightResistanceConfig.endHour,
                        nightResistanceConfig.endMinute,
                        nightResistanceConfig.intervalMinutes
                    ),
                    checked = nightResistanceConfig.enabled,
                    onCheckedChange = {
                        onUpdateNightResistanceConfig(nightResistanceConfig.copy(enabled = it))
                    }
                )
                OneUiDivider()
                OneUiSwitchRow(
                    title = "Akımı Mikroamper (µA) Olarak Zorla",
                    subtitle = "Sensör değerini 1000'e bölerek mA'e çevirir",
                    checked = forceMicro,
                    onCheckedChange = onToggleForceMicro
                )
                OneUiDivider()
                OneUiSwitchRow(
                    title = "Tam Dolum Süresini Dakika/Saniye Göster",
                    subtitle = "Saat/dakika yerine dk/sn formatını kullanır",
                    checked = fullWaitInSeconds,
                    onCheckedChange = onToggleFullWaitSeconds
                )
            }
        }
    }
}

@Composable
private fun MyCoreSubDetailScreen(
    subScreen: MyCoreSubScreen,
    snapshot: BatterySnapshot,
    shizukuState: ShizukuConnectionState,
    onBack: () -> Unit,
    onLoadFullDump: suspend () -> String,
    onOpenRawDump: () -> Unit
) {
    var dumpText by remember { mutableStateOf("Dump yükleniyor...") }

    LaunchedEffect(subScreen) {
        if (subScreen == MyCoreSubScreen.RAW_DUMP) {
            dumpText = onLoadFullDump()
        }
    }

    val title = when (subScreen) {
        MyCoreSubScreen.BATTERY_DETAIL -> "Pil Seviyesi & Durum"
        MyCoreSubScreen.THERMAL_DETAIL -> "Termal Analiz"
        MyCoreSubScreen.CHARGE_DETAIL -> "Şarj & Güç Detayları"
        MyCoreSubScreen.HEALTH_DETAIL -> "Sağlık, Kapasite & Direnç"
        MyCoreSubScreen.RAW_DUMP -> "Shizuku Ham Dump"
        MyCoreSubScreen.NONE -> ""
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        OneUiSubScreenTopBar(
            title = title,
            onBack = onBack,
            trailing = {
                if (subScreen == MyCoreSubScreen.RAW_DUMP) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .oneUiBounceClickable(
                                scaleDown = 0.88f,
                                cornerRadius = 22.dp,
                                onClick = {
                                    dumpText = "Yenileniyor..."
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Yenile",
                            tint = OneUiColors.TextPrimary
                        )
                    }
                }
            }
        )

        LaunchedEffect(subScreen, dumpText) {
            if (subScreen == MyCoreSubScreen.RAW_DUMP && dumpText == "Yenileniyor...") {
                dumpText = onLoadFullDump()
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                OneUiCard {
                    when (subScreen) {
                        MyCoreSubScreen.BATTERY_DETAIL -> {
                            OneUiRowItem(title = "Şarj Yüzdesi", trailingText = "%${snapshot.levelPercent}")
                            OneUiDivider()
                            OneUiRowItem(title = "Durum", trailingText = snapshot.statusText)
                            OneUiDivider()
                            OneUiRowItem(title = "Güç Bağlantısı", trailingText = snapshot.plugTypeText)
                            OneUiDivider()
                            OneUiRowItem(
                                title = "Pil Gerilimi",
                                trailingText = String.format(Locale.US, "%.3f V", snapshot.voltageVolts)
                            )
                        }
                        MyCoreSubScreen.THERMAL_DETAIL -> {
                            OneUiRowItem(
                                title = "Anlık Sıcaklık",
                                trailingText = String.format(Locale.US, "%.1f °C", snapshot.tempCelsius)
                            )
                            OneUiDivider()
                            OneUiRowItem(
                                title = "Kaydedilen Maksimum",
                                trailingText = snapshot.deepData.recordMaxTempC?.let {
                                    String.format(Locale.US, "%.1f °C", it)
                                } ?: "—"
                            )
                            OneUiDivider()
                            OneUiRowItem(
                                title = "Kaydedilen Minimum",
                                trailingText = snapshot.deepData.recordMinTempC?.let {
                                    String.format(Locale.US, "%.1f °C", it)
                                } ?: "—"
                            )
                        }
                        MyCoreSubScreen.CHARGE_DETAIL -> {
                            OneUiRowItem(
                                title = "Anlık Akım",
                                trailingText = String.format(Locale.US, "%.0f mA", snapshot.currentNowMa)
                            )
                            OneUiDivider()
                            OneUiRowItem(
                                title = "Anlık Güç",
                                trailingText = String.format(Locale.US, "%.2f W", snapshot.powerWatts)
                            )
                            OneUiDivider()
                            OneUiRowItem(title = "Protokol", trailingText = snapshot.chargeProtocolDisplay)
                            OneUiDivider()
                            OneUiRowItem(title = "Tam Dolum Bekleme", trailingText = snapshot.fullWaitFormatted)
                            OneUiDivider()
                            OneUiRowItem(
                                title = "Oturum Zirve Gücü",
                                trailingText = String.format(Locale.US, "%.1f W", snapshot.lastChargeSession.peakPowerW)
                            )
                        }
                        MyCoreSubScreen.HEALTH_DETAIL -> {
                            OneUiRowItem(
                                title = "ASOC Sağlık",
                                trailingText = snapshot.deepData.healthAsocPercent?.let {
                                    String.format(Locale.US, "%.1f%%", it)
                                } ?: "—"
                            )
                            OneUiDivider()
                            OneUiRowItem(
                                title = "BSOH Sağlık",
                                trailingText = snapshot.deepData.healthBsohPercent?.let {
                                    String.format(Locale.US, "%.1f%%", it)
                                } ?: "—"
                            )
                            OneUiDivider()
                            OneUiRowItem(
                                title = "Şarj Döngüsü",
                                trailingText = snapshot.deepData.cycleCount?.toString() ?: "—"
                            )
                            OneUiDivider()
                            OneUiRowItem(
                                title = "100% Tepe Kapasite",
                                trailingText = snapshot.peak100Mah?.let {
                                    String.format(Locale.US, "%.0f mAh", it)
                                } ?: "—"
                            )
                            OneUiDivider()
                            OneUiRowItem(
                                title = "Ölçülen / Model Direnç",
                                trailingText = (snapshot.measuredResistanceMohm ?: snapshot.modelResistanceMohm)?.let {
                                    String.format(Locale.US, "%.1f mΩ", it)
                                } ?: "—"
                            )
                            OneUiDivider()
                            OneUiRowItem(
                                title = "Shizuku Durumu",
                                subtitle = shizukuState.statusText,
                                trailingText = "Ham Dump",
                                onClick = onOpenRawDump
                            )
                        }
                        MyCoreSubScreen.RAW_DUMP -> {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = dumpText,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = OneUiColors.TextPrimary
                                )
                            }
                        }
                        MyCoreSubScreen.NONE -> Unit
                    }
                }
            }
        }
    }
}

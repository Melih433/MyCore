package com.melih.mycore.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.melih.mycore.background.BatteryGuardService
import com.melih.mycore.background.ResistancePulseSampler
import com.melih.mycore.background.WorkSchedulers
import com.melih.mycore.data.*
import com.melih.mycore.ui.components.*
import com.melih.mycore.ui.theme.FluidRollingText
import com.melih.mycore.ui.theme.OneUiColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class MyCoreScreen {
    HUB,
    BATTERY_HUB,
    BATTERY_DETAIL,
    HEALTH_CAPACITY,
    THERMAL_RESISTANCE,
    CHARGE_LEARNER,
    BATTERY_AGE,
    THERMAL_GUARD,
    AUTO_LOG,
    SETTINGS
}

private fun formatDateTime(ts: Long): String {
    if (ts <= 0L) return "-"
    return SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(ts))
}

private fun formatClock(ts: Long): String {
    if (ts <= 0L) return "-"
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))
}

private fun formatRaw8Date(raw: String?): String {
    val d = raw?.filter { it.isDigit() } ?: return "-"
    if (d.length != 8) return raw.ifBlank { "-" }
    return "${d.substring(6, 8)}.${d.substring(4, 6)}.${d.substring(0, 4)}"
}

// =========================================================================
// 1. GOOD LOCK MERKEZ EKRANI (HUB)
// =========================================================================

@Composable
fun HubScreen(
    info: DetailedBatteryInfo,
    shizukuStatus: String,
    shizukuConnected: Boolean,
    isRefreshing: Boolean,
    onRefreshNow: () -> Unit,
    onRequestShizuku: () -> Unit,
    onNavigate: (MyCoreScreen) -> Unit
) {
    val context = LocalContext.current
    val calibratedMah = BatteryRepository.computeCalibratedRemainingMah(
        remainingMah = info.remainingCapacityMah,
        levelPercent = info.levelPercent,
        nominalMah = BatteryStorage.getNominalMah(context),
        estimatedFullCapacityMah = info.estimatedFullCapacityMah
    )
    val learner = remember(info.liveUpdatedAtMillis) { BatteryStorage.readChargeLearner(context) }
    val primaryRes = info.nightAverageResistanceMohm ?: info.measuredResistanceMohm ?: info.modelResistanceMohm
    val alertSummary = remember(info.liveUpdatedAtMillis) { BatteryStorage.getTodayAlertSummary(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 114.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Üst Başlık + Shizuku Durum Hapı
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "MyCore",
                    style = MaterialTheme.typography.displaySmall,
                    color = OneUiColors.TextPrimary
                )
                Text(
                    text = "Modüler Sistem Merkezi",
                    style = MaterialTheme.typography.labelMedium,
                    color = OneUiColors.TextSecondary
                )
            }

            Row(
                modifier = Modifier
                    .oneUiBounceClickable(
                        scaleDown = 0.92f,
                        cornerRadius = 20.dp,
                        maxDragX = 6.dp,
                        maxDragY = 5.dp,
                        onClick = { if (shizukuConnected) onRefreshNow() else onRequestShizuku() }
                    )
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x38121A2E))
                    .border(
                        1.dp,
                        if (shizukuConnected) OneUiColors.DeviceCareGreen.copy(alpha = 0.55f)
                        else OneUiColors.AmberWarn.copy(alpha = 0.55f),
                        RoundedCornerShape(50)
                    )
                    .padding(horizontal = 13.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (shizukuConnected) OneUiColors.DeviceCareGreen else OneUiColors.AmberWarn)
                )
                Text(
                    text = when {
                        isRefreshing -> "Okunuyor..."
                        shizukuConnected -> "Shizuku"
                        else -> "Shizuku Bağla"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = OneUiColors.TextPrimary
                )
            }
        }

        // Tek Birleşik Genel Bilgilendirme Hero Kartı (Komşu kartlara ışık taşırır)
        OneUiCard(
            modifier = Modifier.oneUiBounceClickable(
                scaleDown = 0.968f,
                cornerRadius = 28.dp,
                maxDragX = 9.dp,
                maxDragY = 7.5.dp,
                onClick = { onNavigate(MyCoreScreen.BATTERY_HUB) }
            )
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "GENEL DURUM",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp,
                        color = OneUiColors.SamsungBlueSoft
                    )
                    Text(
                        text = if (info.isPlugged) info.chargeProtocolDisplay else info.statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (info.isCharging || info.isBypassActive) OneUiColors.DeviceCareGreen else OneUiColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column {
                        FluidRollingText(
                            text = "%${info.levelPercent}",
                            style = MaterialTheme.typography.displaySmall.copy(fontSize = 46.sp, lineHeight = 50.sp),
                            color = OneUiColors.TextPrimary
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = String.format(
                                Locale.US,
                                "%.1f °C  •  %.1f W  •  %d mAh",
                                info.tempCelsius,
                                abs(info.powerWatts),
                                calibratedMah.roundToInt()
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = OneUiColors.TextSecondary
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        info.deepData.healthAsocPercent?.let { asoc ->
                            Text(
                                text = "ASOC %$asoc",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = OneUiColors.TextPrimary
                            )
                        }
                        Text(
                            text = String.format(Locale.US, "%.0f mΩ", primaryRes),
                            style = MaterialTheme.typography.labelMedium,
                            color = OneUiColors.TextSecondary
                        )
                    }
                }

                OneUiAnimatedGradientBar(
                    progress = info.levelPercent / 100f,
                    startColor = OneUiColors.BatteryBarStart,
                    endColor = OneUiColors.BatteryBarEnd,
                    height = 12.dp,
                    sparkleSeed = 11,
                    batteryLevelPercent = info.levelPercent
                )
            }
        }

        // Good Lock Tarzı Eklenti Bölümü
        OneUiSectionHeader(
            text = "EKLENTİLER",
            modifier = Modifier.padding(top = 4.dp, bottom = 0.dp)
        )

        // Eklenti 1: Pil Merkezi
        HubPluginCard(
            icon = if (info.isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
            iconTint = OneUiColors.DeviceCareGreen,
            title = "Pil Merkezi",
            subtitle = "Pil sağlığı, %10 şarj öğrenme, 3 katmanlı iç direnç ve koruma",
            badgeText = "%${info.levelPercent} • ${String.format(Locale.US, "%.1f°C", info.tempCelsius)}",
            onClick = { onNavigate(MyCoreScreen.BATTERY_HUB) }
        )

        // Eklenti 2: Korumalar & Otomatik Kayıt
        HubPluginCard(
            icon = Icons.Rounded.Shield,
            iconTint = OneUiColors.SamsungBlue,
            title = "Koruma & Öğrenme",
            subtitle = "${learner.totalSessionsLearned} oturum öğrenildi • Bugün ${alertSummary.totalCount} uyarı",
            badgeText = if (BatteryStorage.getGuardServiceEnabled(context)) "Aktif" else "Hazır",
            onClick = { onNavigate(MyCoreScreen.THERMAL_GUARD) }
        )

        // Eklenti 3: Shizuku & Yedekleme
        HubPluginCard(
            icon = Icons.Rounded.Backup,
            iconTint = Color(0xFFC084FC),
            title = "Shizuku & Yedekleme",
            subtitle = "$shizukuStatus • Eski My Galaxy yedeğini içeri aktar",
            badgeText = if (shizukuConnected) "Bağlı" else "Ayarla",
            onClick = { onNavigate(MyCoreScreen.SETTINGS) }
        )
    }
}

@Composable
private fun HubPluginCard(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    badgeText: String,
    onClick: () -> Unit
) {
    OneUiCard(
        modifier = Modifier.oneUiBounceClickable(
            scaleDown = 0.964f,
            cornerRadius = 26.dp,
            maxDragX = 9.dp,
            maxDragY = 7.5.dp,
            onClick = onClick
        ),
        cornerRadius = 26.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 17.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(iconTint.copy(alpha = 0.16f))
                    .border(1.dp, iconTint.copy(alpha = 0.36f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(24.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                        color = OneUiColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = badgeText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = iconTint,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = OneUiColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = OneUiColors.TextMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// =========================================================================
// 2. PİL MERKEZİ EKLENTİSİ (ESKİ MY GALAXY 3'LÜ PİLLAR + MODÜLLER)
// =========================================================================

@Composable
fun BatteryHubScreen(
    info: DetailedBatteryInfo,
    shizukuConnected: Boolean,
    isRefreshing: Boolean,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onRefreshNow: () -> Unit,
    onRequestShizuku: () -> Unit,
    onNavigate: (MyCoreScreen) -> Unit
) {
    val context = LocalContext.current
    val calibratedMah = BatteryRepository.computeCalibratedRemainingMah(
        remainingMah = info.remainingCapacityMah,
        levelPercent = info.levelPercent,
        nominalMah = BatteryStorage.getNominalMah(context),
        estimatedFullCapacityMah = info.estimatedFullCapacityMah
    )
    val learner = remember(info.liveUpdatedAtMillis) { BatteryStorage.readChargeLearner(context) }

    val healthPct = info.deepData.healthBsohPercent
        ?: info.deepData.healthAsocPercent?.toFloat()
    val healthValueText = when {
        info.deepData.healthAsocPercent != null -> "ASOC %${info.deepData.healthAsocPercent}"
        info.deepData.healthBsohPercent != null -> String.format(Locale.US, "BSOH %.1f%%", info.deepData.healthBsohPercent)
        else -> "Shizuku Gerekli"
    }
    val cycleMeta = info.deepData.cycleCount?.let {
        String.format(Locale.US, "%.0f döngü", it)
    } ?: if (shizukuConnected) "Okunuyor" else "Bağlı değil"

    val (primaryRes, resBadge) = when {
        info.nightAverageResistanceMohm != null -> info.nightAverageResistanceMohm to "Gece Ort."
        info.measuredResistanceMohm != null -> info.measuredResistanceMohm to "Ölçülen"
        else -> info.modelResistanceMohm to "Model"
    }
    val thermalProgress = ((info.tempCelsius - 15f) / 35f).coerceIn(0.08f, 1f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = if (showBackButton) 36.dp else 114.dp)
    ) {
        if (showBackButton) {
            OneUiSubScreenTopBar(
                title = "Pil Merkezi",
                onBack = onBack,
                trailing = {
                    RefreshIconPill(isRefreshing = isRefreshing, onClick = onRefreshNow)
                }
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 20.dp, end = 18.dp, top = 14.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Pil Merkezi",
                        style = MaterialTheme.typography.displaySmall,
                        color = OneUiColors.TextPrimary
                    )
                    Text(
                        text = if (info.isPlugged) info.chargeProtocolDisplay else info.statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (info.isCharging) OneUiColors.DeviceCareGreen else OneUiColors.TextSecondary
                    )
                }
                RefreshIconPill(isRefreshing = isRefreshing, onClick = onRefreshNow)
            }
        }

        Column(
            modifier = Modifier.padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!shizukuConnected) {
                OneUiCard(
                    modifier = Modifier.oneUiBounceClickable(
                        cornerRadius = 24.dp,
                        onClick = onRequestShizuku
                    ),
                    cornerRadius = 24.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Shizuku Derin Pil Verisi Kapalı",
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = OneUiColors.AmberWarn
                            )
                            Text(
                                text = "ASOC, döngü sayısı, rekor sıcaklık ve pil yaşı için dokun",
                                style = MaterialTheme.typography.labelMedium,
                                color = OneUiColors.TextSecondary
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = OneUiColors.AmberWarn
                        )
                    }
                }
            }

            // Eski uygulamadaki 3'lü Sıvı Cam Pillar Kartı (Komşu satırlara ışık taşırır)
            OneUiCard {
                OneUiPillarRow(
                    icon = if (info.isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                    categoryLabel = "Pil",
                    bigValue = "%${info.levelPercent} • ${String.format(Locale.US, "%.1f W", abs(info.powerWatts))}",
                    rightMeta = "${calibratedMah.roundToInt()} mAh",
                    barProgress = info.levelPercent / 100f,
                    barStart = OneUiColors.BatteryBarStart,
                    barEnd = OneUiColors.BatteryBarEnd,
                    shimmerPhaseOffset = 0f,
                    sparkleSeed = 1,
                    batteryLevelPercent = info.levelPercent,
                    onClick = { onNavigate(MyCoreScreen.BATTERY_DETAIL) }
                )

                OneUiDivider()

                OneUiPillarRow(
                    icon = Icons.Rounded.Favorite,
                    categoryLabel = "Pil Sağlığı",
                    bigValue = healthValueText,
                    rightMeta = cycleMeta,
                    barProgress = ((healthPct ?: 90f) / 100f).coerceIn(0.1f, 1f),
                    barStart = OneUiColors.HealthBarStart,
                    barEnd = OneUiColors.HealthBarEnd,
                    shimmerPhaseOffset = 0.33f,
                    sparkleSeed = 2,
                    healthVioletMode = true,
                    onClick = { onNavigate(MyCoreScreen.HEALTH_CAPACITY) }
                )

                OneUiDivider()

                OneUiPillarRow(
                    icon = Icons.Rounded.Thermostat,
                    categoryLabel = "Termal & İç Direnç",
                    bigValue = String.format(Locale.US, "%.1f °C", info.tempCelsius),
                    rightMeta = String.format(Locale.US, "%.0f mΩ (%s)", primaryRes, resBadge),
                    barProgress = thermalProgress,
                    barStart = OneUiColors.ThermalBarStart,
                    barEnd = OneUiColors.ThermalBarEnd,
                    shimmerPhaseOffset = 0.66f,
                    sparkleSeed = 3,
                    thermalTempCelsius = info.tempCelsius,
                    onClick = { onNavigate(MyCoreScreen.THERMAL_RESISTANCE) }
                )
            }

            // Modüler Pil Araçları Kartı
            OneUiCard {
                OneUiRowItem(
                    title = "%10 Şarj Öğrenme Motoru",
                    subtitle = "${learner.totalSessionsLearned} oturum • ${learner.buckets.size}/10 aralık öğrenildi",
                    trailingText = "İncele",
                    trailingColor = OneUiColors.SamsungBlueSoft,
                    onClick = { onNavigate(MyCoreScreen.CHARGE_LEARNER) }
                )
                OneUiDivider()
                OneUiRowItem(
                    title = "Pil Yaşı & Üretim Tarihi",
                    subtitle = TimeFormatters.parseBatteryAge(
                        info.deepData.firstUseDateStr
                            ?: info.deepData.manufactureDateStr
                            ?: BatteryStorage.getManualFirstUseDate(context).ifBlank { null }
                    )?.first ?: "Tarih bilgisi",
                    trailingText = formatRaw8Date(
                        info.deepData.firstUseDateStr
                            ?: info.deepData.manufactureDateStr
                            ?: BatteryStorage.getManualFirstUseDate(context)
                    ),
                    onClick = { onNavigate(MyCoreScreen.BATTERY_AGE) }
                )
                OneUiDivider()
                OneUiRowItem(
                    title = "Koruma Alarmları",
                    subtitle = "Yüksek sıcaklık, yüksek şarjda bekleme, boşta tüketim",
                    trailingText = if (BatteryStorage.getGuardServiceEnabled(context)) "Açık" else "Kapalı",
                    trailingColor = if (BatteryStorage.getGuardServiceEnabled(context)) OneUiColors.DeviceCareGreen else OneUiColors.TextSecondary,
                    onClick = { onNavigate(MyCoreScreen.THERMAL_GUARD) }
                )
                OneUiDivider()
                OneUiRowItem(
                    title = "Arka Plan Kayıtları & Geçmiş",
                    subtitle = "Periyodik pil kaydı ve ölçüm günlüğü",
                    trailingText = "${BatteryStorage.readEntries(context).size} kayıt",
                    onClick = { onNavigate(MyCoreScreen.AUTO_LOG) }
                )
            }
        }
    }
}

@Composable
private fun RefreshIconPill(isRefreshing: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .oneUiBounceClickable(
                scaleDown = 0.88f,
                cornerRadius = 20.dp,
                maxDragX = 5.dp,
                maxDragY = 5.dp,
                onClick = onClick
            )
            .clip(CircleShape)
            .background(Color(0x36141C2E))
            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = "Yenile",
            tint = if (isRefreshing) OneUiColors.DeviceCareGreen else OneUiColors.TextPrimary,
            modifier = Modifier.size(20.dp)
        )
    }
}

// =========================================================================
// 3. PİL DETAY EKRANI (mA YOK, TAHMİNİ SÜRE YOK — WATT, VOLTAJ, KALAN mAh)
// =========================================================================

@Composable
fun BatteryDetailScreen(
    info: DetailedBatteryInfo,
    onBack: () -> Unit,
    onRefreshNow: () -> Unit,
    onOpenChargeLearner: () -> Unit
) {
    val context = LocalContext.current
    val calibratedMah = BatteryRepository.computeCalibratedRemainingMah(
        remainingMah = info.remainingCapacityMah,
        levelPercent = info.levelPercent,
        nominalMah = BatteryStorage.getNominalMah(context),
        estimatedFullCapacityMah = info.estimatedFullCapacityMah
    )
    val lastSession = info.lastChargeSession

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 36.dp)
    ) {
        OneUiSubScreenTopBar(
            title = "Anlık Pil & Güç",
            onBack = onBack,
            trailing = { RefreshIconPill(isRefreshing = false, onClick = onRefreshNow) }
        )

        Column(
            modifier = Modifier.padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OneUiCard {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column {
                            Text(
                                text = info.statusText,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (info.isCharging || info.isBypassActive) OneUiColors.DeviceCareGreen else OneUiColors.TextSecondary
                            )
                            FluidRollingText(
                                text = "%${info.levelPercent}",
                                style = MaterialTheme.typography.displaySmall.copy(fontSize = 48.sp, lineHeight = 52.sp),
                                color = OneUiColors.TextPrimary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = if (info.isCharging) "Şarj Gücü" else "Anlık Güç",
                                style = MaterialTheme.typography.labelSmall,
                                color = OneUiColors.TextSecondary
                            )
                            FluidRollingText(
                                text = String.format(Locale.US, "%.2f W", abs(info.powerWatts)),
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = OneUiColors.TextPrimary
                            )
                        }
                    }

                    OneUiAnimatedGradientBar(
                        progress = info.levelPercent / 100f,
                        startColor = OneUiColors.BatteryBarStart,
                        endColor = OneUiColors.BatteryBarEnd,
                        height = 12.dp,
                        sparkleSeed = 4,
                        batteryLevelPercent = info.levelPercent
                    )
                }
            }

            OneUiCard {
                OneUiRowItem(
                    title = "Kalan Kapasite",
                    subtitle = "Kalibre edilmiş anlık mevcut yük",
                    trailingText = "${calibratedMah.roundToInt()} mAh",
                    trailingColor = OneUiColors.DeviceCareGreen
                )
                OneUiDivider()
                OneUiRowItem(
                    title = "Voltaj",
                    subtitle = "Anlık hücre gerilimi",
                    trailingText = String.format(Locale.US, "%.3f V", info.voltageVolts)
                )
                OneUiDivider()
                OneUiRowItem(
                    title = "Bağlantı & Protokol",
                    subtitle = if (info.isBypassActive) "Anakart doğrudan prizden besleniyor" else "Algılanan güç profili",
                    trailingText = info.chargeProtocolDisplay
                )
                OneUiDivider()
                OneUiRowItem(
                    title = "Sıcaklık",
                    trailingText = String.format(Locale.US, "%.1f °C", info.tempCelsius),
                    trailingColor = if (info.tempCelsius >= 39f) OneUiColors.CoralAlert else OneUiColors.TextPrimary
                )
            }

            if (lastSession.hasSessionData) {
                OneUiSectionHeader(text = "SON ŞARJ OTURUMU", modifier = Modifier.padding(top = 4.dp, bottom = 0.dp))
                OneUiCard {
                    OneUiRowItem(
                        title = "Ortalama Şarj Gücü",
                        subtitle = lastSession.protocolLabel ?: "Kayıtlı oturum",
                        trailingText = String.format(Locale.US, "%.1f W", lastSession.avgPowerW)
                    )
                    OneUiDivider()
                    OneUiRowItem(
                        title = "Ortalama Voltaj",
                        trailingText = String.format(Locale.US, "%.2f V", lastSession.avgVoltageV)
                    )
                    if (lastSession.unpluggedAtMillis > 0L) {
                        OneUiDivider()
                        OneUiRowItem(
                            title = "Prizden Çıkarılma",
                            trailingText = formatDateTime(lastSession.unpluggedAtMillis)
                        )
                    }
                }
            }

            OneUiCard {
                OneUiRowItem(
                    title = "%10 Şarj Öğrenme Eğrisi",
                    subtitle = "Her %10 dilimindeki gerçek şarj hızı ve sıcaklık profili",
                    trailingText = "Aç",
                    trailingColor = OneUiColors.SamsungBlueSoft,
                    onClick = onOpenChargeLearner
                )
            }
        }
    }
}

// =========================================================================
// 4. PİL SAĞLIĞI & DÖNGÜ EKRANI
// =========================================================================

@Composable
fun HealthCapacityScreen(
    info: DetailedBatteryInfo,
    onBack: () -> Unit
) {
    val deep = info.deepData
    val healthPct = deep.healthBsohPercent ?: deep.healthAsocPercent?.toFloat()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 36.dp)
    ) {
        OneUiSubScreenTopBar(title = "Pil Sağlığı & Döngü", onBack = onBack)

        Column(
            modifier = Modifier.padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OneUiCard {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "SİSTEM PİL SAĞLIĞI",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.3.sp,
                        color = OneUiColors.SamsungBlueSoft
                    )
                    FluidRollingText(
                        text = healthPct?.let { String.format(Locale.US, "%%%.1f", it) } ?: "Shizuku Verisi Yok",
                        style = MaterialTheme.typography.displaySmall.copy(fontSize = 42.sp),
                        color = OneUiColors.TextPrimary
                    )
                    OneUiAnimatedGradientBar(
                        progress = ((healthPct ?: 88f) / 100f).coerceIn(0.1f, 1f),
                        startColor = OneUiColors.HealthBarStart,
                        endColor = OneUiColors.HealthBarEnd,
                        height = 12.dp,
                        sparkleSeed = 5,
                        healthVioletMode = true
                    )
                }
            }

            OneUiCard {
                OneUiRowItem(
                    title = "ASOC (Kapasite Sağlığı)",
                    subtitle = "Sistem çekirdeği tarafından raporlanan sağlık",
                    trailingText = deep.healthAsocPercent?.let { "%$it" } ?: "-"
                )
                OneUiDivider()
                OneUiRowItem(
                    title = "BSOH (Detaylı Sağlık)",
                    trailingText = deep.healthBsohPercent?.let { String.format(Locale.US, "%%%.1f", it) } ?: "-"
                )
                OneUiDivider()
                OneUiRowItem(
                    title = "Şarj Döngüsü",
                    subtitle = "Toplam tamamlanmış 0→100 döngü sayısı",
                    trailingText = deep.cycleCount?.let { String.format(Locale.US, "%.2f", it) } ?: "-"
                )
                OneUiDivider()
                OneUiRowItem(
                    title = "Sistem Rekor Sıcaklığı",
                    subtitle = "Pil ömrü boyunca kaydedilen en yüksek sıcaklık",
                    trailingText = deep.recordMaxTempC?.let { String.format(Locale.US, "%.1f °C", it) } ?: "-",
                    trailingColor = OneUiColors.CoralAlert
                )
                OneUiDivider()
                OneUiRowItem(
                    title = "%100 Doluda Bekleme Süresi",
                    subtitle = "Tam doluyken prizde geçirilen kümülatif süre",
                    trailingText = deep.fullWaitRawMinutes?.let { TimeFormatters.formatEtaMinutes(it.toInt()) } ?: "-"
                )
                if (deep.timestampMillis > 0L) {
                    OneUiDivider()
                    OneUiRowItem(
                        title = "Son Derin Okuma",
                        subtitle = deep.sourceLabel,
                        trailingText = formatDateTime(deep.timestampMillis)
                    )
                }
            }
        }
    }
}

// =========================================================================
// 5. TERMAL & 3 KATMANLI İÇ DİRENÇ (mΩ) EKRANI
// =========================================================================

@Composable
fun ThermalResistanceScreen(
    info: DetailedBatteryInfo,
    onBack: () -> Unit,
    onDataChanged: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var nightCfg by remember { mutableStateOf(BatteryStorage.getNightResConfig(context)) }
    var samples by remember(info.liveUpdatedAtMillis) { mutableStateOf(BatteryStorage.readResistances(context)) }
    var isMeasuring by remember { mutableStateOf(false) }
    var measureMessage by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 36.dp)
    ) {
        OneUiSubScreenTopBar(title = "Termal & İç Direnç", onBack = onBack)

        Column(
            modifier = Modifier.padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 3 Katmanlı İç Direnç Özeti
            OneUiCard {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "3 KATMANLI İÇ DİRENÇ (mΩ)",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.3.sp,
                        color = OneUiColors.SamsungBlueSoft
                    )
                    Text(
                        text = "En güvenilir ölçüm gece 03:00–06:00 serin dinlenme ortalamasıdır.",
                        style = MaterialTheme.typography.labelMedium,
                        color = OneUiColors.TextSecondary
                    )
                }
                OneUiDivider()
                OneUiRowItem(
                    title = "1. Gece Dinlenme Ortalaması (Asıl)",
                    subtitle = "03:00–06:00 arası 18–27 °C, ekran kapalı",
                    trailingText = info.nightAverageResistanceMohm?.let { String.format(Locale.US, "%.1f mΩ", it) } ?: "Bekleniyor",
                    trailingColor = OneUiColors.DeviceCareGreen
                )
                OneUiDivider()
                OneUiRowItem(
                    title = "2. Son Yük Geçişi / Darbe Ölçümü",
                    subtitle = "Gerçek ΔV / ΔI gerilim düşümü",
                    trailingText = info.measuredResistanceMohm?.let { String.format(Locale.US, "%.1f mΩ", it) } ?: "Ölçülmedi"
                )
                OneUiDivider()
                OneUiRowItem(
                    title = "3. Kimyasal Yaşlanma Modeli (Yedek)",
                    subtitle = "ASOC + döngü + pil yaşı + anlık sıcaklık",
                    trailingText = String.format(Locale.US, "%.1f mΩ", info.modelResistanceMohm),
                    trailingColor = OneUiColors.SamsungBlueSoft
                )
            }

            // Anlık Kontrollü Darbe Ölçümü Butonu
            OneUiCard {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Anlık DC İç Direnç Testi",
                        style = MaterialTheme.typography.titleMedium,
                        color = OneUiColors.TextPrimary
                    )
                    Text(
                        text = "2 saniyelik kontrollü işlem yüküyle voltaj düşümünü ölçüp gerçek mΩ değerini kaydeder.",
                        style = MaterialTheme.typography.labelMedium,
                        color = OneUiColors.TextSecondary
                    )
                    OneUiPillButton(
                        text = if (isMeasuring) "Ölçülüyor (2 sn)..." else "Şimdi Ölç",
                        enabled = !isMeasuring,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            isMeasuring = true
                            measureMessage = null
                            scope.launch {
                                val res = ResistancePulseSampler.runControlledPulse(
                                    context = context,
                                    sourceLabel = "Manuel Darbe",
                                    requireCoolTemp = false,
                                    requireRested = false
                                )
                                if (res != null) {
                                    BatteryStorage.appendResistance(context, res)
                                    samples = BatteryStorage.readResistances(context)
                                    measureMessage = String.format(
                                        Locale.US,
                                        "Ölçüm kaydedildi: %.1f mΩ (ΔV: %.1f mV)",
                                        res.mohm,
                                        res.deltaVoltageMv
                                    )
                                    onDataChanged()
                                } else {
                                    measureMessage = "Yeterli yük farkı oluşmadı (şarjda değilken tekrar dene)."
                                }
                                isMeasuring = false
                            }
                        }
                    )
                    measureMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.labelMedium,
                            color = OneUiColors.DeviceCareGreen
                        )
                    }
                }
            }

            // Gece Serin Ölçüm Otomasyonu
            OneUiCard {
                OneUiSwitchRow(
                    title = "Gece Otomatik İç Direnç Ölçümü",
                    subtitle = "Her gece ${String.format(Locale.US, "%02d:00–%02d:00", nightCfg.startHour, nightCfg.endHour)} arası serin dinlenmede",
                    checked = nightCfg.enabled,
                    onCheckedChange = { enabled ->
                        nightCfg = nightCfg.copy(enabled = enabled)
                        WorkSchedulers.applyNightResistanceSchedule(context, nightCfg)
                    }
                )
            }

            // Son Ölçümler Listesi
            if (samples.isNotEmpty()) {
                OneUiSectionHeader(text = "SON ÖLÇÜMLER", modifier = Modifier.padding(top = 4.dp, bottom = 0.dp))
                OneUiCard {
                    samples.take(10).forEachIndexed { idx, s ->
                        if (idx > 0) OneUiDivider()
                        OneUiRowItem(
                            title = String.format(Locale.US, "%.1f mΩ • %s", s.mohm, s.source),
                            subtitle = String.format(
                                Locale.US,
                                "%s • %.1f °C • ΔV %.1f mV",
                                formatDateTime(s.timestampMillis),
                                s.tempCelsius,
                                s.deltaVoltageMv
                            )
                        )
                    }
                }
            }
        }
    }
}

// =========================================================================
// 6. %10 ŞARJ ÖĞRENME MOTORU EKRANI
// =========================================================================

@Composable
fun ChargeLearnerScreen(
    info: DetailedBatteryInfo,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val profile = remember(info.liveUpdatedAtMillis) { BatteryStorage.readChargeLearner(context) }
    val bucketMap = remember(profile) { profile.buckets.associateBy { it.bucketIndex } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 36.dp)
    ) {
        OneUiSubScreenTopBar(title = "%10 Şarj Öğrenme", onBack = onBack)

        Column(
            modifier = Modifier.padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OneUiCard {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "CİHAZ İÇİ ŞARJ EĞRİSİ ÖĞRENME",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.3.sp,
                        color = OneUiColors.DeviceCareGreen
                    )
                    Text(
                        text = "${profile.totalSessionsLearned} şarj oturumu • ${profile.buckets.size}/10 dilim aktif",
                        style = MaterialTheme.typography.titleMedium,
                        color = OneUiColors.TextPrimary
                    )
                    Text(
                        text = "Telefon şarj oldukça her %10'luk dilimdeki gerçek Watt, dolum hızı ve sıcaklık profili üstel hareketli ortalama (EMA) ile öğrenilir.",
                        style = MaterialTheme.typography.labelMedium,
                        color = OneUiColors.TextSecondary
                    )
                }
            }

            OneUiCard {
                for (bucketIdx in 0..9) {
                    if (bucketIdx > 0) OneUiDivider()
                    val stat = bucketMap[bucketIdx]
                    val rangeLabel = "%${bucketIdx * 10} – %${bucketIdx * 10 + 9}"
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = rangeLabel,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = OneUiColors.TextPrimary
                            )
                            Text(
                                text = if (stat != null) {
                                    String.format(
                                        Locale.US,
                                        "%.1f W • %.1f°C (%d örnek)",
                                        stat.emaWatts,
                                        stat.emaTempCelsius,
                                        stat.sampleCount
                                    )
                                } else {
                                    "Henüz veri yok"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (stat != null) OneUiColors.DeviceCareGreen else OneUiColors.TextMuted
                            )
                        }
                        OneUiAnimatedGradientBar(
                            progress = if (stat != null) (stat.emaWatts / 45f).coerceIn(0.08f, 1f) else 0.04f,
                            startColor = OneUiColors.BatteryBarStart,
                            endColor = OneUiColors.BatteryBarEnd,
                            height = 9.dp,
                            sparkleSeed = 20 + bucketIdx,
                            healthVioletMode = stat == null
                        )
                    }
                }
            }
        }
    }
}

// =========================================================================
// 7. PİL YAŞI & ÜRETİM TARİHİ EKRANI
// =========================================================================

@Composable
fun BatteryAgeScreen(
    info: DetailedBatteryInfo,
    onBack: () -> Unit,
    onDataChanged: () -> Unit
) {
    val context = LocalContext.current
    var manualDate by remember { mutableStateOf(BatteryStorage.getManualFirstUseDate(context)) }
    val effectiveDate = info.deepData.firstUseDateStr
        ?: info.deepData.manufactureDateStr
        ?: manualDate.ifBlank { null }
    val ageResult = TimeFormatters.parseBatteryAge(effectiveDate)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 36.dp)
    ) {
        OneUiSubScreenTopBar(title = "Pil Yaşı", onBack = onBack)

        Column(
            modifier = Modifier.padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OneUiCard {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "HESAPLANAN PİL YAŞI",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.3.sp,
                        color = OneUiColors.SamsungBlueSoft
                    )
                    Text(
                        text = ageResult?.first ?: "Tarih Bulunamadı",
                        style = MaterialTheme.typography.displaySmall,
                        color = OneUiColors.TextPrimary
                    )
                }
                OneUiDivider()
                OneUiRowItem(
                    title = "İlk Kullanım Tarihi (Shizuku)",
                    trailingText = formatRaw8Date(info.deepData.firstUseDateStr)
                )
                OneUiDivider()
                OneUiRowItem(
                    title = "Üretim Tarihi (Shizuku)",
                    trailingText = formatRaw8Date(info.deepData.manufactureDateStr)
                )
            }

            OneUiCard {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Manuel İlk Kullanım Tarihi",
                        style = MaterialTheme.typography.titleMedium,
                        color = OneUiColors.TextPrimary
                    )
                    Text(
                        text = "Shizuku okuyamazsa YYYYMMDD formatında (örn: 20240515) girebilirsin.",
                        style = MaterialTheme.typography.labelMedium,
                        color = OneUiColors.TextSecondary
                    )
                    OutlinedTextField(
                        value = manualDate,
                        onValueChange = { manualDate = it.filter { ch -> ch.isDigit() }.take(8) },
                        singleLine = true,
                        placeholder = { Text("20240515", color = OneUiColors.TextMuted) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OneUiPillButton(
                        text = "Kaydet",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            BatteryStorage.saveManualFirstUseDate(context, manualDate)
                            onDataChanged()
                        }
                    )
                }
            }
        }
    }
}

// =========================================================================
// 8. KORUMA ALARMLARI EKRANI (SICAKLIK, YÜKSEK ŞARJ BEKLEME, BOŞTA TÜKETİM)
// =========================================================================

@Composable
fun ThermalGuardScreen(
    onBack: () -> Unit,
    onRequestNotificationPermission: () -> Unit
) {
    val context = LocalContext.current

    var guardEnabled by remember { mutableStateOf(BatteryStorage.getGuardServiceEnabled(context)) }
    var thermalCfg by remember { mutableStateOf(BatteryStorage.getThermalConfig(context)) }
    var highChargeCfg by remember { mutableStateOf(BatteryStorage.getHighChargeWaitConfig(context)) }
    var idleDrainCfg by remember { mutableStateOf(BatteryStorage.getIdleDrainConfig(context)) }
    val todayEntries = remember { BatteryStorage.getTodayAlertEntries(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 36.dp)
    ) {
        OneUiSubScreenTopBar(title = "Koruma & Öğrenme", onBack = onBack)

        Column(
            modifier = Modifier.padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Ana Arka Plan Servisi
            OneUiCard {
                OneUiSwitchRow(
                    title = "Arka Plan Koruma & Öğrenme Servisi",
                    subtitle = "%10 şarj öğrenme, yük geçişi iç direnç ve koruma alarmları için sessiz servis",
                    checked = guardEnabled,
                    onCheckedChange = { v ->
                        if (v) onRequestNotificationPermission()
                        guardEnabled = v
                        BatteryStorage.saveGuardServiceEnabled(context, v)
                        BatteryGuardService.syncServiceState(context)
                    }
                )
            }

            // 1. Yüksek Sıcaklık Koruması
            OneUiCard {
                OneUiSwitchRow(
                    title = "Yüksek Sıcaklık Uyarısı",
                    subtitle = "${thermalCfg.thresholdCelsius} °C üzerinde ${thermalCfg.durationMinutes} dk kalınca uyar",
                    checked = thermalCfg.enabled,
                    onCheckedChange = { v ->
                        if (v) onRequestNotificationPermission()
                        thermalCfg = thermalCfg.copy(enabled = v)
                        BatteryStorage.saveThermalConfig(context, thermalCfg)
                        BatteryGuardService.syncServiceState(context)
                    }
                )
                if (thermalCfg.enabled) {
                    OneUiDivider()
                    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                        Text(
                            text = "Eşik Sıcaklık: ${thermalCfg.thresholdCelsius} °C",
                            style = MaterialTheme.typography.labelMedium,
                            color = OneUiColors.TextPrimary
                        )
                        OneUiLiquidSlider(
                            value = thermalCfg.thresholdCelsius.toFloat(),
                            valueRange = 35f..50f,
                            step = 1f,
                            onValueChange = {
                                thermalCfg = thermalCfg.copy(thresholdCelsius = it.roundToInt())
                            },
                            onValueChangeFinished = {
                                BatteryStorage.saveThermalConfig(context, thermalCfg)
                            }
                        )
                        Text(
                            text = "Süre: ${thermalCfg.durationMinutes} dakika",
                            style = MaterialTheme.typography.labelMedium,
                            color = OneUiColors.TextPrimary
                        )
                        OneUiLiquidSlider(
                            value = thermalCfg.durationMinutes.toFloat(),
                            valueRange = 1f..5f,
                            step = 1f,
                            onValueChange = {
                                thermalCfg = thermalCfg.copy(durationMinutes = it.roundToInt())
                            },
                            onValueChangeFinished = {
                                BatteryStorage.saveThermalConfig(context, thermalCfg)
                            }
                        )
                    }
                }
            }

            // 2. Yüksek Şarjda Bekleme
            OneUiCard {
                OneUiSwitchRow(
                    title = "Yüksek Şarjda Bekleme Uyarısı",
                    subtitle = "%${highChargeCfg.thresholdPercent}+ prizde ${highChargeCfg.waitMinutes} dk bekleyince uyar",
                    checked = highChargeCfg.enabled,
                    onCheckedChange = { v ->
                        if (v) onRequestNotificationPermission()
                        highChargeCfg = highChargeCfg.copy(enabled = v)
                        BatteryStorage.saveHighChargeWaitConfig(context, highChargeCfg)
                        BatteryGuardService.syncServiceState(context)
                    }
                )
                if (highChargeCfg.enabled) {
                    OneUiDivider()
                    val pctOptions = listOf("%80", "%85", "%90", "%95", "%100")
                    val selIdx = ((highChargeCfg.thresholdPercent - 80) / 5).coerceIn(0, 4)
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        LiquidGlassSegmentedControl(
                            options = pctOptions,
                            selectedIndex = selIdx,
                            onSelectIndex = { idx ->
                                highChargeCfg = highChargeCfg.copy(thresholdPercent = 80 + idx * 5)
                                BatteryStorage.saveHighChargeWaitConfig(context, highChargeCfg)
                            }
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Bekleme Süresi: ${highChargeCfg.waitMinutes} dk",
                            style = MaterialTheme.typography.labelMedium,
                            color = OneUiColors.TextPrimary,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        OneUiLiquidSlider(
                            value = highChargeCfg.waitMinutes.toFloat(),
                            valueRange = 1f..45f,
                            step = 1f,
                            onValueChange = {
                                highChargeCfg = highChargeCfg.copy(waitMinutes = it.roundToInt())
                            },
                            onValueChangeFinished = {
                                BatteryStorage.saveHighChargeWaitConfig(context, highChargeCfg)
                            }
                        )
                    }
                }
            }

            // 3. Anormal Boşta Tüketim
            OneUiCard {
                OneUiSwitchRow(
                    title = "Anormal Boşta Tüketim Uyarısı",
                    subtitle = "Ekran kapalıyken saatte %${idleDrainCfg.thresholdPercentPerHour}+ düşüşte uyar",
                    checked = idleDrainCfg.enabled,
                    onCheckedChange = { v ->
                        if (v) onRequestNotificationPermission()
                        idleDrainCfg = idleDrainCfg.copy(enabled = v)
                        BatteryStorage.saveIdleDrainConfig(context, idleDrainCfg)
                        BatteryGuardService.syncServiceState(context)
                    }
                )
                if (idleDrainCfg.enabled) {
                    OneUiDivider()
                    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                        Text(
                            text = "Eşik: Saatte %${idleDrainCfg.thresholdPercentPerHour}",
                            style = MaterialTheme.typography.labelMedium,
                            color = OneUiColors.TextPrimary
                        )
                        OneUiLiquidSlider(
                            value = idleDrainCfg.thresholdPercentPerHour.toFloat(),
                            valueRange = 3f..12f,
                            step = 1f,
                            onValueChange = {
                                idleDrainCfg = idleDrainCfg.copy(thresholdPercentPerHour = it.roundToInt())
                            },
                            onValueChangeFinished = {
                                BatteryStorage.saveIdleDrainConfig(context, idleDrainCfg)
                            }
                        )
                    }
                }
            }

            // Bugünkü Uyarılar
            if (todayEntries.isNotEmpty()) {
                OneUiSectionHeader(text = "BUGÜNKÜ UYARILAR", modifier = Modifier.padding(top = 4.dp, bottom = 0.dp))
                OneUiCard {
                    todayEntries.forEachIndexed { idx, entry ->
                        if (idx > 0) OneUiDivider()
                        OneUiRowItem(
                            title = entry.title,
                            subtitle = "${formatClock(entry.timestampMillis)} • ${entry.detail}",
                            trailingText = entry.badgeText,
                            trailingColor = OneUiColors.CoralAlert
                        )
                    }
                }
            }
        }
    }
}

// =========================================================================
// 9. OTOMATİK KAYIT & GEÇMİŞ EKRANI
// =========================================================================

@Composable
fun AutoLogScreen(
    onBack: () -> Unit,
    onManualLogNow: (onFinished: () -> Unit) -> Unit
) {
    val context = LocalContext.current
    var bgCfg by remember { mutableStateOf(BatteryStorage.getBgConfig(context)) }
    var entries by remember { mutableStateOf(BatteryStorage.readEntries(context)) }
    var isLogging by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 36.dp)
    ) {
        OneUiSubScreenTopBar(title = "Arka Plan Kayıtları", onBack = onBack)

        Column(
            modifier = Modifier.padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OneUiCard {
                OneUiSwitchRow(
                    title = "Periyodik Sessiz Kayıt",
                    subtitle = bgCfg.formatLabel(),
                    checked = bgCfg.enabled,
                    onCheckedChange = { enabled ->
                        val res = WorkSchedulers.applyAutoLogSchedule(context, bgCfg.copy(enabled = enabled))
                        bgCfg = res.effectiveConfig
                    }
                )
                if (bgCfg.enabled) {
                    OneUiDivider()
                    val units = listOf(TimeUnitOption.MINUTES, TimeUnitOption.HOURS)
                    val unitIdx = if (bgCfg.unit == TimeUnitOption.HOURS) 1 else 0
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        LiquidGlassSegmentedControl(
                            options = listOf("Dakika", "Saat"),
                            selectedIndex = unitIdx,
                            onSelectIndex = { idx ->
                                val newUnit = units[idx]
                                val amt = if (newUnit == TimeUnitOption.MINUTES) bgCfg.amount.coerceIn(15, 60) else bgCfg.amount.coerceIn(1, 24)
                                val res = WorkSchedulers.applyAutoLogSchedule(context, bgCfg.copy(amount = amt, unit = newUnit))
                                bgCfg = res.effectiveConfig
                            }
                        )
                        val range = if (bgCfg.unit == TimeUnitOption.HOURS) 1f..24f else 15f..60f
                        OneUiLiquidSlider(
                            value = bgCfg.amount.toFloat().coerceIn(range.start, range.endInclusive),
                            valueRange = range,
                            step = 1f,
                            onValueChange = {
                                bgCfg = bgCfg.copy(amount = it.roundToInt())
                            },
                            onValueChangeFinished = {
                                val res = WorkSchedulers.applyAutoLogSchedule(context, bgCfg)
                                bgCfg = res.effectiveConfig
                            }
                        )
                    }
                }
                OneUiDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OneUiPillButton(
                        text = if (isLogging) "Kaydediliyor..." else "Şimdi Kayıt Al",
                        enabled = !isLogging,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            isLogging = true
                            onManualLogNow {
                                entries = BatteryStorage.readEntries(context)
                                isLogging = false
                            }
                        }
                    )
                    if (entries.isNotEmpty()) {
                        OneUiPillButton(
                            text = "Temizle",
                            containerColor = OneUiColors.CardElevated,
                            contentColor = OneUiColors.CoralAlert,
                            onClick = {
                                BatteryStorage.clearEntries(context)
                                entries = emptyList()
                            }
                        )
                    }
                }
            }

            if (entries.isNotEmpty()) {
                OneUiSectionHeader(text = "KAYIT GEÇMİŞİ (${entries.size})", modifier = Modifier.padding(top = 4.dp, bottom = 0.dp))
                OneUiCard {
                    entries.take(25).forEachIndexed { idx, e ->
                        if (idx > 0) OneUiDivider()
                        OneUiRowItem(
                            title = "%${e.levelPercent} • ${String.format(Locale.US, "%.1f °C", e.tempCelsius)} • ${e.triggerType}",
                            subtitle = buildString {
                                append(formatDateTime(e.timestampMillis))
                                e.healthAsocPercent?.let { append(" • ASOC %$it") }
                                e.cycleCount?.let { append(String.format(Locale.US, " • %.0f döngü", it)) }
                                e.resistanceMohm?.let { append(String.format(Locale.US, " • %.0f mΩ", it)) }
                            }
                        )
                    }
                }
            }
        }
    }
}

// =========================================================================
// 10. AYARLAR, SHİZUKU & YEDEKLEME EKRANI
// =========================================================================

@Composable
fun SettingsScreen(
    shizukuStatus: String,
    shizukuConnected: Boolean,
    liveConfig: IntervalConfig,
    forceMicro: Boolean,
    fullWaitInSeconds: Boolean,
    fullDumpPreview: String?,
    showBackButton: Boolean,
    onRequestShizuku: () -> Unit,
    onSaveLiveConfig: (IntervalConfig) -> Unit,
    onToggleForceMicro: (Boolean) -> Unit,
    onToggleFullWaitInSeconds: (Boolean) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onExportCsv: () -> Unit,
    onShowFullDump: () -> Unit,
    onDismissFullDump: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = if (showBackButton) 36.dp else 114.dp)
    ) {
        if (showBackButton) {
            OneUiSubScreenTopBar(title = "Ayarlar & Yedekleme", onBack = onBack)
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 10.dp)
            ) {
                Text(
                    text = "Ayarlar",
                    style = MaterialTheme.typography.displaySmall,
                    color = OneUiColors.TextPrimary
                )
                Text(
                    text = "Shizuku, yenileme hızı ve tam yedekleme",
                    style = MaterialTheme.typography.labelMedium,
                    color = OneUiColors.TextSecondary
                )
            }
        }

        Column(
            modifier = Modifier.padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Shizuku Kartı
            OneUiCard {
                OneUiRowItem(
                    title = "Shizuku Bağlantısı",
                    subtitle = shizukuStatus,
                    trailingText = if (shizukuConnected) "Bağlı" else "İzin İste",
                    trailingColor = if (shizukuConnected) OneUiColors.DeviceCareGreen else OneUiColors.AmberWarn,
                    onClick = onRequestShizuku
                )
                OneUiDivider()
                OneUiRowItem(
                    title = "Ham Pil Dökümü (dumpsys)",
                    subtitle = "Shizuku üzerinden sistem pil çıktısını incele",
                    trailingText = "Gör",
                    trailingColor = OneUiColors.SamsungBlueSoft,
                    onClick = onShowFullDump
                )
            }

            // Yedekleme & Dışa Aktarma (My Galaxy v1 Yedekleri ile Tam Uyumlu)
            OneUiSectionHeader(text = "YEDEKLEME & VERİ AKTARIMI", modifier = Modifier.padding(top = 4.dp, bottom = 0.dp))
            OneUiCard {
                OneUiRowItem(
                    title = "Tam Yedek Dışa Aktar (.json)",
                    subtitle = "Tüm ayarlar, %10 öğrenme eğrisi, gece iç direnç ve kayıt geçmişi",
                    trailingText = "Kaydet",
                    trailingColor = OneUiColors.DeviceCareGreen,
                    onClick = onExportBackup
                )
                OneUiDivider()
                OneUiRowItem(
                    title = "Tam Yedek İçeri Aktar (.json)",
                    subtitle = "MyCore veya eski My Galaxy yedeğini tek dokunuşla geri yükle",
                    trailingText = "Yükle",
                    trailingColor = OneUiColors.SamsungBlueSoft,
                    onClick = onImportBackup
                )
                OneUiDivider()
                OneUiRowItem(
                    title = "Geçmişi CSV Olarak Dışa Aktar",
                    subtitle = "Excel / tablo uyumlu UTF-8 rapor dosyası",
                    trailingText = "CSV",
                    onClick = onExportCsv
                )
            }

            // Canlı Yenileme & Sensör Kalibrasyonu
            OneUiSectionHeader(text = "CANLI YENİLEME & KALİBRASYON", modifier = Modifier.padding(top = 4.dp, bottom = 0.dp))
            OneUiCard {
                OneUiSwitchRow(
                    title = "Otomatik Canlı Yenileme",
                    subtitle = liveConfig.formatLabel(),
                    checked = liveConfig.enabled,
                    onCheckedChange = { enabled ->
                        onSaveLiveConfig(liveConfig.copy(enabled = enabled))
                    }
                )
                if (liveConfig.enabled) {
                    OneUiDivider()
                    val unitIdx = when (liveConfig.unit) {
                        TimeUnitOption.SECONDS -> 0
                        TimeUnitOption.MINUTES -> 1
                        TimeUnitOption.HOURS -> 2
                    }
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        LiquidGlassSegmentedControl(
                            options = listOf("Saniye", "Dakika", "Saat"),
                            selectedIndex = unitIdx,
                            onSelectIndex = { idx ->
                                val unit = listOf(TimeUnitOption.SECONDS, TimeUnitOption.MINUTES, TimeUnitOption.HOURS)[idx]
                                val amt = when (unit) {
                                    TimeUnitOption.SECONDS -> liveConfig.amount.coerceIn(2, 30)
                                    TimeUnitOption.MINUTES -> liveConfig.amount.coerceIn(1, 30)
                                    TimeUnitOption.HOURS -> liveConfig.amount.coerceIn(1, 12)
                                }
                                onSaveLiveConfig(liveConfig.copy(amount = amt, unit = unit))
                            }
                        )
                        val range = when (liveConfig.unit) {
                            TimeUnitOption.SECONDS -> 2f..30f
                            TimeUnitOption.MINUTES -> 1f..30f
                            TimeUnitOption.HOURS -> 1f..12f
                        }
                        OneUiLiquidSlider(
                            value = liveConfig.amount.toFloat().coerceIn(range.start, range.endInclusive),
                            valueRange = range,
                            step = 1f,
                            onValueChange = {
                                onSaveLiveConfig(liveConfig.copy(amount = it.roundToInt()))
                            }
                        )
                    }
                }
                OneUiDivider()
                OneUiSwitchRow(
                    title = "Mikroamper → Miliamper Zorla",
                    subtitle = "Güç (W) değeri 1000 kat yüksek görünüyorsa aç",
                    checked = forceMicro,
                    onCheckedChange = onToggleForceMicro
                )
                OneUiDivider()
                OneUiSwitchRow(
                    title = "%100 Bekleme Birimi Saniye",
                    subtitle = "Shizuku ham bekleme değeri saniye cinsindeyse aç",
                    checked = fullWaitInSeconds,
                    onCheckedChange = onToggleFullWaitInSeconds
                )
            }
        }
    }

    if (fullDumpPreview != null) {
        AlertDialog(
            onDismissRequest = onDismissFullDump,
            confirmButton = {
                TextButton(onClick = onDismissFullDump) {
                    Text("Kapat", color = OneUiColors.SamsungBlueSoft)
                }
            },
            title = { Text("dumpsys battery", color = OneUiColors.TextPrimary) },
            text = {
                Box(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = fullDumpPreview,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = OneUiColors.TextSecondary
                    )
                }
            },
            containerColor = Color(0xFF0E1628)
        )
    }
}

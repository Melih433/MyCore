package com.melih.mycore.data

import android.os.Build
import java.util.Locale

enum class DeviceProfile(
    val code: String,
    val displayName: String,
    val shortName: String,
    val modelCode: String,
    val nominalMah: Int,
    val typicalMah: Int,
    val maxWiredWatts: Int,
    val supports45W: Boolean,
    val baseResistanceMohm: Float,
    val ratedCyclesTo80Percent: Int
) {
    S24(
        code = "S24",
        displayName = "Galaxy S24",
        shortName = "S24",
        modelCode = "SM-S921B",
        nominalMah = 3880,
        typicalMah = 4000,
        maxWiredWatts = 25,
        supports45W = false,
        baseResistanceMohm = 70f,
        ratedCyclesTo80Percent = 2000
    ),
    S24_ULTRA(
        code = "S24_ULTRA",
        displayName = "Galaxy S24 Ultra",
        shortName = "S24 Ultra",
        modelCode = "SM-S928B",
        nominalMah = 4855,
        typicalMah = 5000,
        maxWiredWatts = 45,
        supports45W = true,
        baseResistanceMohm = 58f,
        ratedCyclesTo80Percent = 2000
    );

    companion object {
        fun fromCode(code: String?): DeviceProfile =
            entries.firstOrNull { it.code == code } ?: S24_ULTRA

        fun detectRecommendedFromBuild(): DeviceProfile? {
            val m = Build.MODEL.uppercase(Locale.US)
            return when {
                m.contains("S928") || m.contains("S24 ULTRA") -> S24_ULTRA
                m.contains("S921") || (m.contains("S24") && !m.contains("S926") && !m.contains("ULTRA") && !m.contains("PLUS") && !m.contains("FE")) -> S24
                else -> null
            }
        }
    }
}

enum class TimeUnitOption(val code: String, val label: String, val multiplierMs: Long) {
    SECONDS("SEC", "Saniye", 1_000L),
    MINUTES("MIN", "Dakika", 60_000L),
    HOURS("HOUR", "Saat", 3_600_000L);

    companion object {
        fun fromCode(code: String?): TimeUnitOption =
            entries.firstOrNull { it.code == code } ?: MINUTES
    }
}

data class IntervalConfig(
    val enabled: Boolean,
    val amount: Int,
    val unit: TimeUnitOption
) {
    fun toMillis(): Long = amount.coerceAtLeast(1).toLong() * unit.multiplierMs

    fun toMinutesRoundedUp(): Long = when (unit) {
        TimeUnitOption.SECONDS -> ((amount + 59) / 60).coerceAtLeast(1).toLong()
        TimeUnitOption.MINUTES -> amount.coerceAtLeast(1).toLong()
        TimeUnitOption.HOURS -> amount.coerceAtLeast(1).toLong() * 60L
    }

    fun formatLabel(): String {
        if (!enabled) return "Otomatik yenileme kapalı"
        return "Her $amount ${unit.label.lowercase()}"
    }
}

enum class ReportPeriod(val label: String, val days: Int) {
    DAY_1("1 Gün", 1),
    DAY_2("2 Gün", 2),
    DAY_3("3 Gün", 3),
    DAY_4("4 Gün", 4),
    DAY_5("5 Gün", 5),
    DAY_6("6 Gün", 6),
    WEEK_1("1 Hafta", 7),
    MONTH_1("1 Ay", 30),
    MONTH_2("2 Ay", 60),
    MONTH_3("3 Ay", 90)
}

enum class WidgetMetric(val code: String, val shortLabel: String, val fullLabel: String) {
    TEMP("TEMP", "Sıcaklık", "Pil Sıcaklığı (°C)"),
    CURRENT("CURRENT", "Akım", "Anlık Akım (mA)"),
    POWER("POWER", "Güç", "Anlık Güç (W)"),
    VOLTAGE("VOLTAGE", "Voltaj", "Pil Voltajı (V)"),
    ASOC("ASOC", "Sağlık", "Pil Sağlığı (ASOC %)"),
    CYCLES("CYCLES", "Döngü", "Şarj Döngüsü"),
    RESISTANCE("RESISTANCE", "İç Direnç", "İç Direnç (mΩ)"),
    CAPACITY("CAPACITY", "Kapasite", "Kalan Kapasite (mAh)");

    companion object {
        fun fromCode(code: String): WidgetMetric? = entries.firstOrNull { it.code == code }
    }
}

data class WidgetConfig(
    val selectedMetrics: List<WidgetMetric> = listOf(
        WidgetMetric.TEMP,
        WidgetMetric.CURRENT,
        WidgetMetric.POWER,
        WidgetMetric.VOLTAGE,
        WidgetMetric.ASOC,
        WidgetMetric.CYCLES
    ),
    val showLastUpdated: Boolean = true
)

enum class NowBarMode(val code: String, val title: String, val subtitle: String) {
    OFF("OFF", "Kapalı", "Kilit ekranı ve AOD pil kapsülü gösterilmez"),
    CHARGING_ONLY("CHARGING", "Yalnızca şarj olurken", "Kablo veya kablosuz ped takılınca belirir, çıkınca kaybolur"),
    ALWAYS("ALWAYS", "Sürekli (7/24)", "Şarjda değilken de anlık deşarj ve pil bilgilerini gösterir");

    companion object {
        fun fromCode(code: String?): NowBarMode =
            entries.firstOrNull { it.code == code } ?: OFF
    }
}

enum class NowBarMetric(val code: String, val shortLabel: String, val fullLabel: String) {
    POWER("POWER", "Güç (W)", "Anlık Güç (Şarj +W / Deşarj -W)"),
    TEMP("TEMP", "Sıcaklık", "Pil Sıcaklığı (°C)"),
    CAPACITY_MAH("CAPACITY_MAH", "Kalan mAh", "Kalibre Edilmiş Kalan Kapasite (mAh)"),
    LEVEL_ETA("LEVEL_ETA", "% ve Süre", "Şarj Yüzdesi ve Kalan Süre"),
    VOLTAGE("VOLTAGE", "Voltaj", "Pil Voltajı (V)"),
    CURRENT("CURRENT", "Akım (mA)", "Anlık Akım (mA)"),
    RESISTANCE("RESISTANCE", "İç Direnç", "İç Direnç (mΩ)");

    companion object {
        fun fromCode(code: String): NowBarMetric? = entries.firstOrNull { it.code == code }
    }
}

data class NowBarConfig(
    val mode: NowBarMode = NowBarMode.OFF,
    val selectedMetrics: List<NowBarMetric> = listOf(
        NowBarMetric.POWER,
        NowBarMetric.TEMP,
        NowBarMetric.CAPACITY_MAH,
        NowBarMetric.LEVEL_ETA
    ),
    val lockScreenOnly: Boolean = false
)

data class ThermalAlertConfig(
    val enabled: Boolean = false,
    val thresholdCelsius: Int = 42,
    val durationMinutes: Int = 2
)

data class HighChargeWaitConfig(
    val enabled: Boolean = false,
    val thresholdPercent: Int = 100,
    val waitMinutes: Int = 30
)

data class IdleDrainAlertConfig(
    val enabled: Boolean = false,
    val thresholdPercentPerHour: Int = 5
)

data class DailyAlertSummary(
    val dateKey: String = "",
    val thermalCount: Int = 0,
    val highChargeWaitCount: Int = 0,
    val idleDrainCount: Int = 0
) {
    val totalCount: Int
        get() = thermalCount + highChargeWaitCount + idleDrainCount
}

data class AlertLogEntry(
    val timestampMillis: Long,
    val type: IslandPopupType,
    val title: String,
    val badgeText: String,
    val detail: String
)

enum class IslandPopupType(val code: String) {
    THERMAL("THERMAL"),
    HIGH_CHARGE_WAIT("HIGH_CHARGE_WAIT"),
    IDLE_DRAIN("IDLE_DRAIN"),
    NIGHT_RESISTANCE("NIGHT_RESISTANCE");

    companion object {
        fun fromCode(code: String?): IslandPopupType =
            entries.firstOrNull { it.code == code } ?: THERMAL
    }
}

data class NightResistanceConfig(
    val enabled: Boolean = true,
    val startHour: Int = 3,
    val endHour: Int = 6
)

data class LabsConfig(
    val chargerPopupEnabled: Boolean = true,
    val wired25wModel: String = "EP-TA800",
    val wired45wModel: String = "EP-T4510",
    val wireless15wModel: String = "EP-P5400T",
    val lockScreenDurationSec: Int = 5,
    val homeScreenDurationSec: Int = 5,
    val inAppDurationSec: Int = 5,
    val useDeviceMediaInPopup: Boolean = false
)

data class DetectedAccessory(
    val modelCode: String,
    val title: String,
    val subtitle: String,
    val wattageBadge: String,
    val isWireless: Boolean,
    val isOriginalSamsung: Boolean
)

data class LastChargeSession(
    val unpluggedAtMillis: Long = 0L,
    val startedAtMillis: Long = 0L,
    val avgCurrentMa: Float = 0f,
    val avgVoltageV: Float = 0f,
    val avgPowerW: Float = 0f,
    val maxAdapterCurrentMa: Float? = null,
    val maxAdapterVoltageV: Float? = null,
    val protocolLabel: String? = null,
    val sampleCount: Int = 0
) {
    val hasSessionData: Boolean
        get() = sampleCount > 0 || maxAdapterCurrentMa != null || maxAdapterVoltageV != null
}

data class ResistanceMeasurement(
    val timestampMillis: Long,
    val mohm: Float,
    val tempCelsius: Float,
    val deltaCurrentMa: Float,
    val deltaVoltageMv: Float,
    val source: String
)

data class DeepBatterySnapshot(
    val timestampMillis: Long = 0L,
    val sourceLabel: String = "",
    val healthAsocPercent: Int? = null,
    val healthBsohPercent: Float? = null,
    val cycleCount: Float? = null,
    val maxChargingCurrentMa: Float? = null,
    val maxChargingVoltageV: Float? = null,
    val recordMaxTempC: Float? = null,
    val recordMaxCurrentMa: Float? = null,
    val fullWaitRawMinutes: Long? = null,
    val chargeProtocolLabel: String? = null,
    val firstUseDateStr: String? = null,
    val manufactureDateStr: String? = null,
    val filteredDump: String = ""
) {
    val hasAnyData: Boolean
        get() = timestampMillis > 0L && (
            healthAsocPercent != null ||
            healthBsohPercent != null ||
            cycleCount != null ||
            recordMaxTempC != null ||
            recordMaxCurrentMa != null ||
            fullWaitRawMinutes != null ||
            filteredDump.isNotBlank()
        )
}

data class DetailedBatteryInfo(
    val liveUpdatedAtMillis: Long = 0L,
    val levelPercent: Int = 0,
    val isCharging: Boolean = false,
    val isPlugged: Boolean = false,
    val isWirelessPlugged: Boolean = false,
    val isBypassActive: Boolean = false,
    val statusText: String = "Bilinmiyor",
    val chargeProtocolDisplay: String = "Batarya kullanımı",
    val tempCelsius: Float = 0f,
    val voltageVolts: Float = 0f,
    val currentNowMa: Float = 0f,
    val currentAvgMa: Float = 0f,
    val powerWatts: Float = 0f,
    val remainingCapacityMah: Float = 0f,
    val estimatedFullCapacityMah: Float = 4855f,
    val shizukuLiveConnected: Boolean = false,
    val deepData: DeepBatterySnapshot = DeepBatterySnapshot(),
    val modelResistanceMohm: Float = 0f,
    val measuredResistanceMohm: Float? = null,
    val nightAverageResistanceMohm: Float? = null,
    val etaLabel: String = "-",
    val detectedAccessory: DetectedAccessory? = null,
    val lastChargeSession: LastChargeSession = LastChargeSession()
)

data class BatteryLogEntry(
    val timestampMillis: Long,
    val triggerType: String,
    val shizukuSuccess: Boolean,
    val levelPercent: Int,
    val tempCelsius: Float,
    val voltageVolts: Float,
    val currentNowMa: Float,
    val healthAsocPercent: Int?,
    val healthBsohPercent: Float?,
    val cycleCount: Float?,
    val recordMaxTempC: Float?,
    val recordMaxCurrentMa: Float?,
    val fullWaitMinutes: Long?,
    val resistanceMohm: Float?
)

data class DailyUsageStat(
    val dateKey: String,
    val chargeSessions: Int,
    val totalDischargedPercent: Float,
    val avgTempCelsius: Float,
    val tempSamples: Int,
    val peakTempCelsius: Float
)

data class ChargeBucketStats(
    val bucketIndex: Int,
    val emaWatts: Float,
    val emaPercentPerMin: Float,
    val sampleCount: Int,
    val emaTempCelsius: Float = 0f
)

data class ChargeLearnerProfile(
    val totalSessionsLearned: Int = 0,
    val buckets: List<ChargeBucketStats> = emptyList()
)

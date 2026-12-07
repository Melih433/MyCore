package com.melih.mycore.data

import org.json.JSONObject

data class BatteryDeepData(
    val shizukuLiveConnected: Boolean = false,
    val healthAsocPercent: Float? = null,
    val healthBsohPercent: Float? = null,
    val cycleCount: Int? = null,
    val designCapacityMah: Float? = null,
    val learnedCapacityMah: Float? = null,
    val currentCapacityMah: Float? = null,
    val recordMaxTempC: Float? = null,
    val recordMinTempC: Float? = null,
    val recordMaxCurrentMa: Float? = null,
    val recordMaxVoltageV: Float? = null,
    val fullWaitRawMinutes: Int? = null,
    val maxChargingCurrentMa: Float? = null,
    val maxChargingVoltageV: Float? = null,
    val chargeProtocol: String? = null,
    val rawSummary: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("shizukuLiveConnected", shizukuLiveConnected)
        put("healthAsocPercent", healthAsocPercent.toJsonNumber())
        put("healthBsohPercent", healthBsohPercent.toJsonNumber())
        put("cycleCount", cycleCount ?: JSONObject.NULL)
        put("designCapacityMah", designCapacityMah.toJsonNumber())
        put("learnedCapacityMah", learnedCapacityMah.toJsonNumber())
        put("currentCapacityMah", currentCapacityMah.toJsonNumber())
        put("recordMaxTempC", recordMaxTempC.toJsonNumber())
        put("recordMinTempC", recordMinTempC.toJsonNumber())
        put("recordMaxCurrentMa", recordMaxCurrentMa.toJsonNumber())
        put("recordMaxVoltageV", recordMaxVoltageV.toJsonNumber())
        put("fullWaitRawMinutes", fullWaitRawMinutes ?: JSONObject.NULL)
        put("maxChargingCurrentMa", maxChargingCurrentMa.toJsonNumber())
        put("maxChargingVoltageV", maxChargingVoltageV.toJsonNumber())
        put("chargeProtocol", chargeProtocol ?: JSONObject.NULL)
        put("rawSummary", rawSummary)
    }

    companion object {
        fun fromJson(obj: JSONObject?): BatteryDeepData {
            if (obj == null) return BatteryDeepData()
            return BatteryDeepData(
                shizukuLiveConnected = obj.optBoolean("shizukuLiveConnected", false),
                healthAsocPercent = obj.optFiniteFloatOrNull("healthAsocPercent")?.coerceIn(0f, 120f),
                healthBsohPercent = obj.optFiniteFloatOrNull("healthBsohPercent")?.coerceIn(0f, 120f),
                cycleCount = obj.optIntOrNull("cycleCount")?.coerceAtLeast(0),
                designCapacityMah = obj.optFiniteFloatOrNull("designCapacityMah")?.coerceAtLeast(0f),
                learnedCapacityMah = obj.optFiniteFloatOrNull("learnedCapacityMah")?.coerceAtLeast(0f),
                currentCapacityMah = obj.optFiniteFloatOrNull("currentCapacityMah")?.coerceAtLeast(0f),
                recordMaxTempC = obj.optFiniteFloatOrNull("recordMaxTempC")?.coerceIn(-40f, 120f),
                recordMinTempC = obj.optFiniteFloatOrNull("recordMinTempC")?.coerceIn(-40f, 120f),
                recordMaxCurrentMa = obj.optFiniteFloatOrNull("recordMaxCurrentMa")?.coerceIn(-50_000f, 50_000f),
                recordMaxVoltageV = obj.optFiniteFloatOrNull("recordMaxVoltageV")?.coerceIn(0f, 30f),
                fullWaitRawMinutes = obj.optIntOrNull("fullWaitRawMinutes")?.coerceAtLeast(0),
                maxChargingCurrentMa = obj.optFiniteFloatOrNull("maxChargingCurrentMa")?.coerceIn(0f, 50_000f),
                maxChargingVoltageV = obj.optFiniteFloatOrNull("maxChargingVoltageV")?.coerceIn(0f, 30f),
                chargeProtocol = obj.optStringOrNull("chargeProtocol"),
                rawSummary = obj.optString("rawSummary", "")
            )
        }
    }
}

data class ChargeSessionRecord(
    val active: Boolean = false,
    val startTimeMillis: Long = 0L,
    val endTimeMillis: Long? = null,
    val startLevelPercent: Int = 0,
    val endLevelPercent: Int? = null,
    val peakCurrentMa: Float = 0f,
    val peakVoltageV: Float = 0f,
    val peakPowerW: Float = 0f,
    val adapterMaxMa: Float? = null,
    val adapterMaxV: Float? = null,
    val protocolLabel: String = "Bilinmiyor",
    val sampleCount: Int = 0
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("active", active)
        put("startTimeMillis", startTimeMillis.coerceAtLeast(0L))
        put("endTimeMillis", endTimeMillis ?: JSONObject.NULL)
        put("startLevelPercent", startLevelPercent.coerceIn(0, 100))
        put("endLevelPercent", endLevelPercent?.coerceIn(0, 100) ?: JSONObject.NULL)
        put("peakCurrentMa", peakCurrentMa.sanitizeOrZero().coerceAtLeast(0f).toJsonNumber())
        put("peakVoltageV", peakVoltageV.sanitizeOrZero().coerceAtLeast(0f).toJsonNumber())
        put("peakPowerW", peakPowerW.sanitizeOrZero().coerceAtLeast(0f).toJsonNumber())
        put("adapterMaxMa", adapterMaxMa.toJsonNumber())
        put("adapterMaxV", adapterMaxV.toJsonNumber())
        put("protocolLabel", protocolLabel.ifBlank { "Bilinmiyor" })
        put("sampleCount", sampleCount.coerceAtLeast(0))
    }

    companion object {
        fun fromJson(obj: JSONObject?): ChargeSessionRecord {
            if (obj == null) return ChargeSessionRecord()
            return ChargeSessionRecord(
                active = obj.optBoolean("active", false),
                startTimeMillis = obj.optLong("startTimeMillis", 0L).coerceAtLeast(0L),
                endTimeMillis = obj.optLongOrNull("endTimeMillis")?.coerceAtLeast(0L),
                startLevelPercent = obj.optInt("startLevelPercent", 0).coerceIn(0, 100),
                endLevelPercent = obj.optIntOrNull("endLevelPercent")?.coerceIn(0, 100),
                peakCurrentMa = (obj.optFiniteFloatOrNull("peakCurrentMa") ?: 0f).coerceAtLeast(0f),
                peakVoltageV = (obj.optFiniteFloatOrNull("peakVoltageV") ?: 0f).coerceAtLeast(0f),
                peakPowerW = (obj.optFiniteFloatOrNull("peakPowerW") ?: 0f).coerceAtLeast(0f),
                adapterMaxMa = obj.optFiniteFloatOrNull("adapterMaxMa")?.coerceAtLeast(0f),
                adapterMaxV = obj.optFiniteFloatOrNull("adapterMaxV")?.coerceAtLeast(0f),
                protocolLabel = obj.optString("protocolLabel", "Bilinmiyor").ifBlank { "Bilinmiyor" },
                sampleCount = obj.optInt("sampleCount", 0).coerceAtLeast(0)
            )
        }
    }
}

data class NightResistanceConfig(
    val enabled: Boolean = false,
    val startHour: Int = 1,
    val startMinute: Int = 0,
    val endHour: Int = 6,
    val endMinute: Int = 0,
    val intervalMinutes: Int = 30
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("enabled", enabled)
        put("startHour", startHour.coerceIn(0, 23))
        put("startMinute", startMinute.coerceIn(0, 59))
        put("endHour", endHour.coerceIn(0, 23))
        put("endMinute", endMinute.coerceIn(0, 59))
        put("intervalMinutes", intervalMinutes.coerceIn(15, 180))
    }

    companion object {
        fun fromJson(obj: JSONObject?): NightResistanceConfig {
            if (obj == null) return NightResistanceConfig()
            return NightResistanceConfig(
                enabled = obj.optBoolean("enabled", false),
                startHour = obj.optInt("startHour", 1).coerceIn(0, 23),
                startMinute = obj.optInt("startMinute", 0).coerceIn(0, 59),
                endHour = obj.optInt("endHour", 6).coerceIn(0, 23),
                endMinute = obj.optInt("endMinute", 0).coerceIn(0, 59),
                intervalMinutes = obj.optInt("intervalMinutes", 30).coerceIn(15, 180)
            )
        }
    }
}

data class LivePollConfig(
    val enabled: Boolean = true,
    val value: Int = 5,
    val isSeconds: Boolean = true
) {
    fun toMillis(): Long {
        val safeValue = value.coerceIn(1, 120).toLong()
        return if (isSeconds) safeValue * 1_000L else safeValue * 60_000L
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("enabled", enabled)
        put("value", value.coerceIn(1, 120))
        put("isSeconds", isSeconds)
    }

    companion object {
        fun fromJson(obj: JSONObject?): LivePollConfig {
            if (obj == null) return LivePollConfig()
            return LivePollConfig(
                enabled = obj.optBoolean("enabled", true),
                value = obj.optInt("value", 5).coerceIn(1, 120),
                isSeconds = obj.optBoolean("isSeconds", true)
            )
        }
    }
}

data class BatteryLogEntry(
    val timestampMillis: Long,
    val triggerType: String,
    val shizukuSuccess: Boolean,
    val levelPercent: Int,
    val tempCelsius: Float,
    val voltageVolts: Float,
    val currentNowMa: Float,
    val healthAsocPercent: Float?,
    val healthBsohPercent: Float?,
    val cycleCount: Int?,
    val recordMaxTempC: Float?,
    val recordMaxCurrentMa: Float?,
    val fullWaitMinutes: Int?,
    val resistanceMohm: Float? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("timestampMillis", timestampMillis.coerceAtLeast(0L))
        put("triggerType", triggerType.ifBlank { "Otomatik" })
        put("shizukuSuccess", shizukuSuccess)
        put("levelPercent", levelPercent.coerceIn(0, 100))
        put("tempCelsius", tempCelsius.sanitizeOrZero().toJsonNumber())
        put("voltageVolts", voltageVolts.sanitizeOrZero().toJsonNumber())
        put("currentNowMa", currentNowMa.sanitizeOrZero().toJsonNumber())
        put("healthAsocPercent", healthAsocPercent.toJsonNumber())
        put("healthBsohPercent", healthBsohPercent.toJsonNumber())
        put("cycleCount", cycleCount?.coerceAtLeast(0) ?: JSONObject.NULL)
        put("recordMaxTempC", recordMaxTempC.toJsonNumber())
        put("recordMaxCurrentMa", recordMaxCurrentMa.toJsonNumber())
        put("fullWaitMinutes", fullWaitMinutes?.coerceAtLeast(0) ?: JSONObject.NULL)
        put("resistanceMohm", resistanceMohm.toJsonNumber())
    }

    companion object {
        fun fromJson(obj: JSONObject?): BatteryLogEntry? {
            if (obj == null) return null
            val ts = obj.optLong("timestampMillis", -1L)
            if (ts <= 0L) return null
            return BatteryLogEntry(
                timestampMillis = ts,
                triggerType = obj.optString("triggerType", "Otomatik").ifBlank { "Otomatik" },
                shizukuSuccess = obj.optBoolean("shizukuSuccess", false),
                levelPercent = obj.optInt("levelPercent", 0).coerceIn(0, 100),
                tempCelsius = (obj.optFiniteFloatOrNull("tempCelsius") ?: 0f).coerceIn(-40f, 120f),
                voltageVolts = (obj.optFiniteFloatOrNull("voltageVolts") ?: 0f).coerceIn(0f, 30f),
                currentNowMa = (obj.optFiniteFloatOrNull("currentNowMa") ?: 0f).coerceIn(-50_000f, 50_000f),
                healthAsocPercent = obj.optFiniteFloatOrNull("healthAsocPercent")?.coerceIn(0f, 120f),
                healthBsohPercent = obj.optFiniteFloatOrNull("healthBsohPercent")?.coerceIn(0f, 120f),
                cycleCount = obj.optIntOrNull("cycleCount")?.coerceAtLeast(0),
                recordMaxTempC = obj.optFiniteFloatOrNull("recordMaxTempC")?.coerceIn(-40f, 120f),
                recordMaxCurrentMa = obj.optFiniteFloatOrNull("recordMaxCurrentMa")?.coerceIn(-50_000f, 50_000f),
                fullWaitMinutes = obj.optIntOrNull("fullWaitMinutes")?.coerceAtLeast(0),
                resistanceMohm = obj.optFiniteFloatOrNull("resistanceMohm")?.coerceIn(1f, 2_500f)
            )
        }
    }
}

data class BatteryRepositoryInputs(
    val forceMicro: Boolean,
    val fullWaitInSeconds: Boolean,
    val savedDeepData: BatteryDeepData,
    val lastChargeSession: ChargeSessionRecord,
    val peak100Mah: Float?,
    val peak100TimestampMillis: Long?,
    val nightAverageResistanceMohm: Float?,
    val nightSampleCount: Int
)

data class BatterySnapshot(
    val timestampMillis: Long,
    val sourceLabel: String,
    val shizukuLiveConnected: Boolean,
    val levelPercent: Int,
    val tempCelsius: Float,
    val voltageVolts: Float,
    val currentNowMa: Float,
    val powerWatts: Float,
    val isCharging: Boolean,
    val isPlugged: Boolean,
    val statusText: String,
    val plugTypeText: String,
    val chargeProtocolDisplay: String,
    val fullWaitFormatted: String,
    val deepData: BatteryDeepData,
    val lastChargeSession: ChargeSessionRecord,
    val peak100Mah: Float?,
    val peak100TimestampMillis: Long?,
    val measuredResistanceMohm: Float?,
    val modelResistanceMohm: Float?,
    val nightAverageResistanceMohm: Float?,
    val nightSampleCount: Int
)

internal fun Float?.sanitizeOrZero(): Float =
    if (this == null || !this.isFinite()) 0f else this

internal fun Float?.toJsonNumber(): Any {
    if (this == null || !this.isFinite()) return JSONObject.NULL
    return this.toDouble()
}

internal fun JSONObject.optFiniteFloatOrNull(key: String): Float? {
    if (!has(key) || isNull(key)) return null
    val v = optDouble(key, Double.NaN)
    if (!v.isFinite()) return null
    val f = v.toFloat()
    return if (f.isFinite()) f else null
}

internal fun JSONObject.optIntOrNull(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    return optInt(key)
}

internal fun JSONObject.optLongOrNull(key: String): Long? {
    if (!has(key) || isNull(key)) return null
    return optLong(key)
}

internal fun JSONObject.optStringOrNull(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val s = optString(key, "").trim()
    return s.ifEmpty { null }
}

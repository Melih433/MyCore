package com.melih.mycore.data

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

object BatteryRepository {

    private val floatRegexCache = ConcurrentHashMap<String, Regex>()
    private val intRegexCache = ConcurrentHashMap<String, Regex>()

    fun collectSnapshot(
        context: Context,
        liveDump: String?,
        inputs: BatteryRepositoryInputs,
        sourceLabel: String = "Canlı",
        onNewPeak100Detected: ((Float, Long) -> Unit)? = null
    ): BatterySnapshot {
        val now = System.currentTimeMillis()
        val appContext = context.applicationContext
        val bm = appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager

        val stickyIntent = try {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Exception) {
            null
        }

        val rawLevel = stickyIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = stickyIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val levelPercent = if (rawLevel >= 0 && scale > 0) {
            ((rawLevel * 100f) / scale.toFloat()).toInt().coerceIn(0, 100)
        } else {
            (bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0).coerceIn(0, 100)
        }

        val tempTenths = stickyIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            ?: Int.MIN_VALUE
        val tempCelsius = if (tempTenths != Int.MIN_VALUE) {
            (tempTenths / 10f).coerceIn(-40f, 120f)
        } else {
            0f
        }

        val voltageMv = stickyIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val voltageVolts = when {
            voltageMv > 100 -> (voltageMv / 1000f).coerceIn(0f, 30f)
            voltageMv > 0 -> voltageMv.toFloat().coerceIn(0f, 30f)
            else -> 0f
        }

        val rawCurrentProp = try {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
        } catch (_: Exception) {
            Int.MIN_VALUE
        }
        val currentNowMa = normalizeCurrentToMa(rawCurrentProp, inputs.forceMicro).coerceIn(-50_000f, 50_000f)

        val statusCode = stickyIntent?.getIntExtra(
            BatteryManager.EXTRA_STATUS,
            BatteryManager.BATTERY_STATUS_UNKNOWN
        ) ?: BatteryManager.BATTERY_STATUS_UNKNOWN

        val pluggedCode = stickyIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val isPlugged = pluggedCode != 0
        val isCharging = statusCode == BatteryManager.BATTERY_STATUS_CHARGING ||
            statusCode == BatteryManager.BATTERY_STATUS_FULL ||
            (isPlugged && currentNowMa > 25f)

        val powerWatts = if (voltageVolts > 0f) {
            ((voltageVolts * currentNowMa) / 1000f).coerceIn(-250f, 250f)
        } else {
            0f
        }

        val parsedDeep = parseDump(liveDump, inputs.savedDeepData)
        val shizukuLive = !liveDump.isNullOrBlank() || parsedDeep.shizukuLiveConnected
        val mergedDeep = parsedDeep.copy(shizukuLiveConnected = shizukuLive)

        val statusText = when (statusCode) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Şarj oluyor"
            BatteryManager.BATTERY_STATUS_FULL -> "Tam dolu"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Deşarjda"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> if (isPlugged) "Şarj beklemede" else "Şarj olmuyor"
            else -> if (isCharging) "Şarj oluyor" else "Deşarjda"
        }

        val plugTypeText = when (pluggedCode) {
            BatteryManager.BATTERY_PLUGGED_AC -> "Şarj adaptörü (AC)"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB bağlantısı"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Kablosuz şarj"
            else -> if (isPlugged) "Güç bağlı" else "Güç bağlı değil"
        }

        val protocolDisplay = mergedDeep.chargeProtocol?.takeIf { it.isNotBlank() }
            ?: when {
                !isPlugged && !isCharging -> "Bağlı değil"
                abs(powerWatts) >= 20f -> "Hızlı Şarj (${String.format(Locale.US, "%.1f", abs(powerWatts))} W)"
                pluggedCode == BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Kablosuz"
                pluggedCode == BatteryManager.BATTERY_PLUGGED_USB -> "USB Standart"
                else -> "Standart Adaptör"
            }

        val fullWaitFormatted = formatFullWait(
            rawMinutes = mergedDeep.fullWaitRawMinutes,
            inSeconds = inputs.fullWaitInSeconds
        )

        var resolvedPeak100 = inputs.peak100Mah
        var resolvedPeak100Ts = inputs.peak100TimestampMillis
        if (levelPercent == 100 && isCharging) {
            val candidateMah = mergedDeep.currentCapacityMah
                ?: mergedDeep.learnedCapacityMah
                ?: mergedDeep.designCapacityMah
            if (candidateMah != null && candidateMah.isFinite() && candidateMah > 500f &&
                (resolvedPeak100 == null || candidateMah >= resolvedPeak100)
            ) {
                resolvedPeak100 = candidateMah
                resolvedPeak100Ts = now
                onNewPeak100Detected?.invoke(candidateMah, now)
            }
        }

        val measuredResistance = estimateMeasuredResistanceMohm(
            voltageVolts = voltageVolts,
            currentNowMa = currentNowMa,
            session = inputs.lastChargeSession
        )
        val modelResistance = estimateModelResistanceMohm(
            cycleCount = mergedDeep.cycleCount,
            tempCelsius = tempCelsius,
            healthAsoc = mergedDeep.healthAsocPercent
        )

        return BatterySnapshot(
            timestampMillis = now,
            sourceLabel = sourceLabel,
            shizukuLiveConnected = shizukuLive,
            levelPercent = levelPercent,
            tempCelsius = tempCelsius,
            voltageVolts = voltageVolts,
            currentNowMa = currentNowMa,
            powerWatts = powerWatts,
            isCharging = isCharging,
            isPlugged = isPlugged,
            statusText = statusText,
            plugTypeText = plugTypeText,
            chargeProtocolDisplay = protocolDisplay,
            fullWaitFormatted = fullWaitFormatted,
            deepData = mergedDeep,
            lastChargeSession = inputs.lastChargeSession,
            peak100Mah = resolvedPeak100,
            peak100TimestampMillis = resolvedPeak100Ts,
            measuredResistanceMohm = measuredResistance,
            modelResistanceMohm = modelResistance,
            nightAverageResistanceMohm = inputs.nightAverageResistanceMohm,
            nightSampleCount = inputs.nightSampleCount
        )
    }

    private fun normalizeCurrentToMa(rawValue: Int, forceMicro: Boolean): Float {
        if (rawValue == Int.MIN_VALUE || rawValue == 0) return 0f
        val f = rawValue.toFloat()
        if (!f.isFinite()) return 0f
        return when {
            forceMicro -> f / 1000f
            abs(f) > 15_000f -> f / 1000f
            else -> f
        }
    }

    private fun parseDump(dump: String?, fallback: BatteryDeepData): BatteryDeepData {
        if (dump.isNullOrBlank()) return fallback.copy(shizukuLiveConnected = false)

        val asoc = extractFloat(dump, listOf("asoc", "health_asoc", "mSavedAsoc"))?.coerceIn(0f, 120f)
            ?: fallback.healthAsocPercent
        val bsoh = extractFloat(dump, listOf("bsoh", "health_bsoh", "mSavedBsoh"))?.coerceIn(0f, 120f)
            ?: fallback.healthBsohPercent
        val cycles = extractInt(dump, listOf("cycle_count", "mCycleCount", "cycles"))?.coerceAtLeast(0)
            ?: fallback.cycleCount
        val designMah = extractCapacityMah(dump, listOf("charge_full_design", "design_capacity", "mDesignCapacity"))
            ?: fallback.designCapacityMah
        val learnedMah = extractCapacityMah(dump, listOf("learned_capacity", "mLearnedCapacity"))
            ?: fallback.learnedCapacityMah
        val currentMah = extractCapacityMah(dump, listOf("charge_full", "mCurrentCapacity", "current_capacity"))
            ?: fallback.currentCapacityMah
        val maxTemp = extractTempC(dump, listOf("max_temp", "record_max_temp", "temp_max"))
            ?: fallback.recordMaxTempC
        val minTemp = extractTempC(dump, listOf("min_temp", "record_min_temp", "temp_min"))
            ?: fallback.recordMinTempC
        val maxCurrent = extractCapacityMah(dump, listOf("max_current", "record_max_current"))
            ?: fallback.recordMaxCurrentMa
        val maxVoltage = extractVoltageV(dump, listOf("max_voltage", "record_max_voltage"))
            ?: fallback.recordMaxVoltageV
        val fullWait = extractInt(dump, listOf("full_wait", "full_charge_time", "time_to_full"))?.coerceAtLeast(0)
            ?: fallback.fullWaitRawMinutes
        val adapterMaxMa = extractCapacityMah(dump, listOf("input_current_limit", "max_charge_current", "fcc"))
            ?: fallback.maxChargingCurrentMa
        val adapterMaxV = extractVoltageV(dump, listOf("input_voltage_limit", "max_charge_voltage"))
            ?: fallback.maxChargingVoltageV
        val protocol = extractProtocol(dump) ?: fallback.chargeProtocol

        val summaryLines = dump.lineSequence()
            .map { it.trim() }
            .filter { line ->
                val l = line.lowercase(Locale.US)
                l.contains("asoc") || l.contains("bsoh") || l.contains("cycle") ||
                    l.contains("charge_full") || l.contains("temp") || l.contains("current")
            }
            .take(12)
            .joinToString("\n")

        return BatteryDeepData(
            shizukuLiveConnected = true,
            healthAsocPercent = asoc,
            healthBsohPercent = bsoh,
            cycleCount = cycles,
            designCapacityMah = designMah,
            learnedCapacityMah = learnedMah,
            currentCapacityMah = currentMah,
            recordMaxTempC = maxTemp,
            recordMinTempC = minTemp,
            recordMaxCurrentMa = maxCurrent,
            recordMaxVoltageV = maxVoltage,
            fullWaitRawMinutes = fullWait,
            maxChargingCurrentMa = adapterMaxMa,
            maxChargingVoltageV = adapterMaxV,
            chargeProtocol = protocol,
            rawSummary = summaryLines.ifBlank { fallback.rawSummary }
        )
    }

    private fun getCachedFloatRegex(key: String): Regex =
        floatRegexCache.computeIfAbsent(key) {
            Regex("""(?i)\b${Regex.escape(key)}\b\s*[:=]\s*(-?\d+(?:\.\d+)?)""")
        }

    private fun getCachedIntRegex(key: String): Regex =
        intRegexCache.computeIfAbsent(key) {
            Regex("""(?i)\b${Regex.escape(key)}\b\s*[:=]\s*(-?\d+)""")
        }

    private fun extractFloat(text: String, keys: List<String>): Float? {
        for (key in keys) {
            val match = getCachedFloatRegex(key).find(text)
            if (match != null) {
                val parsed = match.groupValues[1].toFloatOrNull()
                if (parsed != null && parsed.isFinite()) return parsed
            }
        }
        return null
    }

    private fun extractInt(text: String, keys: List<String>): Int? {
        for (key in keys) {
            val match = getCachedIntRegex(key).find(text)
            if (match != null) {
                match.groupValues[1].toIntOrNull()?.let { return it }
            }
        }
        return null
    }

    private fun extractCapacityMah(text: String, keys: List<String>): Float? {
        val raw = extractFloat(text, keys) ?: return null
        val normalized = if (abs(raw) > 25_000f) raw / 1000f else raw
        return normalized.coerceIn(-50_000f, 50_000f)
    }

    private fun extractTempC(text: String, keys: List<String>): Float? {
        val raw = extractFloat(text, keys) ?: return null
        val normalized = if (abs(raw) > 150f) raw / 10f else raw
        return normalized.coerceIn(-40f, 120f)
    }

    private fun extractVoltageV(text: String, keys: List<String>): Float? {
        val raw = extractFloat(text, keys) ?: return null
        val normalized = if (abs(raw) > 100f) raw / 1000f else raw
        return normalized.coerceIn(0f, 30f)
    }

    private fun extractProtocol(text: String): String? {
        val upper = text.uppercase(Locale.US)
        return when {
            upper.contains("PPS") -> "USB PD PPS"
            upper.contains("PD") -> "USB Power Delivery"
            upper.contains("AFC") -> "Samsung AFC"
            upper.contains("QC") -> "Quick Charge"
            upper.contains("SUPERVOOC") -> "SuperVOOC"
            else -> null
        }
    }

    private fun formatFullWait(rawMinutes: Int?, inSeconds: Boolean): String {
        if (rawMinutes == null || rawMinutes <= 0) return "—"
        if (inSeconds) {
            val totalSec = rawMinutes.toLong() * 60L
            val m = totalSec / 60L
            val s = totalSec % 60L
            return "${m}dk ${s}sn"
        }
        val h = rawMinutes / 60
        val m = rawMinutes % 60
        return if (h > 0) "${h}sa ${m}dk" else "${m}dk"
    }

    private fun estimateMeasuredResistanceMohm(
        voltageVolts: Float,
        currentNowMa: Float,
        session: ChargeSessionRecord
    ): Float? {
        val iDiffMa = abs(abs(currentNowMa) - session.peakCurrentMa)
        if (iDiffMa < 150f || session.peakVoltageV <= 0f || voltageVolts <= 0f) return null
        val vDiffV = abs(session.peakVoltageV - voltageVolts)
        val rMohm = (vDiffV * 1000f) / (iDiffMa / 1000f)
        return if (rMohm.isFinite() && rMohm in 15f..950f) rMohm else null
    }

    private fun estimateModelResistanceMohm(
        cycleCount: Int?,
        tempCelsius: Float,
        healthAsoc: Float?
    ): Float? {
        if (cycleCount == null && healthAsoc == null) return null
        val cycles = (cycleCount ?: 120).coerceAtLeast(0)
        val wearFactor = (cycles / 500f) * 42f
        val healthPenalty = healthAsoc?.let { ((100f - it).coerceAtLeast(0f)) * 1.4f } ?: 0f
        val tempAdjustment = if (tempCelsius > 0f) ((25f - tempCelsius) * 0.45f).coerceIn(-12f, 25f) else 0f
        val model = (78f + wearFactor + healthPenalty + tempAdjustment).coerceIn(45f, 450f)
        return if (model.isFinite()) model else null
    }
}

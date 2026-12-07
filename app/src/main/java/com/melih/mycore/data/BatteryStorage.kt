package com.melih.mycore.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BatteryStorage {
    private const val PREFS_NAME = "mycore_battery_prefs_v1"

    private const val KEY_FORCE_MICRO = "force_micro"
    private const val KEY_FULL_WAIT_SECONDS = "full_wait_in_seconds"
    private const val KEY_LIVE_CONFIG = "live_config_json"
    private const val KEY_DEEP_DATA = "deep_data_json"
    private const val KEY_CHARGE_SESSION = "charge_session_json"
    private const val KEY_PEAK_100_MAH = "peak_100_mah"
    private const val KEY_PEAK_100_TS = "peak_100_ts"
    private const val KEY_NIGHT_RES_CONFIG = "night_res_config_json"
    private const val KEY_NIGHT_RES_SAMPLES = "night_res_samples_json"
    private const val KEY_LOG_ENTRIES = "log_entries_json"

    private const val KEY_THERMAL_GUARD_ENABLED = "thermal_guard_enabled"
    private const val KEY_THERMAL_THRESHOLD_C = "thermal_threshold_c"
    private const val KEY_THERMAL_COOLDOWN_MIN = "thermal_cooldown_min"
    private const val KEY_AUTO_LOG_ENABLED = "auto_log_enabled"
    private const val KEY_AUTO_LOG_INTERVAL_MIN = "auto_log_interval_min"

    private const val MAX_LOG_ENTRIES = 500
    private const val MAX_NIGHT_SAMPLES = 120

    private val stateLock = Any()

    @Volatile
    private var cachedDeepData: BatteryDeepData? = null

    @Volatile
    private var cachedSession: ChargeSessionRecord? = null

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getForceMicro(context: Context): Boolean =
        prefs(context).getBoolean(KEY_FORCE_MICRO, false)

    fun saveForceMicro(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_FORCE_MICRO, enabled).apply()
    }

    fun getFullWaitInSeconds(context: Context): Boolean =
        prefs(context).getBoolean(KEY_FULL_WAIT_SECONDS, false)

    fun saveFullWaitInSeconds(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_FULL_WAIT_SECONDS, enabled).apply()
    }

    fun getLiveConfig(context: Context): LivePollConfig {
        val raw = prefs(context).getString(KEY_LIVE_CONFIG, null) ?: return LivePollConfig()
        return try {
            LivePollConfig.fromJson(JSONObject(raw))
        } catch (_: Exception) {
            LivePollConfig()
        }
    }

    fun saveLiveConfig(context: Context, config: LivePollConfig) {
        prefs(context).edit().putString(KEY_LIVE_CONFIG, config.toJson().toString()).apply()
    }

    fun getDeepSnapshot(context: Context): BatteryDeepData {
        cachedDeepData?.let { return it }
        synchronized(stateLock) {
            cachedDeepData?.let { return it }
            val raw = prefs(context).getString(KEY_DEEP_DATA, null)
            val parsed = if (raw.isNullOrBlank()) {
                BatteryDeepData()
            } else {
                try {
                    BatteryDeepData.fromJson(JSONObject(raw))
                } catch (_: Exception) {
                    BatteryDeepData()
                }
            }
            cachedDeepData = parsed
            return parsed
        }
    }

    fun saveDeepSnapshot(context: Context, data: BatteryDeepData) {
        synchronized(stateLock) {
            val existing = getDeepSnapshot(context)
            val merged = data.copy(
                healthAsocPercent = data.healthAsocPercent ?: existing.healthAsocPercent,
                healthBsohPercent = data.healthBsohPercent ?: existing.healthBsohPercent,
                cycleCount = data.cycleCount ?: existing.cycleCount,
                designCapacityMah = data.designCapacityMah ?: existing.designCapacityMah,
                learnedCapacityMah = data.learnedCapacityMah ?: existing.learnedCapacityMah,
                currentCapacityMah = data.currentCapacityMah ?: existing.currentCapacityMah,
                recordMaxTempC = maxFloatOrNull(data.recordMaxTempC, existing.recordMaxTempC),
                recordMinTempC = minFloatOrNull(data.recordMinTempC, existing.recordMinTempC),
                recordMaxCurrentMa = maxFloatOrNull(data.recordMaxCurrentMa, existing.recordMaxCurrentMa),
                recordMaxVoltageV = maxFloatOrNull(data.recordMaxVoltageV, existing.recordMaxVoltageV),
                fullWaitRawMinutes = data.fullWaitRawMinutes ?: existing.fullWaitRawMinutes,
                maxChargingCurrentMa = data.maxChargingCurrentMa ?: existing.maxChargingCurrentMa,
                maxChargingVoltageV = data.maxChargingVoltageV ?: existing.maxChargingVoltageV,
                chargeProtocol = data.chargeProtocol ?: existing.chargeProtocol,
                rawSummary = data.rawSummary.ifBlank { existing.rawSummary }
            )
            cachedDeepData = merged
            prefs(context).edit().putString(KEY_DEEP_DATA, merged.toJson().toString()).apply()
        }
    }

    fun getLastChargeSession(context: Context): ChargeSessionRecord {
        cachedSession?.let { return it }
        synchronized(stateLock) {
            cachedSession?.let { return it }
            val raw = prefs(context).getString(KEY_CHARGE_SESSION, null)
            val parsed = if (raw.isNullOrBlank()) {
                ChargeSessionRecord()
            } else {
                try {
                    ChargeSessionRecord.fromJson(JSONObject(raw))
                } catch (_: Exception) {
                    ChargeSessionRecord()
                }
            }
            cachedSession = parsed
            return parsed
        }
    }

    fun recordChargeSessionTick(
        context: Context,
        isPlugged: Boolean,
        isCharging: Boolean,
        currentMa: Float,
        voltageV: Float,
        powerW: Float,
        levelPercent: Int? = null,
        adapterMaxMa: Float? = null,
        adapterMaxV: Float? = null,
        protocolLabel: String? = null,
        isExactUnplugEvent: Boolean = false
    ): ChargeSessionRecord {
        synchronized(stateLock) {
            val now = System.currentTimeMillis()
            val currentSession = getLastChargeSession(context)
            val resolvedLevel = (levelPercent ?: currentSession.endLevelPercent ?: currentSession.startLevelPercent)
                .coerceIn(0, 100)
            val safeCurrentAbs = kotlin.math.abs(currentMa.sanitizeOrZero())
            val safeVoltage = voltageV.sanitizeOrZero().coerceAtLeast(0f)
            val safePowerAbs = kotlin.math.abs(powerW.sanitizeOrZero())
            val cleanProtocol = protocolLabel?.trim()?.takeIf { it.isNotEmpty() && it != "Bilinmiyor" }

            val updated = if (isExactUnplugEvent) {
                if (currentSession.active) {
                    currentSession.copy(
                        active = false,
                        endTimeMillis = now,
                        endLevelPercent = resolvedLevel,
                        peakCurrentMa = maxOf(currentSession.peakCurrentMa, safeCurrentAbs),
                        peakVoltageV = maxOf(currentSession.peakVoltageV, safeVoltage),
                        peakPowerW = maxOf(currentSession.peakPowerW, safePowerAbs),
                        adapterMaxMa = adapterMaxMa ?: currentSession.adapterMaxMa,
                        adapterMaxV = adapterMaxV ?: currentSession.adapterMaxV,
                        protocolLabel = cleanProtocol ?: currentSession.protocolLabel
                    )
                } else {
                    currentSession.copy(active = false, endTimeMillis = currentSession.endTimeMillis ?: now)
                }
            } else if (isPlugged || isCharging) {
                if (!currentSession.active) {
                    ChargeSessionRecord(
                        active = true,
                        startTimeMillis = now,
                        endTimeMillis = null,
                        startLevelPercent = resolvedLevel,
                        endLevelPercent = resolvedLevel,
                        peakCurrentMa = safeCurrentAbs,
                        peakVoltageV = safeVoltage,
                        peakPowerW = safePowerAbs,
                        adapterMaxMa = adapterMaxMa,
                        adapterMaxV = adapterMaxV,
                        protocolLabel = cleanProtocol ?: "AC / USB",
                        sampleCount = 1
                    )
                } else {
                    currentSession.copy(
                        active = true,
                        endTimeMillis = null,
                        endLevelPercent = resolvedLevel,
                        peakCurrentMa = maxOf(currentSession.peakCurrentMa, safeCurrentAbs),
                        peakVoltageV = maxOf(currentSession.peakVoltageV, safeVoltage),
                        peakPowerW = maxOf(currentSession.peakPowerW, safePowerAbs),
                        adapterMaxMa = adapterMaxMa ?: currentSession.adapterMaxMa,
                        adapterMaxV = adapterMaxV ?: currentSession.adapterMaxV,
                        protocolLabel = cleanProtocol ?: currentSession.protocolLabel,
                        sampleCount = currentSession.sampleCount + 1
                    )
                }
            } else {
                if (currentSession.active) {
                    currentSession.copy(
                        active = false,
                        endTimeMillis = now,
                        endLevelPercent = resolvedLevel
                    )
                } else {
                    currentSession
                }
            }

            cachedSession = updated
            prefs(context).edit().putString(KEY_CHARGE_SESSION, updated.toJson().toString()).apply()
            return updated
        }
    }

    fun getPeak100Mah(context: Context): Float? {
        val v = prefs(context).getFloat(KEY_PEAK_100_MAH, -1f)
        return if (v.isFinite() && v > 0f) v else null
    }

    fun getPeak100Timestamp(context: Context): Long? {
        val ts = prefs(context).getLong(KEY_PEAK_100_TS, 0L)
        return if (ts > 0L) ts else null
    }

    fun savePeak100Mah(context: Context, mah: Float, timestampMillis: Long = System.currentTimeMillis()) {
        if (!mah.isFinite() || mah <= 0f) return
        synchronized(stateLock) {
            val prev = getPeak100Mah(context)
            if (prev == null || mah >= prev) {
                prefs(context).edit()
                    .putFloat(KEY_PEAK_100_MAH, mah)
                    .putLong(KEY_PEAK_100_TS, timestampMillis.coerceAtLeast(0L))
                    .apply()
            }
        }
    }

    fun getNightResConfig(context: Context): NightResistanceConfig {
        val raw = prefs(context).getString(KEY_NIGHT_RES_CONFIG, null) ?: return NightResistanceConfig()
        return try {
            NightResistanceConfig.fromJson(JSONObject(raw))
        } catch (_: Exception) {
            NightResistanceConfig()
        }
    }

    fun saveNightResConfig(context: Context, config: NightResistanceConfig) {
        prefs(context).edit().putString(KEY_NIGHT_RES_CONFIG, config.toJson().toString()).apply()
    }

    fun appendNightResistanceSample(context: Context, mohm: Float) {
        if (!mohm.isFinite() || mohm !in 5f..1500f) return
        synchronized(stateLock) {
            val list = getNightResistanceSamples(context).toMutableList()
            list.add(mohm)
            while (list.size > MAX_NIGHT_SAMPLES) {
                list.removeAt(0)
            }
            val arr = JSONArray()
            list.forEach { arr.put(it.toDouble()) }
            prefs(context).edit().putString(KEY_NIGHT_RES_SAMPLES, arr.toString()).apply()
        }
    }

    fun getNightResistanceSamples(context: Context): List<Float> {
        val raw = prefs(context).getString(KEY_NIGHT_RES_SAMPLES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val d = arr.optDouble(i, Double.NaN)
                    if (d.isFinite()) {
                        val f = d.toFloat()
                        if (f.isFinite()) add(f)
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getNightResistanceSummary(context: Context): Pair<Float?, Int> {
        val samples = getNightResistanceSamples(context)
        if (samples.isEmpty()) return null to 0
        var sum = 0.0
        for (s in samples) {
            if (s.isFinite()) sum += s.toDouble()
        }
        val avg = (sum / samples.size).toFloat()
        return if (avg.isFinite()) avg to samples.size else null to 0
    }

    fun appendEntry(context: Context, entry: BatteryLogEntry) {
        synchronized(stateLock) {
            val entries = getEntries(context).toMutableList()
            entries.add(0, entry)
            while (entries.size > MAX_LOG_ENTRIES) {
                entries.removeAt(entries.lastIndex)
            }
            saveEntries(context, entries)
        }
    }

    fun getEntries(context: Context): List<BatteryLogEntry> {
        val raw = prefs(context).getString(KEY_LOG_ENTRIES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    BatteryLogEntry.fromJson(arr.optJSONObject(i))?.let { add(it) }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun clearEntries(context: Context) {
        synchronized(stateLock) {
            prefs(context).edit().remove(KEY_LOG_ENTRIES).apply()
        }
    }

    private fun saveEntries(context: Context, entries: List<BatteryLogEntry>) {
        val arr = JSONArray()
        entries.forEach { arr.put(it.toJson()) }
        prefs(context).edit().putString(KEY_LOG_ENTRIES, arr.toString()).apply()
    }

    fun isThermalGuardEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_THERMAL_GUARD_ENABLED, true)

    fun setThermalGuardEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_THERMAL_GUARD_ENABLED, enabled).apply()
    }

    fun getThermalThresholdCelsius(context: Context): Float {
        val v = prefs(context).getFloat(KEY_THERMAL_THRESHOLD_C, 40.0f)
        return if (v.isFinite()) v.coerceIn(30f, 55f) else 40.0f
    }

    fun setThermalThresholdCelsius(context: Context, tempC: Float) {
        val safe = if (tempC.isFinite()) tempC.coerceIn(30f, 55f) else 40.0f
        prefs(context).edit().putFloat(KEY_THERMAL_THRESHOLD_C, safe).apply()
    }

    fun getThermalCooldownMinutes(context: Context): Int =
        prefs(context).getInt(KEY_THERMAL_COOLDOWN_MIN, 15).coerceIn(1, 180)

    fun setThermalCooldownMinutes(context: Context, minutes: Int) {
        prefs(context).edit().putInt(KEY_THERMAL_COOLDOWN_MIN, minutes.coerceIn(1, 180)).apply()
    }

    fun isAutoLogEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_LOG_ENABLED, false)

    fun setAutoLogEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_LOG_ENABLED, enabled).apply()
    }

    fun getAutoLogIntervalMinutes(context: Context): Int =
        prefs(context).getInt(KEY_AUTO_LOG_INTERVAL_MIN, 30).coerceIn(15, 720)

    fun setAutoLogIntervalMinutes(context: Context, minutes: Int) {
        prefs(context).edit().putInt(KEY_AUTO_LOG_INTERVAL_MIN, minutes.coerceIn(15, 720)).apply()
    }

    fun buildRepositoryInputs(context: Context): BatteryRepositoryInputs {
        val (nightAvg, nightCount) = getNightResistanceSummary(context)
        return BatteryRepositoryInputs(
            forceMicro = getForceMicro(context),
            fullWaitInSeconds = getFullWaitInSeconds(context),
            savedDeepData = getDeepSnapshot(context),
            lastChargeSession = getLastChargeSession(context),
            peak100Mah = getPeak100Mah(context),
            peak100TimestampMillis = getPeak100Timestamp(context),
            nightAverageResistanceMohm = nightAvg,
            nightSampleCount = nightCount
        )
    }

    fun buildCsvExport(context: Context): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("timestamp,trigger,shizuku,level_pct,temp_c,voltage_v,current_ma,asoc_pct,bsoh_pct,cycles,max_temp_c,max_current_ma,full_wait_min,resistance_mohm")
        for (e in getEntries(context).asReversed()) {
            sb.appendLine(
                listOf(
                    fmt.format(Date(e.timestampMillis)),
                    e.triggerType.replace(',', ';'),
                    e.shizukuSuccess,
                    e.levelPercent,
                    e.tempCelsius,
                    e.voltageVolts,
                    e.currentNowMa,
                    e.healthAsocPercent ?: "",
                    e.healthBsohPercent ?: "",
                    e.cycleCount ?: "",
                    e.recordMaxTempC ?: "",
                    e.recordMaxCurrentMa ?: "",
                    e.fullWaitMinutes ?: "",
                    e.resistanceMohm ?: ""
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    fun buildFullBackupJson(context: Context): String {
        val root = JSONObject()
        root.put("version", 2)
        root.put("exportedAtMillis", System.currentTimeMillis())
        root.put("forceMicro", getForceMicro(context))
        root.put("fullWaitInSeconds", getFullWaitInSeconds(context))
        root.put("liveConfig", getLiveConfig(context).toJson())
        root.put("deepData", getDeepSnapshot(context).toJson())
        root.put("lastChargeSession", getLastChargeSession(context).toJson())
        root.put("peak100Mah", getPeak100Mah(context).toJsonNumber())
        root.put("peak100TimestampMillis", getPeak100Timestamp(context) ?: JSONObject.NULL)
        root.put("nightResConfig", getNightResConfig(context).toJson())
        val samplesArr = JSONArray()
        getNightResistanceSamples(context).forEach { if (it.isFinite()) samplesArr.put(it.toDouble()) }
        root.put("nightResSamples", samplesArr)
        root.put("thermalGuardEnabled", isThermalGuardEnabled(context))
        root.put("thermalThresholdC", getThermalThresholdCelsius(context).toDouble())
        root.put("thermalCooldownMin", getThermalCooldownMinutes(context))
        root.put("autoLogEnabled", isAutoLogEnabled(context))
        root.put("autoLogIntervalMin", getAutoLogIntervalMinutes(context))
        val logsArr = JSONArray()
        getEntries(context).forEach { logsArr.put(it.toJson()) }
        root.put("logs", logsArr)
        return root.toString(2)
    }

    fun restoreFullBackupJson(context: Context, jsonText: String): Boolean {
        if (jsonText.isBlank()) return false
        return try {
            val root = JSONObject(jsonText)
            if (!root.has("deepData") && !root.has("logs") && !root.has("liveConfig")) {
                return false
            }
            synchronized(stateLock) {
                val editor = prefs(context).edit()
                if (root.has("forceMicro")) editor.putBoolean(KEY_FORCE_MICRO, root.optBoolean("forceMicro", false))
                if (root.has("fullWaitInSeconds")) editor.putBoolean(KEY_FULL_WAIT_SECONDS, root.optBoolean("fullWaitInSeconds", false))
                root.optJSONObject("liveConfig")?.let {
                    editor.putString(KEY_LIVE_CONFIG, LivePollConfig.fromJson(it).toJson().toString())
                }
                root.optJSONObject("deepData")?.let {
                    val parsed = BatteryDeepData.fromJson(it)
                    cachedDeepData = parsed
                    editor.putString(KEY_DEEP_DATA, parsed.toJson().toString())
                }
                root.optJSONObject("lastChargeSession")?.let {
                    val parsedSession = ChargeSessionRecord.fromJson(it)
                    cachedSession = parsedSession
                    editor.putString(KEY_CHARGE_SESSION, parsedSession.toJson().toString())
                }
                root.optFiniteFloatOrNull("peak100Mah")?.let {
                    if (it > 0f) editor.putFloat(KEY_PEAK_100_MAH, it)
                }
                root.optLongOrNull("peak100TimestampMillis")?.let {
                    if (it > 0L) editor.putLong(KEY_PEAK_100_TS, it)
                }
                root.optJSONObject("nightResConfig")?.let {
                    editor.putString(KEY_NIGHT_RES_CONFIG, NightResistanceConfig.fromJson(it).toJson().toString())
                }
                root.optJSONArray("nightResSamples")?.let { arr ->
                    val clean = JSONArray()
                    for (i in 0 until arr.length()) {
                        val d = arr.optDouble(i, Double.NaN)
                        if (d.isFinite()) clean.put(d)
                    }
                    editor.putString(KEY_NIGHT_RES_SAMPLES, clean.toString())
                }
                if (root.has("thermalGuardEnabled")) {
                    editor.putBoolean(KEY_THERMAL_GUARD_ENABLED, root.optBoolean("thermalGuardEnabled", true))
                }
                root.optFiniteFloatOrNull("thermalThresholdC")?.let {
                    editor.putFloat(KEY_THERMAL_THRESHOLD_C, it.coerceIn(30f, 55f))
                }
                root.optIntOrNull("thermalCooldownMin")?.let {
                    editor.putInt(KEY_THERMAL_COOLDOWN_MIN, it.coerceIn(1, 180))
                }
                if (root.has("autoLogEnabled")) {
                    editor.putBoolean(KEY_AUTO_LOG_ENABLED, root.optBoolean("autoLogEnabled", false))
                }
                root.optIntOrNull("autoLogIntervalMin")?.let {
                    editor.putInt(KEY_AUTO_LOG_INTERVAL_MIN, it.coerceIn(15, 720))
                }
                root.optJSONArray("logs")?.let { arr ->
                    val cleanLogs = JSONArray()
                    for (i in 0 until arr.length()) {
                        BatteryLogEntry.fromJson(arr.optJSONObject(i))?.let { cleanLogs.put(it.toJson()) }
                    }
                    editor.putString(KEY_LOG_ENTRIES, cleanLogs.toString())
                }
                editor.apply()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun maxFloatOrNull(a: Float?, b: Float?): Float? {
        val sa = a?.takeIf { it.isFinite() }
        val sb = b?.takeIf { it.isFinite() }
        return when {
            sa != null && sb != null -> maxOf(sa, sb)
            else -> sa ?: sb
        }
    }

    private fun minFloatOrNull(a: Float?, b: Float?): Float? {
        val sa = a?.takeIf { it.isFinite() }
        val sb = b?.takeIf { it.isFinite() }
        return when {
            sa != null && sb != null -> minOf(sa, sb)
            else -> sa ?: sb
        }
    }
}

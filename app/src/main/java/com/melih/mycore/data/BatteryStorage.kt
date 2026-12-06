package com.melih.mycore.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.webkit.MimeTypeMap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object BatteryStorage {
    private const val PREFS_NAME = "s24_pil_bakimi_prefs_v1"

    private const val KEY_DEVICE_PROFILE = "selected_device_profile"
    private const val KEY_SETUP_COMPLETED = "setup_wizard_completed"
    private const val KEY_LAST_SEEN_WHATS_NEW = "last_seen_whats_new_version"

    private const val KEY_FORCE_MICRO = "force_micro"
    private const val KEY_FULL_WAIT_IN_SECONDS = "full_wait_in_seconds"
    private const val KEY_MANUAL_FIRST_USE = "manual_first_use_date"
    private const val KEY_NOMINAL_MAH = "nominal_mah"
    private const val KEY_PEAK_100_MAH = "peak_100_mah"
    private const val KEY_PEAK_100_TS = "peak_100_ts"

    private const val KEY_LIVE_ENABLED = "live_enabled"
    private const val KEY_LIVE_AMOUNT = "live_amount"
    private const val KEY_LIVE_UNIT = "live_unit"

    private const val KEY_BG_ENABLED = "bg_enabled"
    private const val KEY_BG_AMOUNT = "bg_amount"
    private const val KEY_BG_UNIT = "bg_unit"
    private const val KEY_LAST_AUTO_LOG = "last_auto_log_ms"
    private const val KEY_NEXT_AUTO_LOG = "next_auto_log_ms"

    private const val KEY_THERMAL_ENABLED = "thermal_enabled"
    private const val KEY_THERMAL_TEMP = "thermal_temp"
    private const val KEY_THERMAL_MIN = "thermal_min"

    private const val KEY_HIGH_CHARGE_ENABLED = "high_charge_wait_enabled"
    private const val KEY_HIGH_CHARGE_PCT = "high_charge_wait_pct"
    private const val KEY_HIGH_CHARGE_MIN = "high_charge_wait_min"

    private const val KEY_IDLE_DRAIN_ENABLED = "idle_drain_enabled"
    private const val KEY_IDLE_DRAIN_PCT_HR = "idle_drain_pct_hr"

    private const val KEY_ALERT_SUM_DATE = "daily_alert_sum_date"
    private const val KEY_ALERT_SUM_THERMAL = "daily_alert_sum_thermal"
    private const val KEY_ALERT_SUM_HIGH_CHARGE = "daily_alert_sum_high_charge"
    private const val KEY_ALERT_SUM_IDLE_DRAIN = "daily_alert_sum_idle_drain"

    private const val KEY_LAST_READ_REPORT_DATE = "last_read_report_date"
    private const val KEY_LAST_SEEN_NIGHT_RES_TS = "last_seen_night_res_ts"

    private const val KEY_NIGHT_RES_ENABLED = "night_res_enabled"
    private const val KEY_NIGHT_RES_START = "night_res_start"
    private const val KEY_NIGHT_RES_END = "night_res_end"

    private const val KEY_GUARD_SERVICE_ENABLED = "guard_service_enabled"

    private const val KEY_WIDGET_METRICS = "widget_metrics_csv"
    private const val KEY_WIDGET_SHOW_TIME = "widget_show_time"

    private const val KEY_NOW_BAR_MODE = "now_bar_mode"
    private const val KEY_NOW_BAR_METRICS = "now_bar_metrics_csv"
    private const val KEY_NOW_BAR_LOCK_ONLY = "now_bar_lock_only"

    private const val KEY_LABS_POPUP = "labs_charger_popup"
    private const val KEY_LABS_25W = "labs_wired_25w_model"
    private const val KEY_LABS_45W = "labs_wired_45w_model"
    private const val KEY_LABS_WIRELESS = "labs_wireless_15w_model"
    private const val KEY_LABS_LOCK_SEC = "labs_popup_lock_sec"
    private const val KEY_LABS_HOME_SEC = "labs_popup_home_sec"
    private const val KEY_LABS_INAPP_SEC = "labs_popup_inapp_sec"
    private const val KEY_LABS_USE_DEVICE_MEDIA = "labs_use_device_media"

    private const val KEY_CS_ACTIVE_PLUGGED = "cs_active_plugged"
    private const val KEY_CS_ACTIVE_START = "cs_active_start_ms"
    private const val KEY_CS_ACTIVE_SUM_MA = "cs_active_sum_ma"
    private const val KEY_CS_ACTIVE_SUM_V = "cs_active_sum_v"
    private const val KEY_CS_ACTIVE_SUM_W = "cs_active_sum_w"
    private const val KEY_CS_ACTIVE_COUNT = "cs_active_count"
    private const val KEY_CS_ACTIVE_MAX_MA = "cs_active_max_ma"
    private const val KEY_CS_ACTIVE_MAX_V = "cs_active_max_v"
    private const val KEY_CS_ACTIVE_PROTO = "cs_active_proto"
    private const val KEY_CS_ACTIVE_LAST_MS = "cs_active_last_ms"

    private const val KEY_LAST_CS_UNPLUGGED_MS = "last_cs_unplugged_ms"
    private const val KEY_LAST_CS_STARTED_MS = "last_cs_started_ms"
    private const val KEY_LAST_CS_AVG_MA = "last_cs_avg_ma"
    private const val KEY_LAST_CS_AVG_V = "last_cs_avg_v"
    private const val KEY_LAST_CS_AVG_W = "last_cs_avg_w"
    private const val KEY_LAST_CS_COUNT = "last_cs_count"
    private const val KEY_LAST_CS_MAX_MA = "last_cs_max_ma"
    private const val KEY_LAST_CS_MAX_V = "last_cs_max_v"
    private const val KEY_LAST_CS_PROTO = "last_cs_proto"

    private const val LOG_FILE = "battery_history_v1.json"
    private const val DEEP_CACHE_FILE = "deep_snapshot_v1.json"
    private const val RESISTANCE_FILE = "resistance_samples_v1.json"
    private const val DAILY_USAGE_FILE = "daily_usage_v1.json"
    private const val LEARNER_FILE = "charge_learner_v1.json"
    private const val TODAY_ALERT_LOG_FILE = "today_alert_log_v1.json"

    private const val MAX_LOGS = 600
    private const val MAX_RESISTANCE = 120
    private const val MAX_DAYS = 120

    private val lock = Any()

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun buildRepositoryInputs(context: Context): RepositoryInputs {
        val (peakMah, peakTs) = getPeak100Mah(context)
        return RepositoryInputs(
            cachedDeep = loadDeepSnapshot(context),
            forceMicroToMilli = getForceMicro(context),
            fullWaitInSeconds = getFullWaitInSeconds(context),
            nominalMah = getNominalMah(context),
            peak100Mah = peakMah,
            manualFirstUseDate = getManualFirstUseDate(context),
            resistanceSamples = readResistances(context),
            learnerProfile = readChargeLearner(context),
            labsConfig = getLabsConfig(context),
            peak100TimestampMillis = peakTs,
            deviceProfile = getSelectedDevice(context),
            lastChargeSession = getLastChargeSession(context)
        )
    }

    // --- Son Şarj Oturumu Hafızası ---
    fun getLastChargeSession(context: Context): LastChargeSession = synchronized(lock) {
        getLastChargeSessionInternal(prefs(context))
    }

    private fun getLastChargeSessionInternal(p: SharedPreferences): LastChargeSession {
        val maxMa = p.getFloat(KEY_LAST_CS_MAX_MA, 0f).takeIf { it > 0f }
        val maxV = p.getFloat(KEY_LAST_CS_MAX_V, 0f).takeIf { it > 0f }
        val proto = p.getString(KEY_LAST_CS_PROTO, null)?.takeIf { it.isNotBlank() }
        return LastChargeSession(
            unpluggedAtMillis = p.getLong(KEY_LAST_CS_UNPLUGGED_MS, 0L),
            startedAtMillis = p.getLong(KEY_LAST_CS_STARTED_MS, 0L),
            avgCurrentMa = p.getFloat(KEY_LAST_CS_AVG_MA, 0f),
            avgVoltageV = p.getFloat(KEY_LAST_CS_AVG_V, 0f),
            avgPowerW = p.getFloat(KEY_LAST_CS_AVG_W, 0f),
            maxAdapterCurrentMa = maxMa,
            maxAdapterVoltageV = maxV,
            protocolLabel = proto,
            sampleCount = p.getInt(KEY_LAST_CS_COUNT, 0)
        )
    }

    fun recordChargeSessionTick(
        context: Context,
        isPlugged: Boolean,
        isCharging: Boolean,
        currentMa: Float,
        voltageV: Float,
        powerW: Float,
        adapterMaxMa: Float? = null,
        adapterMaxV: Float? = null,
        protocolLabel: String? = null,
        isExactUnplugEvent: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): LastChargeSession {
        synchronized(lock) {
            val p = prefs(context)
            val wasPlugged = p.getBoolean(KEY_CS_ACTIVE_PLUGGED, false)
            val validMaxMa = adapterMaxMa?.takeIf { it > 0f }
            val validMaxV = adapterMaxV?.takeIf { it > 0f }
            val validProto = protocolLabel?.takeIf {
                it.isNotBlank() && !it.equals("Batarya kullanımı", ignoreCase = true)
            }

            if (isPlugged) {
                var startMs = p.getLong(KEY_CS_ACTIVE_START, 0L)
                var sumMa = p.getFloat(KEY_CS_ACTIVE_SUM_MA, 0f)
                var sumV = p.getFloat(KEY_CS_ACTIVE_SUM_V, 0f)
                var sumW = p.getFloat(KEY_CS_ACTIVE_SUM_W, 0f)
                var count = p.getInt(KEY_CS_ACTIVE_COUNT, 0)
                var maxMa = p.getFloat(KEY_CS_ACTIVE_MAX_MA, 0f)
                var maxV = p.getFloat(KEY_CS_ACTIVE_MAX_V, 0f)
                var proto = p.getString(KEY_CS_ACTIVE_PROTO, "") ?: ""
                val lastSampleMs = p.getLong(KEY_CS_ACTIVE_LAST_MS, 0L)

                if (!wasPlugged) {
                    startMs = nowMillis
                    sumMa = 0f
                    sumV = 0f
                    sumW = 0f
                    count = 0
                    maxMa = 0f
                    maxV = 0f
                    proto = ""
                }

                val canAddSample = count == 0 || (nowMillis - lastSampleMs) >= 4_000L
                val absMa = abs(currentMa)
                val absW = abs(powerW)
                if (isCharging && canAddSample && absMa > 50f && voltageV > 2.5f) {
                    sumMa += absMa
                    sumV += voltageV
                    sumW += absW
                    count += 1
                }

                if (validMaxMa != null && validMaxMa > maxMa) maxMa = validMaxMa
                if (validMaxV != null && validMaxV > maxV) maxV = validMaxV
                if (validProto != null) proto = validProto

                p.edit()
                    .putBoolean(KEY_CS_ACTIVE_PLUGGED, true)
                    .putLong(KEY_CS_ACTIVE_START, if (startMs > 0L) startMs else nowMillis)
                    .putFloat(KEY_CS_ACTIVE_SUM_MA, sumMa)
                    .putFloat(KEY_CS_ACTIVE_SUM_V, sumV)
                    .putFloat(KEY_CS_ACTIVE_SUM_W, sumW)
                    .putInt(KEY_CS_ACTIVE_COUNT, count)
                    .putFloat(KEY_CS_ACTIVE_MAX_MA, maxMa)
                    .putFloat(KEY_CS_ACTIVE_MAX_V, maxV)
                    .putString(KEY_CS_ACTIVE_PROTO, proto)
                    .putLong(KEY_CS_ACTIVE_LAST_MS, nowMillis)
                    .apply()
            } else if (wasPlugged) {
                val startMs = p.getLong(KEY_CS_ACTIVE_START, 0L)
                val sumMa = p.getFloat(KEY_CS_ACTIVE_SUM_MA, 0f)
                val sumV = p.getFloat(KEY_CS_ACTIVE_SUM_V, 0f)
                val sumW = p.getFloat(KEY_CS_ACTIVE_SUM_W, 0f)
                val count = p.getInt(KEY_CS_ACTIVE_COUNT, 0)
                val maxMa = p.getFloat(KEY_CS_ACTIVE_MAX_MA, 0f)
                val maxV = p.getFloat(KEY_CS_ACTIVE_MAX_V, 0f)
                val proto = p.getString(KEY_CS_ACTIVE_PROTO, "") ?: ""
                val lastActiveMs = p.getLong(KEY_CS_ACTIVE_LAST_MS, 0L)

                val unplugTs = if (isExactUnplugEvent) {
                    nowMillis
                } else {
                    lastActiveMs.takeIf { it > 0L } ?: nowMillis
                }

                val prev = getLastChargeSessionInternal(p)
                val finalAvgMa = if (count > 0) sumMa / count else prev.avgCurrentMa
                val finalAvgV = if (count > 0) sumV / count else prev.avgVoltageV
                val finalAvgW = if (count > 0) sumW / count else prev.avgPowerW
                val finalCount = if (count > 0) count else prev.sampleCount
                val finalMaxMa = if (maxMa > 0f) maxMa else (prev.maxAdapterCurrentMa ?: 0f)
                val finalMaxV = if (maxV > 0f) maxV else (prev.maxAdapterVoltageV ?: 0f)
                val finalProto = proto.ifBlank { prev.protocolLabel ?: "" }

                p.edit()
                    .putBoolean(KEY_CS_ACTIVE_PLUGGED, false)
                    .putLong(KEY_LAST_CS_UNPLUGGED_MS, unplugTs)
                    .putLong(KEY_LAST_CS_STARTED_MS, startMs)
                    .putFloat(KEY_LAST_CS_AVG_MA, finalAvgMa)
                    .putFloat(KEY_LAST_CS_AVG_V, finalAvgV)
                    .putFloat(KEY_LAST_CS_AVG_W, finalAvgW)
                    .putInt(KEY_LAST_CS_COUNT, finalCount)
                    .putFloat(KEY_LAST_CS_MAX_MA, finalMaxMa)
                    .putFloat(KEY_LAST_CS_MAX_V, finalMaxV)
                    .putString(KEY_LAST_CS_PROTO, finalProto)
                    .apply()
            }

            return getLastChargeSessionInternal(p)
        }
    }

    // --- Device Profile, Setup Wizard & What's New ---
    fun getLastSeenWhatsNewVersion(context: Context): String =
        prefs(context).getString(KEY_LAST_SEEN_WHATS_NEW, "") ?: ""

    fun setLastSeenWhatsNewVersion(context: Context, versionTag: String) {
        prefs(context).edit().putString(KEY_LAST_SEEN_WHATS_NEW, versionTag).apply()
    }

    fun isSetupCompleted(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SETUP_COMPLETED, false)

    fun setSetupCompleted(context: Context, completed: Boolean) {
        prefs(context).edit().putBoolean(KEY_SETUP_COMPLETED, completed).apply()
    }

    fun getSelectedDevice(context: Context): DeviceProfile {
        val code = prefs(context).getString(KEY_DEVICE_PROFILE, null)
        return DeviceProfile.fromCode(code)
    }

    fun saveSelectedDevice(context: Context, profile: DeviceProfile) {
        val p = prefs(context)
        val prevCode = p.getString(KEY_DEVICE_PROFILE, null)
        val editor = p.edit()
            .putString(KEY_DEVICE_PROFILE, profile.code)
            .putInt(KEY_NOMINAL_MAH, profile.nominalMah)
        if (prevCode != null && prevCode != profile.code) {
            editor.remove(KEY_PEAK_100_MAH).remove(KEY_PEAK_100_TS)
        }
        editor.apply()
    }

    // --- Basic Toggles & Metadata ---
    fun getForceMicro(context: Context) = prefs(context).getBoolean(KEY_FORCE_MICRO, false)
    fun saveForceMicro(context: Context, v: Boolean) = prefs(context).edit().putBoolean(KEY_FORCE_MICRO, v).apply()

    fun getFullWaitInSeconds(context: Context) = prefs(context).getBoolean(KEY_FULL_WAIT_IN_SECONDS, false)
    fun saveFullWaitInSeconds(context: Context, v: Boolean) = prefs(context).edit().putBoolean(KEY_FULL_WAIT_IN_SECONDS, v).apply()

    fun getManualFirstUseDate(context: Context): String = prefs(context).getString(KEY_MANUAL_FIRST_USE, "") ?: ""
    fun saveManualFirstUseDate(context: Context, dateStr: String) =
        prefs(context).edit().putString(KEY_MANUAL_FIRST_USE, dateStr.trim()).apply()

    fun getNominalMah(context: Context): Int {
        val defaultNom = getSelectedDevice(context).nominalMah
        return prefs(context).getInt(KEY_NOMINAL_MAH, defaultNom)
    }

    fun saveNominalMah(context: Context, mah: Int) =
        prefs(context).edit().putInt(KEY_NOMINAL_MAH, mah.coerceIn(2000, 10000)).apply()

    fun getPeak100Mah(context: Context): Pair<Float, Long> {
        val p = prefs(context)
        return p.getFloat(KEY_PEAK_100_MAH, 0f) to p.getLong(KEY_PEAK_100_TS, 0L)
    }

    fun savePeak100Mah(context: Context, mah: Float, ts: Long = System.currentTimeMillis()) {
        if (mah < 1500f || mah > 7000f) return
        prefs(context).edit()
            .putFloat(KEY_PEAK_100_MAH, mah)
            .putLong(KEY_PEAK_100_TS, ts)
            .apply()
    }

    fun getGuardServiceEnabled(context: Context) = prefs(context).getBoolean(KEY_GUARD_SERVICE_ENABLED, false)
    fun saveGuardServiceEnabled(context: Context, v: Boolean) =
        prefs(context).edit().putBoolean(KEY_GUARD_SERVICE_ENABLED, v).apply()

    // --- Live & Background Intervals ---
    fun getLiveConfig(context: Context): IntervalConfig {
        val p = prefs(context)
        return IntervalConfig(
            enabled = p.getBoolean(KEY_LIVE_ENABLED, true),
            amount = p.getInt(KEY_LIVE_AMOUNT, 1).coerceAtLeast(1),
            unit = TimeUnitOption.fromCode(p.getString(KEY_LIVE_UNIT, TimeUnitOption.MINUTES.code))
        )
    }

    fun saveLiveConfig(context: Context, cfg: IntervalConfig) {
        prefs(context).edit()
            .putBoolean(KEY_LIVE_ENABLED, cfg.enabled)
            .putInt(KEY_LIVE_AMOUNT, cfg.amount.coerceAtLeast(1))
            .putString(KEY_LIVE_UNIT, cfg.unit.code)
            .apply()
    }

    fun getBgConfig(context: Context): IntervalConfig {
        val p = prefs(context)
        return IntervalConfig(
            enabled = p.getBoolean(KEY_BG_ENABLED, false),
            amount = p.getInt(KEY_BG_AMOUNT, 12).coerceAtLeast(1),
            unit = TimeUnitOption.fromCode(p.getString(KEY_BG_UNIT, TimeUnitOption.HOURS.code))
        )
    }

    fun saveBgConfig(context: Context, cfg: IntervalConfig) {
        prefs(context).edit()
            .putBoolean(KEY_BG_ENABLED, cfg.enabled)
            .putInt(KEY_BG_AMOUNT, cfg.amount.coerceAtLeast(1))
            .putString(KEY_BG_UNIT, cfg.unit.code)
            .apply()
    }

    fun getLastAutoLogMillis(context: Context) = prefs(context).getLong(KEY_LAST_AUTO_LOG, 0L)
    fun saveLastAutoLogMillis(context: Context, ts: Long) = prefs(context).edit().putLong(KEY_LAST_AUTO_LOG, ts).apply()

    fun getNextAutoLogMillis(context: Context) = prefs(context).getLong(KEY_NEXT_AUTO_LOG, 0L)
    fun saveNextAutoLogMillis(context: Context, ts: Long) = prefs(context).edit().putLong(KEY_NEXT_AUTO_LOG, ts).apply()

    // --- Thermal Guard ---
    fun getThermalConfig(context: Context): ThermalAlertConfig {
        val p = prefs(context)
        return ThermalAlertConfig(
            enabled = p.getBoolean(KEY_THERMAL_ENABLED, false),
            thresholdCelsius = p.getInt(KEY_THERMAL_TEMP, 42).coerceIn(35, 50),
            durationMinutes = p.getInt(KEY_THERMAL_MIN, 2).coerceIn(1, 5)
        )
    }

    fun saveThermalConfig(context: Context, cfg: ThermalAlertConfig) {
        prefs(context).edit()
            .putBoolean(KEY_THERMAL_ENABLED, cfg.enabled)
            .putInt(KEY_THERMAL_TEMP, cfg.thresholdCelsius.coerceIn(35, 50))
            .putInt(KEY_THERMAL_MIN, cfg.durationMinutes.coerceIn(1, 5))
            .apply()
    }

    // --- Yüksek Şarjda Uzun Bekleme Uyarısı (%80..%100, 1..45 dk) ---
    fun getHighChargeWaitConfig(context: Context): HighChargeWaitConfig {
        val p = prefs(context)
        val rawPct = p.getInt(KEY_HIGH_CHARGE_PCT, 100)
        val snappedPct = ((rawPct.coerceIn(80, 100) + 2) / 5) * 5
        return HighChargeWaitConfig(
            enabled = p.getBoolean(KEY_HIGH_CHARGE_ENABLED, false),
            thresholdPercent = snappedPct.coerceIn(80, 100),
            waitMinutes = p.getInt(KEY_HIGH_CHARGE_MIN, 30).coerceIn(1, 45)
        )
    }

    fun saveHighChargeWaitConfig(context: Context, cfg: HighChargeWaitConfig) {
        val snappedPct = ((cfg.thresholdPercent.coerceIn(80, 100) + 2) / 5) * 5
        prefs(context).edit()
            .putBoolean(KEY_HIGH_CHARGE_ENABLED, cfg.enabled)
            .putInt(KEY_HIGH_CHARGE_PCT, snappedPct.coerceIn(80, 100))
            .putInt(KEY_HIGH_CHARGE_MIN, cfg.waitMinutes.coerceIn(1, 45))
            .apply()
    }

    // --- Anormal Boşta Tüketim (Drain) Uyarısı (%3..%12/saat) ---
    fun getIdleDrainConfig(context: Context): IdleDrainAlertConfig {
        val p = prefs(context)
        return IdleDrainAlertConfig(
            enabled = p.getBoolean(KEY_IDLE_DRAIN_ENABLED, false),
            thresholdPercentPerHour = p.getInt(KEY_IDLE_DRAIN_PCT_HR, 5).coerceIn(3, 12)
        )
    }

    fun saveIdleDrainConfig(context: Context, cfg: IdleDrainAlertConfig) {
        prefs(context).edit()
            .putBoolean(KEY_IDLE_DRAIN_ENABLED, cfg.enabled)
            .putInt(KEY_IDLE_DRAIN_PCT_HR, cfg.thresholdPercentPerHour.coerceIn(3, 12))
            .apply()
    }

    // --- Günlük Bildirim Özeti + Saatlik Detay Listesi ---
    fun recordDailyAlert(
        context: Context,
        type: IslandPopupType,
        title: String = "",
        badgeText: String = "",
        detail: String = "",
        timestampMillis: Long = System.currentTimeMillis()
    ) = synchronized(lock) {
        val today = TimeFormatters.todayDateKey()
        val p = prefs(context)
        val storedDate = p.getString(KEY_ALERT_SUM_DATE, "") ?: ""
        var thermal = if (storedDate == today) p.getInt(KEY_ALERT_SUM_THERMAL, 0) else 0
        var highCharge = if (storedDate == today) p.getInt(KEY_ALERT_SUM_HIGH_CHARGE, 0) else 0
        var idleDrain = if (storedDate == today) p.getInt(KEY_ALERT_SUM_IDLE_DRAIN, 0) else 0

        when (type) {
            IslandPopupType.THERMAL -> thermal++
            IslandPopupType.HIGH_CHARGE_WAIT -> highCharge++
            IslandPopupType.IDLE_DRAIN -> idleDrain++
            IslandPopupType.NIGHT_RESISTANCE -> Unit
        }

        p.edit()
            .putString(KEY_ALERT_SUM_DATE, today)
            .putInt(KEY_ALERT_SUM_THERMAL, thermal)
            .putInt(KEY_ALERT_SUM_HIGH_CHARGE, highCharge)
            .putInt(KEY_ALERT_SUM_IDLE_DRAIN, idleDrain)
            .apply()

        if (type != IslandPopupType.NIGHT_RESISTANCE) {
            val resolvedTitle = title.ifBlank {
                when (type) {
                    IslandPopupType.THERMAL -> "Yüksek Pil Sıcaklığı"
                    IslandPopupType.HIGH_CHARGE_WAIT -> "Yüksek Şarjda Bekleme"
                    IslandPopupType.IDLE_DRAIN -> "Anormal Boşta Tüketim"
                    IslandPopupType.NIGHT_RESISTANCE -> "Gece Ölçümü"
                }
            }
            val currentList = readTodayAlertEntriesInternal(context, today).toMutableList()
            currentList.add(
                0,
                AlertLogEntry(
                    timestampMillis = timestampMillis,
                    type = type,
                    title = resolvedTitle,
                    badgeText = badgeText,
                    detail = detail
                )
            )
            writeTodayAlertEntriesInternal(context, today, currentList.take(100))
        }
    }

    fun getTodayAlertSummary(context: Context): DailyAlertSummary = synchronized(lock) {
        val today = TimeFormatters.todayDateKey()
        val p = prefs(context)
        val storedDate = p.getString(KEY_ALERT_SUM_DATE, "") ?: ""
        if (storedDate != today) {
            DailyAlertSummary(dateKey = today)
        } else {
            DailyAlertSummary(
                dateKey = today,
                thermalCount = p.getInt(KEY_ALERT_SUM_THERMAL, 0),
                highChargeWaitCount = p.getInt(KEY_ALERT_SUM_HIGH_CHARGE, 0),
                idleDrainCount = p.getInt(KEY_ALERT_SUM_IDLE_DRAIN, 0)
            )
        }
    }

    fun getTodayAlertEntries(context: Context): List<AlertLogEntry> = synchronized(lock) {
        readTodayAlertEntriesInternal(context, TimeFormatters.todayDateKey())
    }

    private fun readTodayAlertEntriesInternal(context: Context, todayKey: String): List<AlertLogEntry> {
        val file = File(context.filesDir, TODAY_ALERT_LOG_FILE)
        if (!file.exists()) return emptyList()
        return try {
            val root = JSONObject(file.readText())
            if (root.optString("date", "") != todayKey) return emptyList()
            val arr = root.optJSONArray("entries") ?: return emptyList()
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                AlertLogEntry(
                    timestampMillis = o.optLong("ts", 0L),
                    type = IslandPopupType.fromCode(o.optString("type", "THERMAL")),
                    title = o.optString("title", ""),
                    badgeText = o.optString("badge", ""),
                    detail = o.optString("detail", "")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeTodayAlertEntriesInternal(context: Context, todayKey: String, entries: List<AlertLogEntry>) {
        try {
            val arr = JSONArray()
            entries.forEach { e ->
                arr.put(JSONObject().apply {
                    put("ts", e.timestampMillis)
                    put("type", e.type.code)
                    put("title", e.title)
                    put("badge", e.badgeText)
                    put("detail", e.detail)
                })
            }
            val root = JSONObject().apply {
                put("date", todayKey)
                put("entries", arr)
            }
            File(context.filesDir, TODAY_ALERT_LOG_FILE).writeText(root.toString())
        } catch (_: Exception) {}
    }

    // --- Raporlar Turuncu Nokta (00:00 geçip önceki gün tablosu oluşunca yanar, girince söner) ---
    fun hasUnreadDailyReport(context: Context): Boolean = synchronized(lock) {
        val today = TimeFormatters.todayDateKey()
        val latestCompleted = readDailyStatsInternal(context)
            .filter { it.dateKey.isNotBlank() && it.dateKey < today }
            .maxOfOrNull { it.dateKey }
            ?: return false
        val lastRead = prefs(context).getString(KEY_LAST_READ_REPORT_DATE, "") ?: ""
        latestCompleted > lastRead
    }

    fun markDailyReportRead(context: Context) = synchronized(lock) {
        val today = TimeFormatters.todayDateKey()
        val latestCompleted = readDailyStatsInternal(context)
            .filter { it.dateKey.isNotBlank() && it.dateKey < today }
            .maxOfOrNull { it.dateKey }
            ?: today
        prefs(context).edit().putString(KEY_LAST_READ_REPORT_DATE, latestCompleted).apply()
    }

    // --- Gece Serin İç Direnç Ölçümü (06:00 sonrası ilk uygulama açılışında tek seferlik Dinamik Ada) ---
    fun getPendingNightResistanceSample(context: Context): ResistanceMeasurement? = synchronized(lock) {
        val cal = Calendar.getInstance()
        if (cal.get(Calendar.HOUR_OF_DAY) < 6) return null

        val startOfToday = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val lastSeenTs = prefs(context).getLong(KEY_LAST_SEEN_NIGHT_RES_TS, 0L)
        readResistancesInternal(context).firstOrNull { sample ->
            sample.timestampMillis >= startOfToday &&
                sample.timestampMillis > lastSeenTs &&
                sample.source.contains("Gece", ignoreCase = true)
        }
    }

    fun markNightResistanceSeen(context: Context, timestampMillis: Long) = synchronized(lock) {
        prefs(context).edit().putLong(KEY_LAST_SEEN_NIGHT_RES_TS, timestampMillis).apply()
    }

    // --- Night Resistance Config ---
    fun getNightResConfig(context: Context): NightResistanceConfig {
        val p = prefs(context)
        return NightResistanceConfig(
            enabled = p.getBoolean(KEY_NIGHT_RES_ENABLED, true),
            startHour = p.getInt(KEY_NIGHT_RES_START, 3).coerceIn(0, 23),
            endHour = p.getInt(KEY_NIGHT_RES_END, 6).coerceIn(0, 23)
        )
    }

    fun saveNightResConfig(context: Context, cfg: NightResistanceConfig) {
        prefs(context).edit()
            .putBoolean(KEY_NIGHT_RES_ENABLED, cfg.enabled)
            .putInt(KEY_NIGHT_RES_START, cfg.startHour.coerceIn(0, 23))
            .putInt(KEY_NIGHT_RES_END, cfg.endHour.coerceIn(0, 23))
            .apply()
    }

    // --- Şarj Pop-up Config ---
    fun getLabsConfig(context: Context): LabsConfig {
        val p = prefs(context)
        return LabsConfig(
            chargerPopupEnabled = p.getBoolean(KEY_LABS_POPUP, true),
            wired25wModel = p.getString(KEY_LABS_25W, "EP-TA800") ?: "EP-TA800",
            wired45wModel = p.getString(KEY_LABS_45W, "EP-T4510") ?: "EP-T4510",
            wireless15wModel = p.getString(KEY_LABS_WIRELESS, "EP-P5400T") ?: "EP-P5400T",
            lockScreenDurationSec = p.getInt(KEY_LABS_LOCK_SEC, 5).coerceIn(2, 30),
            homeScreenDurationSec = p.getInt(KEY_LABS_HOME_SEC, 5).coerceIn(2, 30),
            inAppDurationSec = p.getInt(KEY_LABS_INAPP_SEC, 5).coerceIn(2, 30),
            useDeviceMediaInPopup = p.getBoolean(KEY_LABS_USE_DEVICE_MEDIA, false)
        )
    }

    fun saveLabsConfig(context: Context, cfg: LabsConfig) {
        prefs(context).edit()
            .putBoolean(KEY_LABS_POPUP, cfg.chargerPopupEnabled)
            .putString(KEY_LABS_25W, cfg.wired25wModel.ifBlank { "EP-TA800" })
            .putString(KEY_LABS_45W, cfg.wired45wModel.ifBlank { "EP-T4510" })
            .putString(KEY_LABS_WIRELESS, cfg.wireless15wModel.ifBlank { "EP-P5400T" })
            .putInt(KEY_LABS_LOCK_SEC, cfg.lockScreenDurationSec.coerceIn(2, 30))
            .putInt(KEY_LABS_HOME_SEC, cfg.homeScreenDurationSec.coerceIn(2, 30))
            .putInt(KEY_LABS_INAPP_SEC, cfg.inAppDurationSec.coerceIn(2, 30))
            .putBoolean(KEY_LABS_USE_DEVICE_MEDIA, cfg.useDeviceMediaInPopup)
            .apply()
    }

    // --- Cihaza Özel Pop-up GIF / Video Medyası ---
    private fun deviceMediaKey(device: DeviceProfile) = "popup_device_media_${device.code}"

    fun saveCustomPopupMedia(context: Context, device: DeviceProfile, uri: Uri): File? = synchronized(lock) {
        try {
            val mime = context.contentResolver.getType(uri).orEmpty().lowercase(Locale.US)
            val ext = when {
                mime.contains("gif") -> "gif"
                mime.contains("webm") -> "webm"
                mime.contains("video") -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "mp4"
                else -> "mp4"
            }
            clearCustomPopupMedia(context, device)

            val outFile = File(context.filesDir, "popup_media_${device.code}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                outFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null

            prefs(context).edit().putString(deviceMediaKey(device), outFile.name).apply()
            outFile
        } catch (_: Exception) {
            null
        }
    }

    fun getCustomPopupMediaFile(context: Context, device: DeviceProfile): File? {
        val fileName = prefs(context).getString(deviceMediaKey(device), null) ?: return null
        val f = File(context.filesDir, fileName)
        return if (f.exists() && f.length() > 0L) f else null
    }

    fun clearCustomPopupMedia(context: Context, device: DeviceProfile) = synchronized(lock) {
        val oldName = prefs(context).getString(deviceMediaKey(device), null)
        if (!oldName.isNullOrBlank()) {
            val f = File(context.filesDir, oldName)
            if (f.exists()) f.delete()
        }
        prefs(context).edit().remove(deviceMediaKey(device)).apply()
    }

    // --- Now Bar Live Capsule Config ---
    fun getNowBarConfig(context: Context): NowBarConfig {
        val p = prefs(context)
        val mode = NowBarMode.fromCode(p.getString(KEY_NOW_BAR_MODE, NowBarMode.OFF.code))
        val raw = p.getString(KEY_NOW_BAR_METRICS, null)
        val metrics = if (raw.isNullOrBlank()) {
            NowBarConfig().selectedMetrics
        } else {
            raw.split(",").mapNotNull { NowBarMetric.fromCode(it.trim()) }.distinct().take(6)
        }
        return NowBarConfig(
            mode = mode,
            selectedMetrics = metrics.ifEmpty { listOf(NowBarMetric.POWER, NowBarMetric.TEMP) },
            lockScreenOnly = p.getBoolean(KEY_NOW_BAR_LOCK_ONLY, false)
        )
    }

    fun saveNowBarConfig(context: Context, cfg: NowBarConfig) {
        val csv = cfg.selectedMetrics.distinct().take(6).joinToString(",") { it.code }
        prefs(context).edit()
            .putString(KEY_NOW_BAR_MODE, cfg.mode.code)
            .putString(KEY_NOW_BAR_METRICS, csv)
            .putBoolean(KEY_NOW_BAR_LOCK_ONLY, cfg.lockScreenOnly)
            .apply()
    }

    // --- Widget Config ---
    fun getWidgetConfig(context: Context): WidgetConfig {
        val p = prefs(context)
        val raw = p.getString(KEY_WIDGET_METRICS, null)
        val metrics = if (raw.isNullOrBlank()) {
            WidgetConfig().selectedMetrics
        } else {
            raw.split(",").mapNotNull { WidgetMetric.fromCode(it.trim()) }.take(6)
        }
        return WidgetConfig(
            selectedMetrics = metrics.ifEmpty { listOf(WidgetMetric.TEMP, WidgetMetric.CURRENT) },
            showLastUpdated = p.getBoolean(KEY_WIDGET_SHOW_TIME, true)
        )
    }

    fun saveWidgetConfig(context: Context, cfg: WidgetConfig) {
        val csv = cfg.selectedMetrics.take(6).joinToString(",") { it.code }
        prefs(context).edit()
            .putString(KEY_WIDGET_METRICS, csv)
            .putBoolean(KEY_WIDGET_SHOW_TIME, cfg.showLastUpdated)
            .apply()
    }

    // --- Deep Snapshot Cache ---
    fun saveDeepSnapshot(context: Context, snapshot: DeepBatterySnapshot) {
        if (!snapshot.hasAnyData) return
        synchronized(lock) {
            try {
                val obj = JSONObject().apply {
                    put("ts", snapshot.timestampMillis)
                    put("source", snapshot.sourceLabel)
                    put("asoc", snapshot.healthAsocPercent ?: JSONObject.NULL)
                    put("bsoh", snapshot.healthBsohPercent?.toDouble() ?: JSONObject.NULL)
                    put("cycles", snapshot.cycleCount?.toDouble() ?: JSONObject.NULL)
                    put("maxChargeMa", snapshot.maxChargingCurrentMa?.toDouble() ?: JSONObject.NULL)
                    put("maxChargeV", snapshot.maxChargingVoltageV?.toDouble() ?: JSONObject.NULL)
                    put("maxTemp", snapshot.recordMaxTempC?.toDouble() ?: JSONObject.NULL)
                    put("maxCurrent", snapshot.recordMaxCurrentMa?.toDouble() ?: JSONObject.NULL)
                    put("fullWait", snapshot.fullWaitRawMinutes ?: JSONObject.NULL)
                    put("protocol", snapshot.chargeProtocolLabel ?: JSONObject.NULL)
                    put("firstUse", snapshot.firstUseDateStr ?: JSONObject.NULL)
                    put("mfgDate", snapshot.manufactureDateStr ?: JSONObject.NULL)
                    put("filteredDump", snapshot.filteredDump)
                }
                File(context.filesDir, DEEP_CACHE_FILE).writeText(obj.toString())
            } catch (_: Exception) {}
        }
    }

    fun loadDeepSnapshot(context: Context): DeepBatterySnapshot {
        synchronized(lock) {
            val file = File(context.filesDir, DEEP_CACHE_FILE)
            if (!file.exists()) return DeepBatterySnapshot()
            return try {
                val obj = JSONObject(file.readText())
                DeepBatterySnapshot(
                    timestampMillis = obj.optLong("ts", 0L),
                    sourceLabel = obj.optString("source", ""),
                    healthAsocPercent = optNullableInt(obj, "asoc"),
                    healthBsohPercent = optNullableFloat(obj, "bsoh"),
                    cycleCount = optNullableFloat(obj, "cycles"),
                    maxChargingCurrentMa = optNullableFloat(obj, "maxChargeMa")?.takeIf { it > 0f },
                    maxChargingVoltageV = optNullableFloat(obj, "maxChargeV")?.takeIf { it > 0f },
                    recordMaxTempC = optNullableFloat(obj, "maxTemp"),
                    recordMaxCurrentMa = optNullableFloat(obj, "maxCurrent"),
                    fullWaitRawMinutes = optNullableLong(obj, "fullWait"),
                    chargeProtocolLabel = optNullableString(obj, "protocol"),
                    firstUseDateStr = optNullableString(obj, "firstUse"),
                    manufactureDateStr = optNullableString(obj, "mfgDate"),
                    filteredDump = obj.optString("filteredDump", "")
                )
            } catch (_: Exception) {
                DeepBatterySnapshot()
            }
        }
    }

    // --- History Log Entries ---
    fun appendEntry(context: Context, entry: BatteryLogEntry) {
        synchronized(lock) {
            val list = readEntriesInternal(context).toMutableList()
            list.add(0, entry)
            val trimmed = if (list.size > MAX_LOGS) list.take(MAX_LOGS) else list
            writeEntriesInternal(context, trimmed)
        }
    }

    fun readEntries(context: Context): List<BatteryLogEntry> = synchronized(lock) {
        readEntriesInternal(context)
    }

    fun clearEntries(context: Context) = synchronized(lock) {
        File(context.filesDir, LOG_FILE).delete()
    }

    private fun readEntriesInternal(context: Context): List<BatteryLogEntry> {
        val file = File(context.filesDir, LOG_FILE)
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText())
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                BatteryLogEntry(
                    timestampMillis = o.optLong("ts", 0L),
                    triggerType = o.optString("trigger", "Otomatik"),
                    shizukuSuccess = o.optBoolean("shizuku", false),
                    levelPercent = o.optInt("level", 0),
                    tempCelsius = o.optDouble("temp", 0.0).toFloat(),
                    voltageVolts = o.optDouble("voltage", 0.0).toFloat(),
                    currentNowMa = o.optDouble("currentMa", 0.0).toFloat(),
                    healthAsocPercent = optNullableInt(o, "asoc"),
                    healthBsohPercent = optNullableFloat(o, "bsoh"),
                    cycleCount = optNullableFloat(o, "cycles"),
                    recordMaxTempC = optNullableFloat(o, "maxTemp"),
                    recordMaxCurrentMa = optNullableFloat(o, "maxCurrent"),
                    fullWaitMinutes = optNullableLong(o, "fullWait"),
                    resistanceMohm = optNullableFloat(o, "resMohm")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeEntriesInternal(context: Context, list: List<BatteryLogEntry>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(JSONObject().apply {
                put("ts", e.timestampMillis)
                put("trigger", e.triggerType)
                put("shizuku", e.shizukuSuccess)
                put("level", e.levelPercent)
                put("temp", e.tempCelsius.toDouble())
                put("voltage", e.voltageVolts.toDouble())
                put("currentMa", e.currentNowMa.toDouble())
                put("asoc", e.healthAsocPercent ?: JSONObject.NULL)
                put("bsoh", e.healthBsohPercent?.toDouble() ?: JSONObject.NULL)
                put("cycles", e.cycleCount?.toDouble() ?: JSONObject.NULL)
                put("maxTemp", e.recordMaxTempC?.toDouble() ?: JSONObject.NULL)
                put("maxCurrent", e.recordMaxCurrentMa?.toDouble() ?: JSONObject.NULL)
                put("fullWait", e.fullWaitMinutes ?: JSONObject.NULL)
                put("resMohm", e.resistanceMohm?.toDouble() ?: JSONObject.NULL)
            })
        }
        File(context.filesDir, LOG_FILE).writeText(arr.toString())
    }

    // --- Resistance Measurements ---
    fun appendResistance(context: Context, sample: ResistanceMeasurement) {
        if (sample.mohm !in 15f..450f) return
        synchronized(lock) {
            val list = readResistancesInternal(context).toMutableList()
            list.add(0, sample)
            val trimmed = if (list.size > MAX_RESISTANCE) list.take(MAX_RESISTANCE) else list
            val arr = JSONArray()
            trimmed.forEach { r ->
                arr.put(JSONObject().apply {
                    put("ts", r.timestampMillis)
                    put("mohm", r.mohm.toDouble())
                    put("temp", r.tempCelsius.toDouble())
                    put("dI", r.deltaCurrentMa.toDouble())
                    put("dV", r.deltaVoltageMv.toDouble())
                    put("src", r.source)
                })
            }
            File(context.filesDir, RESISTANCE_FILE).writeText(arr.toString())
        }
    }

    fun readResistances(context: Context): List<ResistanceMeasurement> = synchronized(lock) {
        readResistancesInternal(context)
    }

    private fun readResistancesInternal(context: Context): List<ResistanceMeasurement> {
        val file = File(context.filesDir, RESISTANCE_FILE)
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText())
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                ResistanceMeasurement(
                    timestampMillis = o.optLong("ts", 0L),
                    mohm = o.optDouble("mohm", 0.0).toFloat(),
                    tempCelsius = o.optDouble("temp", 25.0).toFloat(),
                    deltaCurrentMa = o.optDouble("dI", 0.0).toFloat(),
                    deltaVoltageMv = o.optDouble("dV", 0.0).toFloat(),
                    source = o.optString("src", "Yük Geçişi")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    // --- Daily Usage Stats ---
    fun recordDailyEvent(
        context: Context,
        incrementChargeSession: Boolean = false,
        dischargedDeltaPercent: Float = 0f,
        tempCelsius: Float? = null
    ) {
        synchronized(lock) {
            val map = readDailyStatsInternal(context).associateBy { it.dateKey }.toMutableMap()
            val today = TimeFormatters.todayDateKey()
            val cur = map[today] ?: DailyUsageStat(today, 0, 0f, 0f, 0, 0f)

            val newSessions = cur.chargeSessions + if (incrementChargeSession) 1 else 0
            val newDischarged = cur.totalDischargedPercent + dischargedDeltaPercent.coerceIn(0f, 20f)
            val newSamples = if (tempCelsius != null && tempCelsius > 0f) cur.tempSamples + 1 else cur.tempSamples
            val newAvgTemp = if (tempCelsius != null && tempCelsius > 0f) {
                ((cur.avgTempCelsius * cur.tempSamples) + tempCelsius) / newSamples
            } else cur.avgTempCelsius
            val newPeakTemp = if (tempCelsius != null && tempCelsius > cur.peakTempCelsius) tempCelsius else cur.peakTempCelsius

            map[today] = DailyUsageStat(
                dateKey = today,
                chargeSessions = newSessions,
                totalDischargedPercent = newDischarged,
                avgTempCelsius = newAvgTemp,
                tempSamples = newSamples,
                peakTempCelsius = newPeakTemp
            )

            val sorted = map.values.sortedByDescending { it.dateKey }.take(MAX_DAYS)
            val arr = JSONArray()
            sorted.forEach { d ->
                arr.put(JSONObject().apply {
                    put("date", d.dateKey)
                    put("sessions", d.chargeSessions)
                    put("discharged", d.totalDischargedPercent.toDouble())
                    put("avgTemp", d.avgTempCelsius.toDouble())
                    put("tempSamples", d.tempSamples)
                    put("peakTemp", d.peakTempCelsius.toDouble())
                })
            }
            File(context.filesDir, DAILY_USAGE_FILE).writeText(arr.toString())
        }
    }

    fun readDailyStats(context: Context): List<DailyUsageStat> = synchronized(lock) {
        readDailyStatsInternal(context)
    }

    private fun readDailyStatsInternal(context: Context): List<DailyUsageStat> {
        val file = File(context.filesDir, DAILY_USAGE_FILE)
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText())
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                DailyUsageStat(
                    dateKey = o.optString("date", ""),
                    chargeSessions = o.optInt("sessions", 0),
                    totalDischargedPercent = o.optDouble("discharged", 0.0).toFloat(),
                    avgTempCelsius = o.optDouble("avgTemp", 0.0).toFloat(),
                    tempSamples = o.optInt("tempSamples", 0),
                    peakTempCelsius = o.optDouble("peakTemp", 0.0).toFloat()
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    // --- On-Device Charging Curve Learner ---
    fun recordChargeLearningSample(
        context: Context,
        levelPercent: Int,
        watts: Float,
        percentPerMinute: Float?,
        newSessionStarted: Boolean = false,
        tempCelsius: Float? = null
    ) {
        if (watts < 1.5f || watts > 60f) return
        val bucket = (levelPercent.coerceIn(0, 99)) / 10
        synchronized(lock) {
            val cur = readChargeLearnerInternal(context)
            val map = cur.buckets.associateBy { it.bucketIndex }.toMutableMap()
            val existing = map[bucket]
            val alpha = 0.25f

            val updated = if (existing == null) {
                ChargeBucketStats(
                    bucketIndex = bucket,
                    emaWatts = watts,
                    emaPercentPerMin = percentPerMinute?.coerceIn(0.15f, 4.0f) ?: (watts / 19.5f),
                    sampleCount = 1,
                    emaTempCelsius = tempCelsius?.takeIf { it in 5f..60f } ?: 30f
                )
            } else {
                val newW = existing.emaWatts * (1f - alpha) + watts * alpha
                val newRate = if (percentPerMinute != null && percentPerMinute in 0.15f..4.0f) {
                    existing.emaPercentPerMin * (1f - alpha) + percentPerMinute * alpha
                } else existing.emaPercentPerMin
                val newTemp = when {
                    tempCelsius != null && tempCelsius in 5f..60f && existing.emaTempCelsius > 5f ->
                        existing.emaTempCelsius * (1f - alpha) + tempCelsius * alpha
                    tempCelsius != null && tempCelsius in 5f..60f -> tempCelsius
                    else -> existing.emaTempCelsius
                }
                existing.copy(
                    emaWatts = newW,
                    emaPercentPerMin = newRate,
                    sampleCount = existing.sampleCount + 1,
                    emaTempCelsius = newTemp
                )
            }
            map[bucket] = updated

            val newProfile = ChargeLearnerProfile(
                totalSessionsLearned = cur.totalSessionsLearned + if (newSessionStarted) 1 else 0,
                buckets = map.values.sortedBy { it.bucketIndex }
            )
            writeChargeLearnerInternal(context, newProfile)
        }
    }

    fun readChargeLearner(context: Context): ChargeLearnerProfile = synchronized(lock) {
        readChargeLearnerInternal(context)
    }

    private fun readChargeLearnerInternal(context: Context): ChargeLearnerProfile {
        val file = File(context.filesDir, LEARNER_FILE)
        if (!file.exists()) return ChargeLearnerProfile()
        return try {
            val o = JSONObject(file.readText())
            val sessions = o.optInt("sessions", 0)
            val arr = o.optJSONArray("buckets") ?: JSONArray()
            val list = List(arr.length()) { i ->
                val b = arr.getJSONObject(i)
                ChargeBucketStats(
                    bucketIndex = b.optInt("idx", i),
                    emaWatts = b.optDouble("w", 15.0).toFloat(),
                    emaPercentPerMin = b.optDouble("ppm", 1.0).toFloat(),
                    sampleCount = b.optInt("n", 0),
                    emaTempCelsius = b.optDouble("t", 0.0).toFloat()
                )
            }
            ChargeLearnerProfile(sessions, list)
        } catch (_: Exception) {
            ChargeLearnerProfile()
        }
    }

    private fun writeChargeLearnerInternal(context: Context, profile: ChargeLearnerProfile) {
        val arr = JSONArray()
        profile.buckets.forEach { b ->
            arr.put(JSONObject().apply {
                put("idx", b.bucketIndex)
                put("w", b.emaWatts.toDouble())
                put("ppm", b.emaPercentPerMin.toDouble())
                put("n", b.sampleCount)
                put("t", b.emaTempCelsius.toDouble())
            })
        }
        val obj = JSONObject().apply {
            put("sessions", profile.totalSessionsLearned)
            put("buckets", arr)
        }
        File(context.filesDir, LEARNER_FILE).writeText(obj.toString())
    }

    // --- UTF-8 BOM CSV Export ---
    fun buildCsvExport(context: Context): String {
        val entries = readEntries(context)
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val sb = StringBuilder("\uFEFF")
        sb.appendLine("Tarih,Tetikleyici,Shizuku,Yuzde(%),Sicaklik(C),Voltaj(V),Akim(mA),ASOC(%),BSOH(%),Dongu,RekorSicaklik(C),RekorAkim(mA),Yuzde100Bekleme(dk),IcDirenc(mOhm)")
        entries.forEach { e ->
            sb.append(df.format(Date(e.timestampMillis))).append(',')
            sb.append(e.triggerType).append(',')
            sb.append(if (e.shizukuSuccess) "Evet" else "Hayir").append(',')
            sb.append(e.levelPercent).append(',')
            sb.append(String.format(Locale.US, "%.1f", e.tempCelsius)).append(',')
            sb.append(String.format(Locale.US, "%.3f", e.voltageVolts)).append(',')
            sb.append(String.format(Locale.US, "%.1f", e.currentNowMa)).append(',')
            sb.append(e.healthAsocPercent?.toString() ?: "").append(',')
            sb.append(e.healthBsohPercent?.let { String.format(Locale.US, "%.1f", it) } ?: "").append(',')
            sb.append(e.cycleCount?.let { String.format(Locale.US, "%.2f", it) } ?: "").append(',')
            sb.append(e.recordMaxTempC?.let { String.format(Locale.US, "%.1f", it) } ?: "").append(',')
            sb.append(e.recordMaxCurrentMa?.let { String.format(Locale.US, "%.0f", it) } ?: "").append(',')
            sb.append(e.fullWaitMinutes?.toString() ?: "").append(',')
            sb.append(e.resistanceMohm?.let { String.format(Locale.US, "%.1f", it) } ?: "")
            sb.appendLine()
        }
        return sb.toString()
    }

    // --- Tam Yedekleme & Geri Yükleme ---
    fun buildFullBackupJson(context: Context): String = synchronized(lock) {
        val root = JSONObject()
        root.put("backupFormat", "my_galaxy_backup_v1")
        root.put("createdAtMillis", System.currentTimeMillis())

        val prefsArr = JSONArray()
        prefs(context).all.forEach { (k, v) ->
            if (v != null) {
                val item = JSONObject().put("k", k)
                when (v) {
                    is Boolean -> item.put("t", "B").put("v", v)
                    is Int -> item.put("t", "I").put("v", v)
                    is Long -> item.put("t", "L").put("v", v)
                    is Float -> item.put("t", "F").put("v", v.toDouble())
                    is String -> item.put("t", "S").put("v", v)
                }
                if (item.has("t")) prefsArr.put(item)
            }
        }
        root.put("prefs", prefsArr)

        val filesObj = JSONObject()
        val dataFiles = listOf(LOG_FILE, DEEP_CACHE_FILE, RESISTANCE_FILE, DAILY_USAGE_FILE, LEARNER_FILE)
        dataFiles.forEach { name ->
            val f = File(context.filesDir, name)
            if (f.exists()) {
                filesObj.put(name, f.readText())
            }
        }
        root.put("files", filesObj)
        root.toString(2)
    }

    fun restoreFullBackupJson(context: Context, jsonText: String): Boolean = synchronized(lock) {
        try {
            val root = JSONObject(jsonText)
            if (root.optString("backupFormat") != "my_galaxy_backup_v1") return false

            val editor = prefs(context).edit().clear()
            val prefsArr = root.optJSONArray("prefs") ?: JSONArray()
            for (i in 0 until prefsArr.length()) {
                val item = prefsArr.getJSONObject(i)
                val k = item.optString("k")
                if (k.isBlank()) continue
                when (item.optString("t")) {
                    "B" -> editor.putBoolean(k, item.optBoolean("v"))
                    "I" -> editor.putInt(k, item.optInt("v"))
                    "L" -> editor.putLong(k, item.optLong("v"))
                    "F" -> editor.putFloat(k, item.optDouble("v").toFloat())
                    "S" -> editor.putString(k, item.optString("v"))
                }
            }
            editor.commit()

            val filesObj = root.optJSONObject("files") ?: JSONObject()
            val dataFiles = listOf(LOG_FILE, DEEP_CACHE_FILE, RESISTANCE_FILE, DAILY_USAGE_FILE, LEARNER_FILE)
            dataFiles.forEach { name ->
                val f = File(context.filesDir, name)
                if (filesObj.has(name) && !filesObj.isNull(name)) {
                    f.writeText(filesObj.getString(name))
                } else if (f.exists()) {
                    f.delete()
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun optNullableInt(o: JSONObject, key: String): Int? =
        if (o.has(key) && !o.isNull(key)) o.optInt(key) else null

    private fun optNullableLong(o: JSONObject, key: String): Long? =
        if (o.has(key) && !o.isNull(key)) o.optLong(key) else null

    private fun optNullableFloat(o: JSONObject, key: String): Float? =
        if (o.has(key) && !o.isNull(key)) o.optDouble(key).toFloat() else null

    private fun optNullableString(o: JSONObject, key: String): String? =
        if (o.has(key) && !o.isNull(key)) o.optString(key) else null
}

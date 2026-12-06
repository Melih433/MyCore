package com.melih.mycore.background

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.melih.mycore.R
import com.melih.mycore.data.BatteryRepository
import com.melih.mycore.data.BatteryStorage
import com.melih.mycore.data.IslandPopupType
import com.melih.mycore.data.ResistanceMeasurement
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

class BatteryGuardService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // 1. Sıcaklık koruması durumu
    private var thermalCountdownJob: Job? = null
    private var thermalLiveUpdateJob: Job? = null
    private var overTempSinceMs = 0L
    private var thermalAlertActive = false
    private var thermalNotifDismissedByUser = false

    // 2. Yüksek şarjda uzun bekleme durumu (%80..%100, 1..45 dk)
    private var highChargeCountdownJob: Job? = null
    private var highChargeLiveUpdateJob: Job? = null
    private var highChargeSinceMs = 0L
    private var highChargeAlertActive = false
    private var highChargeNotifDismissedByUser = false

    // 3. Anormal boşta tüketim (ekran kapalıyken drain) durumu
    private var idleStartMs = 0L
    private var idleStartPercent = -1
    private var lastIdleAlertMs = 0L

    private var lastPlugged = false
    private var wasCharging = false
    private var pendingNewChargeSession = false
    private var lastLevel = -1
    private var lastLevelTimestamp = 0L
    private var lastVoltageV = 0f
    private var lastCurrentMa = 0f
    private var lastResSampleMs = 0L

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            handleBatteryUpdate(context, intent)
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val now = System.currentTimeMillis()
            val (pct, plugged, _) = readLiveBatteryQuick()

            when (action) {
                Intent.ACTION_SCREEN_OFF -> {
                    if (!plugged && pct >= 0) {
                        idleStartMs = now
                        idleStartPercent = pct
                    } else {
                        idleStartMs = 0L
                        idleStartPercent = -1
                    }
                }
                Intent.ACTION_SCREEN_ON -> {
                    if (!plugged && pct >= 0) {
                        checkAbnormalIdleDrain(pct, plugged, now)
                    }
                    idleStartMs = 0L
                    idleStartPercent = -1
                }
            }
        }
    }

    private val notifDismissReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_THERMAL_NOTIF_DISMISSED -> {
                    thermalNotifDismissedByUser = true
                    thermalLiveUpdateJob?.cancel()
                    thermalLiveUpdateJob = null
                }
                ACTION_HIGH_CHARGE_NOTIF_DISMISSED -> {
                    highChargeNotifDismissedByUser = true
                    highChargeLiveUpdateJob?.cancel()
                    highChargeLiveUpdateJob = null
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannels()
        startForeground(NOTIF_ID_SERVICE, buildServiceNotification("MyCore pil öğrenme ve koruma aktif"))
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        registerReceiver(
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            }
        )
        ContextCompat.registerReceiver(
            this,
            notifDismissReceiver,
            IntentFilter().apply {
                addAction(ACTION_THERMAL_NOTIF_DISMISSED)
                addAction(ACTION_HIGH_CHARGE_NOTIF_DISMISSED)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        super.onDestroy()
        thermalCountdownJob?.cancel()
        thermalLiveUpdateJob?.cancel()
        highChargeCountdownJob?.cancel()
        highChargeLiveUpdateJob?.cancel()
        serviceScope.cancel()
        try { unregisterReceiver(batteryReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(screenReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(notifDismissReceiver) } catch (_: Exception) {}
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun readLiveBatteryQuick(): Triple<Int, Boolean, Float> {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val plugged = (intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val temp = (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        return Triple(pct, plugged, temp)
    }

    private fun handleBatteryUpdate(context: Context, intent: Intent) {
        val now = System.currentTimeMillis()
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val forceMicro = BatteryStorage.getForceMicro(context)

        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val percent = if (level >= 0 && scale > 0) (level * 100) / scale else 0
        val tempC = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
        val voltageV = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) / 1000f
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val pluggedType = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val plugged = pluggedType != 0
        val isWirelessNow = pluggedType == BatteryManager.BATTERY_PLUGGED_WIRELESS
        val isChargingNow = plugged && status == BatteryManager.BATTERY_STATUS_CHARGING

        val rawI = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val currentMa = BatteryRepository.normalizeCurrentToMa(rawI, forceMicro)
        val watts = abs(voltageV * (currentMa / 1000f))

        // 1. %100'de kalibre edilmiş gerçek kapasite yakalama
        if (percent >= 100) {
            val rawCap = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
            if (rawCap > 0) {
                val measuredMah = BatteryRepository.microToMilli(rawCap.toLong())
                val cachedDeep = BatteryStorage.loadDeepSnapshot(context)
                val healthPct = cachedDeep.healthBsohPercent?.takeIf { it in 50f..100f }
                    ?: cachedDeep.healthAsocPercent?.takeIf { it in 50..100 }?.toFloat()
                val (prevPeak, prevTs) = BatteryStorage.getPeak100Mah(context)
                val isSettledFull = (status == BatteryManager.BATTERY_STATUS_FULL) ||
                    !isChargingNow ||
                    abs(currentMa) <= 300f

                BatteryRepository.calibratePeak100Mah(
                    remainingMah = measuredMah,
                    nominalMah = BatteryStorage.getNominalMah(context),
                    effectiveHealthPercent = healthPct,
                    previousPeak100Mah = prevPeak,
                    previousPeak100Ts = prevTs,
                    isSettledFull = isSettledFull,
                    nowMillis = now
                )?.let { calibrated ->
                    BatteryStorage.savePeak100Mah(context, calibrated, now)
                }
            }
        }

        // 2. Şarj oturumu hafızası + %10'luk şarj öğrenme motoru
        val justPluggedIn = plugged && !lastPlugged && lastLevel != -1
        val justUnplugged = !plugged && lastPlugged && lastLevel != -1
        val justStartedCharging = isChargingNow && !wasCharging

        val cachedDeepForSession = BatteryStorage.loadDeepSnapshot(context)
        val sessionProto = when {
            !plugged -> null
            isWirelessNow -> "Hızlı Kablosuz Şarj"
            !cachedDeepForSession.chargeProtocolLabel.isNullOrBlank() -> cachedDeepForSession.chargeProtocolLabel
            watts >= 28f -> "Süper Hızlı Şarj 2.0"
            watts >= 18f -> "Süper Hızlı Şarj"
            watts >= 11f -> "Hızlı Şarj"
            else -> "Standart Kablolu Şarj"
        }
        BatteryStorage.recordChargeSessionTick(
            context = context,
            isPlugged = plugged,
            isCharging = isChargingNow,
            currentMa = currentMa,
            voltageV = voltageV,
            powerW = watts,
            adapterMaxMa = if (plugged) cachedDeepForSession.maxChargingCurrentMa else null,
            adapterMaxV = if (plugged) cachedDeepForSession.maxChargingVoltageV else null,
            protocolLabel = sessionProto,
            isExactUnplugEvent = justUnplugged,
            nowMillis = now
        )

        if (justPluggedIn) {
            BatteryStorage.recordDailyEvent(context, incrementChargeSession = true, tempCelsius = tempC)
            try {
                context.sendBroadcast(Intent(ACTION_CHARGER_PLUGGED).setPackage(context.packageName))
            } catch (_: Exception) {}
        }

        if (justPluggedIn || justStartedCharging) {
            pendingNewChargeSession = true
            lastLevelTimestamp = now
        }
        if (!plugged) {
            pendingNewChargeSession = false
        } else {
            idleStartMs = 0L
            idleStartPercent = -1
        }

        if (lastLevel != -1 && percent != lastLevel) {
            if (percent < lastLevel) {
                val dropped = (lastLevel - percent).toFloat()
                BatteryStorage.recordDailyEvent(context, dischargedDeltaPercent = dropped, tempCelsius = tempC)
            } else if (isChargingNow && wasCharging && lastLevelTimestamp > 0L) {
                val elapsedMin = (now - lastLevelTimestamp) / 60_000f
                val gained = (percent - lastLevel).toFloat()
                if (elapsedMin in 0.12f..25f && gained in 1f..5f && watts in 1.5f..60f) {
                    val ppm = gained / elapsedMin
                    val bucketLevel = (percent - 1).coerceIn(0, 99)
                    BatteryStorage.recordChargeLearningSample(
                        context = context,
                        levelPercent = bucketLevel,
                        watts = watts,
                        percentPerMinute = ppm,
                        newSessionStarted = pendingNewChargeSession,
                        tempCelsius = tempC
                    )
                    pendingNewChargeSession = false
                }
            }
            lastLevelTimestamp = now
        } else if (lastLevel == -1) {
            lastLevelTimestamp = now
        }

        // 3. Yük / Şarj geçişinde gerçek DC İç Direnç (ΔV / ΔI) yakalama
        if (lastVoltageV > 2.5f &&
            tempC in 10f..45f &&
            (now - lastResSampleMs) >= 60_000L &&
            abs(currentMa - lastCurrentMa) >= 450f
        ) {
            BatteryRepository.computeStepResistanceMohm(lastVoltageV, lastCurrentMa, voltageV, currentMa)?.let { (mohm, dV) ->
                BatteryStorage.appendResistance(
                    context,
                    ResistanceMeasurement(
                        timestampMillis = now,
                        mohm = mohm,
                        tempCelsius = tempC,
                        deltaCurrentMa = abs(currentMa - lastCurrentMa),
                        deltaVoltageMv = dV,
                        source = "Yük Geçişi"
                    )
                )
                lastResSampleMs = now
            }
        }

        // 4A. Sıcaklık Koruması
        evaluateThermalGuard(tempC, now)

        // 4B. Yüksek Şarjda Uzun Bekleme Uyarısı
        evaluateHighChargeWaitGuard(percent, plugged, now)

        // 4C. Anormal Boşta Tüketim Kontrolü
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!pm.isInteractive && !plugged) {
            if (idleStartMs == 0L) {
                idleStartMs = now
                idleStartPercent = percent
            } else {
                checkAbnormalIdleDrain(percent, plugged, now)
            }
        }

        lastPlugged = plugged
        wasCharging = isChargingNow
        lastLevel = percent
        lastVoltageV = voltageV
        lastCurrentMa = currentMa
    }

    private fun evaluateThermalGuard(tempC: Float, now: Long) {
        val thermalCfg = BatteryStorage.getThermalConfig(this)
        if (!thermalCfg.enabled) {
            clearThermalAlertAndReset()
            return
        }

        if (tempC >= thermalCfg.thresholdCelsius) {
            if (overTempSinceMs == 0L) {
                overTempSinceMs = now
            }
            val requiredMs = thermalCfg.durationMinutes * 60_000L
            val sustainedMs = now - overTempSinceMs

            if (!thermalAlertActive) {
                if (sustainedMs >= requiredMs) {
                    triggerThermalAlertAndStartLiveLoop(tempC, thermalCfg.thresholdCelsius, thermalCfg.durationMinutes)
                } else if (thermalCountdownJob?.isActive != true) {
                    val remainingMs = (requiredMs - sustainedMs).coerceAtLeast(500L)
                    thermalCountdownJob = serviceScope.launch {
                        delay(remainingMs + 250L)
                        val (_, _, liveTemp) = readLiveBatteryQuick()
                        withContext(Dispatchers.Main) {
                            evaluateThermalGuard(liveTemp, System.currentTimeMillis())
                        }
                    }
                }
            }
        } else {
            clearThermalAlertAndReset()
        }
    }

    private fun triggerThermalAlertAndStartLiveLoop(tempC: Float, limitC: Int, configuredMin: Int) {
        thermalCountdownJob?.cancel()
        thermalCountdownJob = null
        thermalAlertActive = true
        thermalNotifDismissedByUser = false

        val elapsedMin = ((System.currentTimeMillis() - overTempSinceMs) / 60_000L)
            .toInt()
            .coerceAtLeast(configuredMin)

        BatteryStorage.recordDailyAlert(
            context = applicationContext,
            type = IslandPopupType.THERMAL,
            title = "Yüksek Pil Sıcaklığı",
            badgeText = String.format(Locale.US, "%.1f °C", tempC),
            detail = "$elapsedMin dk boyunca $limitC °C üzerinde seyretti."
        )

        sendThermalWarning(tempC, limitC, elapsedMin, isSilentUpdate = false)

        thermalLiveUpdateJob?.cancel()
        thermalLiveUpdateJob = serviceScope.launch {
            while (isActive && thermalAlertActive) {
                delay(30_000L)
                val cfg = BatteryStorage.getThermalConfig(applicationContext)
                val (_, _, liveTemp) = readLiveBatteryQuick()
                if (!cfg.enabled || liveTemp < cfg.thresholdCelsius) {
                    withContext(Dispatchers.Main) { clearThermalAlertAndReset() }
                    break
                }
                if (thermalNotifDismissedByUser) break
                val currentElapsedMin = ((System.currentTimeMillis() - overTempSinceMs) / 60_000L)
                    .toInt()
                    .coerceAtLeast(cfg.durationMinutes)
                sendThermalWarning(liveTemp, cfg.thresholdCelsius, currentElapsedMin, isSilentUpdate = true)
            }
        }
    }

    private fun clearThermalAlertAndReset() {
        overTempSinceMs = 0L
        thermalAlertActive = false
        thermalNotifDismissedByUser = false
        thermalCountdownJob?.cancel()
        thermalCountdownJob = null
        thermalLiveUpdateJob?.cancel()
        thermalLiveUpdateJob = null
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(NOTIF_ID_ALERT)
        } catch (_: Exception) {}
    }

    private fun evaluateHighChargeWaitGuard(percent: Int, plugged: Boolean, now: Long) {
        val cfg = BatteryStorage.getHighChargeWaitConfig(this)
        if (!cfg.enabled) {
            clearHighChargeAlertAndReset()
            return
        }

        if (plugged && percent >= cfg.thresholdPercent) {
            if (highChargeSinceMs == 0L) {
                highChargeSinceMs = now
            }
            val requiredMs = cfg.waitMinutes * 60_000L
            val sustainedMs = now - highChargeSinceMs

            if (!highChargeAlertActive) {
                if (sustainedMs >= requiredMs) {
                    triggerHighChargeWaitAlert(percent, cfg.thresholdPercent, cfg.waitMinutes)
                } else if (highChargeCountdownJob?.isActive != true) {
                    val remainingMs = (requiredMs - sustainedMs).coerceAtLeast(500L)
                    highChargeCountdownJob = serviceScope.launch {
                        delay(remainingMs + 250L)
                        val (livePct, livePlug, _) = readLiveBatteryQuick()
                        withContext(Dispatchers.Main) {
                            evaluateHighChargeWaitGuard(livePct, livePlug, System.currentTimeMillis())
                        }
                    }
                }
            }
        } else {
            clearHighChargeAlertAndReset()
        }
    }

    private fun triggerHighChargeWaitAlert(percent: Int, thresholdPct: Int, configuredMin: Int) {
        highChargeCountdownJob?.cancel()
        highChargeCountdownJob = null
        highChargeAlertActive = true
        highChargeNotifDismissedByUser = false

        val elapsedMin = ((System.currentTimeMillis() - highChargeSinceMs) / 60_000L)
            .toInt()
            .coerceAtLeast(configuredMin)

        BatteryStorage.recordDailyAlert(
            context = applicationContext,
            type = IslandPopupType.HIGH_CHARGE_WAIT,
            title = "%$thresholdPct+ Şarjda Bekleme",
            badgeText = "%$percent • $elapsedMin dk",
            detail = "Piliniz $elapsedMin dk boyunca %$thresholdPct üzerinde prizde bekledi."
        )

        sendHighChargeWaitNotification(percent, thresholdPct, elapsedMin, isSilentUpdate = false)

        highChargeLiveUpdateJob?.cancel()
        highChargeLiveUpdateJob = serviceScope.launch {
            while (isActive && highChargeAlertActive) {
                delay(60_000L)
                val cfg = BatteryStorage.getHighChargeWaitConfig(applicationContext)
                val (livePct, livePlug, _) = readLiveBatteryQuick()
                if (!cfg.enabled || !livePlug || livePct < cfg.thresholdPercent) {
                    withContext(Dispatchers.Main) { clearHighChargeAlertAndReset() }
                    break
                }
                if (highChargeNotifDismissedByUser) break
                val curMin = ((System.currentTimeMillis() - highChargeSinceMs) / 60_000L)
                    .toInt()
                    .coerceAtLeast(cfg.waitMinutes)
                sendHighChargeWaitNotification(livePct, cfg.thresholdPercent, curMin, isSilentUpdate = true)
            }
        }
    }

    private fun clearHighChargeAlertAndReset() {
        highChargeSinceMs = 0L
        highChargeAlertActive = false
        highChargeNotifDismissedByUser = false
        highChargeCountdownJob?.cancel()
        highChargeCountdownJob = null
        highChargeLiveUpdateJob?.cancel()
        highChargeLiveUpdateJob = null
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(NOTIF_ID_HIGH_CHARGE)
        } catch (_: Exception) {}
    }

    private fun checkAbnormalIdleDrain(currentPercent: Int, plugged: Boolean, now: Long) {
        val cfg = BatteryStorage.getIdleDrainConfig(this)
        if (!cfg.enabled || plugged || idleStartMs <= 0L || idleStartPercent < 0) return

        val elapsedMs = now - idleStartMs
        if (elapsedMs < 30 * 60_000L) return
        if ((now - lastIdleAlertMs) < 90 * 60_000L) return

        val dropped = idleStartPercent - currentPercent
        val elapsedHours = elapsedMs / 3_600_000f
        val ratePerHour = dropped / elapsedHours

        if (dropped >= 3 && ratePerHour >= cfg.thresholdPercentPerHour) {
            lastIdleAlertMs = now
            idleStartMs = now
            idleStartPercent = currentPercent

            val rateStr = String.format(Locale.US, "%.1f", ratePerHour)
            val elapsedMin = (elapsedMs / 60_000L).toInt().coerceAtLeast(30)

            BatteryStorage.recordDailyAlert(
                context = applicationContext,
                type = IslandPopupType.IDLE_DRAIN,
                title = "Anormal Boşta Tüketim",
                badgeText = "%$rateStr/sa",
                detail = "Ekran kapalıyken $elapsedMin dk içinde %$dropped pil tüketildi."
            )
            sendIdleDrainNotification(dropped, elapsedMin, rateStr)
        }
    }

    private fun createChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val guardChannel = NotificationChannel(
            CHANNEL_GUARD,
            "MyCore Pil Koruma Servisi",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = "Sıcaklık koruması, akıllı %10 şarj öğrenme ve iç direnç takibi için sessiz servis"
            setShowBadge(false)
        }
        val alertChannel = NotificationChannel(
            CHANNEL_ALERT,
            "MyCore Pil Uyarıları",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Yüksek sıcaklık, yüksek şarjda bekleme ve anormal boşta tüketim uyarıları"
        }
        nm.createNotificationChannel(guardChannel)
        nm.createNotificationChannel(alertChannel)
    }

    private fun launchPendingIntent(reqCode: Int): PendingIntent? {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName) ?: return null
        return PendingIntent.getActivity(this, reqCode, launchIntent, PendingIntent.FLAG_IMMUTABLE)
    }

    private fun buildServiceNotification(text: String): Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL_GUARD)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("MyCore")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
        launchPendingIntent(0)?.let { builder.setContentIntent(it) }
        return builder.build()
    }

    private fun sendThermalWarning(tempC: Float, limitC: Int, minutes: Int, isSilentUpdate: Boolean) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val deletePi = PendingIntent.getBroadcast(
            this,
            NOTIF_ID_ALERT,
            Intent(ACTION_THERMAL_NOTIF_DISMISSED).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("Yüksek Pil Sıcaklığı: ${String.format(Locale.US, "%.1f °C", tempC)}")
            .setContentText("Piliniz $minutes dakikadır $limitC °C üzerinde. Cihazı serinletmeniz önerilir.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOnlyAlertOnce(true)
            .setSilent(isSilentUpdate)
            .setAutoCancel(true)
            .setDeleteIntent(deletePi)
        launchPendingIntent(1)?.let { builder.setContentIntent(it) }
        nm.notify(NOTIF_ID_ALERT, builder.build())
    }

    private fun sendHighChargeWaitNotification(percent: Int, thresholdPct: Int, minutes: Int, isSilentUpdate: Boolean) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val deletePi = PendingIntent.getBroadcast(
            this,
            NOTIF_ID_HIGH_CHARGE,
            Intent(ACTION_HIGH_CHARGE_NOTIF_DISMISSED).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("Yüksek Şarjda Bekleme: %$percent ($minutes dk)")
            .setContentText("Piliniz $minutes dakikadır %$thresholdPct üzerinde prizde. Prizden çekmeniz pil ömrünü korur.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOnlyAlertOnce(true)
            .setSilent(isSilentUpdate)
            .setAutoCancel(true)
            .setDeleteIntent(deletePi)
        launchPendingIntent(2)?.let { builder.setContentIntent(it) }
        nm.notify(NOTIF_ID_HIGH_CHARGE, builder.build())
    }

    private fun sendIdleDrainNotification(droppedPct: Int, elapsedMin: Int, rateStr: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val builder = NotificationCompat.Builder(this, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("Anormal Boşta Tüketim: %$rateStr/sa")
            .setContentText("Ekran kapalıyken $elapsedMin dk içinde %$droppedPct pil harcandı. Arka plan uygulamalarını kontrol edin.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
        launchPendingIntent(3)?.let { builder.setContentIntent(it) }
        nm.notify(NOTIF_ID_IDLE_DRAIN, builder.build())
    }

    companion object {
        const val ACTION_CHARGER_PLUGGED = "com.melih.mycore.ACTION_CHARGER_PLUGGED"
        const val ACTION_THERMAL_NOTIF_DISMISSED = "com.melih.mycore.ACTION_THERMAL_NOTIF_DISMISSED"
        const val ACTION_HIGH_CHARGE_NOTIF_DISMISSED = "com.melih.mycore.ACTION_HIGH_CHARGE_NOTIF_DISMISSED"
        private const val CHANNEL_GUARD = "mycore_battery_guard"
        private const val CHANNEL_ALERT = "mycore_battery_alerts"
        private const val NOTIF_ID_SERVICE = 401
        private const val NOTIF_ID_ALERT = 402
        private const val NOTIF_ID_HIGH_CHARGE = 404
        private const val NOTIF_ID_IDLE_DRAIN = 405

        fun syncServiceState(context: Context) {
            val thermal = BatteryStorage.getThermalConfig(context)
            val highCharge = BatteryStorage.getHighChargeWaitConfig(context)
            val idleDrain = BatteryStorage.getIdleDrainConfig(context)
            val guardEnabled = BatteryStorage.getGuardServiceEnabled(context) ||
                thermal.enabled ||
                highCharge.enabled ||
                idleDrain.enabled

            val intent = Intent(context, BatteryGuardService::class.java)
            try {
                if (guardEnabled) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(intent)
                    } else {
                        context.startService(intent)
                    }
                } else {
                    context.stopService(intent)
                }
            } catch (_: Exception) {}
        }
    }
}

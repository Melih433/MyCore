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
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.melih.mycore.MainActivity
import com.melih.mycore.data.BatteryRepository
import com.melih.mycore.data.BatteryStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

class BatteryGuardService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null
    private var lastAlertTimeMillis: Long = 0L
    private var lastNotifiedStatusLine: String? = null
    private var receiverRegistered: Boolean = false

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val ctx = context?.applicationContext ?: return
            val action = intent?.action ?: return
            if (action != Intent.ACTION_POWER_CONNECTED && action != Intent.ACTION_POWER_DISCONNECTED) {
                return
            }
            serviceScope.launch {
                try {
                    if (action == Intent.ACTION_POWER_CONNECTED) {
                        BatteryStorage.recordChargeSessionTick(
                            context = ctx,
                            isPlugged = true,
                            isCharging = true,
                            currentMa = 0f,
                            voltageV = 0f,
                            powerW = 0f,
                            isExactUnplugEvent = false
                        )
                    } else {
                        BatteryStorage.recordChargeSessionTick(
                            context = ctx,
                            isPlugged = false,
                            isCharging = false,
                            currentMa = 0f,
                            voltageV = 0f,
                            powerW = 0f,
                            isExactUnplugEvent = true
                        )
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
        startForeground(FOREGROUND_NOTIFICATION_ID, buildForegroundNotification("Termal ve şarj koruması aktif"))
        registerPowerReceiverSafely()
        startMonitoringLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannels()
        if (!BatteryStorage.isThermalGuardEnabled(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        monitorJob?.cancel()
        serviceScope.cancel()
        unregisterPowerReceiverSafely()
        super.onDestroy()
    }

    private fun registerPowerReceiverSafely() {
        if (receiverRegistered) return
        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
            }
            ContextCompat.registerReceiver(
                this,
                powerReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiverRegistered = true
        } catch (_: Exception) {
            receiverRegistered = false
        }
    }

    private fun unregisterPowerReceiverSafely() {
        if (!receiverRegistered) return
        try {
            unregisterReceiver(powerReceiver)
        } catch (_: Exception) {
        } finally {
            receiverRegistered = false
        }
    }

    private fun startMonitoringLoop() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            while (isActive) {
                try {
                    checkThermalAndSession()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                }
                delay(MONITOR_INTERVAL_MS)
            }
        }
    }

    private fun checkThermalAndSession() {
        if (!BatteryStorage.isThermalGuardEnabled(this)) {
            stopSelf()
            return
        }

        val inputs = BatteryStorage.buildRepositoryInputs(this)
        val snap = BatteryRepository.collectSnapshot(
            context = this,
            liveDump = null,
            inputs = inputs,
            sourceLabel = "Koruma",
            onNewPeak100Detected = { mah, ts -> BatteryStorage.savePeak100Mah(this, mah, ts) }
        )

        BatteryStorage.recordChargeSessionTick(
            context = this,
            isPlugged = snap.isPlugged,
            isCharging = snap.isCharging,
            currentMa = snap.currentNowMa,
            voltageV = snap.voltageVolts,
            powerW = snap.powerWatts,
            levelPercent = snap.levelPercent,
            protocolLabel = snap.chargeProtocolDisplay,
            isExactUnplugEvent = false
        )

        val thresholdC = BatteryStorage.getThermalThresholdCelsius(this)
        val cooldownMs = BatteryStorage.getThermalCooldownMinutes(this) * 60_000L
        val now = System.currentTimeMillis()

        val statusLine = String.format(
            Locale.US,
            "Pil %%%d • %.1f°C • %.1f W",
            snap.levelPercent,
            snap.tempCelsius,
            snap.powerWatts
        )
        if (statusLine != lastNotifiedStatusLine) {
            lastNotifiedStatusLine = statusLine
            updateForegroundNotification(statusLine)
        }

        if (snap.tempCelsius >= thresholdC && (now - lastAlertTimeMillis) >= cooldownMs) {
            lastAlertTimeMillis = now
            postThermalAlert(tempC = snap.tempCelsius, thresholdC = thresholdC, levelPercent = snap.levelPercent)
        }
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        try {
            val fgChannel = NotificationChannel(
                CHANNEL_FOREGROUND_ID,
                "MyCore Pil Koruma Servisi",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Arka planda pil sıcaklığı ve şarj oturumu takibi"
            }

            val alertChannel = NotificationChannel(
                CHANNEL_ALERT_ID,
                "MyCore Termal Uyarıları",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Pil sıcaklığı belirlenen eşiği aştığında uyarı verir"
            }

            nm.createNotificationChannel(fgChannel)
            nm.createNotificationChannel(alertChannel)
        } catch (_: Exception) {
        }
    }

    private fun buildForegroundNotification(text: String): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_FOREGROUND_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
            .setContentTitle("MyCore Koruma Aktif")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pi)
            .build()
    }

    private fun updateForegroundNotification(text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        try {
            nm.notify(FOREGROUND_NOTIFICATION_ID, buildForegroundNotification(text))
        } catch (_: Exception) {
        }
    }

    private fun postThermalAlert(tempC: Float, thresholdC: Float, levelPercent: Int) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val intent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            this,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val body = String.format(
            Locale.US,
            "Pil sıcaklığı %.1f°C seviyesine ulaştı (Eşik: %.1f°C, Pil: %%%d).",
            tempC,
            thresholdC,
            levelPercent
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ALERT_ID)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("Termal Eşik Aşıldı")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        try {
            nm.notify(ALERT_NOTIFICATION_ID, notif)
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val CHANNEL_FOREGROUND_ID = "mycore_guard_fg"
        private const val CHANNEL_ALERT_ID = "mycore_thermal_alert"
        private const val FOREGROUND_NOTIFICATION_ID = 2101
        private const val ALERT_NOTIFICATION_ID = 2102
        private const val MONITOR_INTERVAL_MS = 20_000L

        fun syncServiceState(context: Context) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, BatteryGuardService::class.java)
            try {
                if (BatteryStorage.isThermalGuardEnabled(appCtx)) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        appCtx.startForegroundService(intent)
                    } else {
                        appCtx.startService(intent)
                    }
                } else {
                    appCtx.stopService(intent)
                }
            } catch (_: Exception) {
            }
        }
    }
}

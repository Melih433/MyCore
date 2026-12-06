package com.melih.mycore.background

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.IBinder
import android.os.PowerManager
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.melih.mycore.IShellService
import com.melih.mycore.data.BatteryLogEntry
import com.melih.mycore.data.BatteryRepository
import com.melih.mycore.data.BatteryStorage
import com.melih.mycore.data.IntervalConfig
import com.melih.mycore.data.NightResistanceConfig
import com.melih.mycore.data.ResistanceMeasurement
import com.melih.mycore.data.TimeUnitOption
import com.melih.mycore.shizuku.ShellService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.sin

object WidgetBroadcastHelper {
    const val ACTION_WIDGET_REFRESH = "com.melih.mycore.ACTION_WIDGET_REFRESH"

    fun requestRefresh(context: Context) {
        try {
            val intent = Intent(ACTION_WIDGET_REFRESH).setPackage(context.packageName)
            context.sendBroadcast(intent)
        } catch (_: Exception) {}
    }
}

class BatteryLogWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val now = System.currentTimeMillis()
        val dump = ShizukuSilentHelper.fetchFilteredDump(applicationContext)
        val inputs = BatteryStorage.buildRepositoryInputs(applicationContext)
        val info = BatteryRepository.collectSnapshot(
            context = applicationContext,
            liveDump = dump,
            inputs = inputs,
            sourceLabel = "Otomatik",
            onNewPeak100Detected = { mah, ts -> BatteryStorage.savePeak100Mah(applicationContext, mah, ts) }
        )

        if (info.shizukuLiveConnected) {
            BatteryStorage.saveDeepSnapshot(applicationContext, info.deepData)
        }

        val entry = BatteryLogEntry(
            timestampMillis = now,
            triggerType = "Otomatik",
            shizukuSuccess = info.shizukuLiveConnected,
            levelPercent = info.levelPercent,
            tempCelsius = info.tempCelsius,
            voltageVolts = info.voltageVolts,
            currentNowMa = info.currentNowMa,
            healthAsocPercent = info.deepData.healthAsocPercent,
            healthBsohPercent = info.deepData.healthBsohPercent,
            cycleCount = info.deepData.cycleCount,
            recordMaxTempC = info.deepData.recordMaxTempC,
            recordMaxCurrentMa = info.deepData.recordMaxCurrentMa,
            fullWaitMinutes = info.deepData.fullWaitRawMinutes,
            resistanceMohm = info.nightAverageResistanceMohm ?: info.measuredResistanceMohm ?: info.modelResistanceMohm
        )

        BatteryStorage.appendEntry(applicationContext, entry)
        BatteryStorage.saveLastAutoLogMillis(applicationContext, now)
        BatteryStorage.recordDailyEvent(applicationContext, tempCelsius = info.tempCelsius)

        val bgCfg = BatteryStorage.getBgConfig(applicationContext)
        if (bgCfg.enabled) {
            val mins = bgCfg.toMinutesRoundedUp().coerceAtLeast(WorkSchedulers.MIN_BG_MINUTES)
            BatteryStorage.saveNextAutoLogMillis(applicationContext, now + mins * 60_000L)
        }

        WidgetBroadcastHelper.requestRefresh(applicationContext)
        return Result.success()
    }
}

/**
 * Gece 03:00 - 06:00 arası ekran kapalı, şarjda değil, pil serin (18-27°C)
 * ve akım/voltaj tamamen dinlenmiş (<=220 mA, stabil) durumdayken gerçek DC iç direnç (ΔV / ΔI) ölçer.
 */
class NightResistanceWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val cfg = BatteryStorage.getNightResConfig(applicationContext)
        if (!cfg.enabled) return Result.success()

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val inWindow = if (cfg.startHour <= cfg.endHour) {
            hour in cfg.startHour..cfg.endHour
        } else {
            hour >= cfg.startHour || hour <= cfg.endHour
        }
        if (!inWindow) return Result.success()

        val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (pm.isInteractive) return Result.success()

        val batteryIntent = applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        if (plugged != 0) return Result.success()

        val recentNight = BatteryStorage.readResistances(applicationContext)
            .firstOrNull { it.source == "Gece Dinlenme" }
        if (recentNight != null && (System.currentTimeMillis() - recentNight.timestampMillis) < 50L * 60_000L) {
            return Result.success()
        }

        val sample = ResistancePulseSampler.runControlledPulse(
            context = applicationContext,
            sourceLabel = "Gece Dinlenme",
            requireCoolTemp = true,
            requireRested = true
        )
        if (sample != null) {
            BatteryStorage.appendResistance(applicationContext, sample)
            WidgetBroadcastHelper.requestRefresh(applicationContext)
        }
        return Result.success()
    }
}

object ResistancePulseSampler {
    suspend fun runControlledPulse(
        context: Context,
        sourceLabel: String,
        requireCoolTemp: Boolean,
        requireRested: Boolean = false
    ): ResistanceMeasurement? = withContext(Dispatchers.Default) {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val forceMicro = BatteryStorage.getForceMicro(context)

        fun readVI(): Triple<Float, Float, Float> {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val vMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
            val tRaw = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 250) ?: 250
            val rawI = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            val iMa = BatteryRepository.normalizeCurrentToMa(rawI, forceMicro)
            return Triple(vMv / 1000f, iMa, tRaw / 10f)
        }

        val vSamples = mutableListOf<Float>()
        val iSamples = mutableListOf<Float>()
        val tSamples = mutableListOf<Float>()
        val baseDelayMs = if (requireRested) 300L else 150L

        repeat(3) { idx ->
            if (idx > 0) delay(baseDelayMs)
            val (v, i, t) = readVI()
            vSamples.add(v)
            iSamples.add(i)
            tSamples.add(t)
        }

        val v1 = vSamples.average().toFloat()
        val i1 = iSamples.average().toFloat()
        val temp1 = tSamples.average().toFloat()

        if (v1 < 2.5f) return@withContext null

        if (requireCoolTemp && (temp1 < 18f || temp1 > 27f)) {
            return@withContext null
        }

        if (requireRested) {
            val maxV = vSamples.maxOrNull() ?: v1
            val minV = vSamples.minOrNull() ?: v1
            val maxI = iSamples.maxOrNull() ?: i1
            val minI = iSamples.minOrNull() ?: i1

            val vSpreadMv = (maxV - minV) * 1000f
            val iSpreadMa = maxI - minI

            if (abs(i1) > 220f || vSpreadMv > 15f || iSpreadMa > 80f) {
                return@withContext null
            }
        }

        var bestDeltaI = 0f
        var bestV2 = v1
        var bestI2 = i1
        var bestTemp2 = temp1

        coroutineScope {
            val loadEndTime = System.currentTimeMillis() + 1850L
            val workers = List(2) { workerIdx ->
                launch(Dispatchers.Default) {
                    var acc = workerIdx.toDouble()
                    while (isActive && System.currentTimeMillis() < loadEndTime) {
                        for (k in 1..10_000) {
                            acc += sin(k.toDouble() + acc * 0.0001)
                        }
                    }
                    if (acc.isNaN()) Unit
                }
            }

            val sampleDelays = listOf(800L, 450L, 450L)
            for (waitMs in sampleDelays) {
                delay(waitMs)
                val (sv, si, st) = readVI()
                val dI = abs(si - i1)
                if (dI > bestDeltaI) {
                    bestDeltaI = dI
                    bestV2 = sv
                    bestI2 = si
                    bestTemp2 = st
                }
            }

            workers.forEach { it.cancel() }
        }

        val computed = BatteryRepository.computeStepResistanceMohm(v1, i1, bestV2, bestI2)
            ?: return@withContext null

        ResistanceMeasurement(
            timestampMillis = System.currentTimeMillis(),
            mohm = computed.first,
            tempCelsius = bestTemp2,
            deltaCurrentMa = abs(bestI2 - i1),
            deltaVoltageMv = computed.second,
            source = sourceLabel
        )
    }
}

object ShizukuSilentHelper {
    suspend fun fetchFilteredDump(context: Context): String? {
        return fetchDumpAndForeground(context).first
    }

    suspend fun fetchDumpAndForeground(context: Context): Pair<String?, String?> {
        val binderReady = waitForBinder(2500L)
        if (!binderReady) return null to null

        val hasPerm = try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }
        if (!hasPerm) return null to null

        val userServiceArgs = Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ShellService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("mycore_bg_v2")
            .debuggable(false)
            .version(2)

        return withTimeoutOrNull(4500L) {
            suspendCancellableCoroutine<Pair<String?, String?>> { cont ->
                val connection = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                        var dump: String? = null
                        var fgPkg: String? = null
                        try {
                            if (binder != null && binder.pingBinder()) {
                                val service = IShellService.Stub.asInterface(binder)
                                dump = try { service.getFilteredBatteryDump() } catch (_: Exception) { null }
                                fgPkg = try { service.getForegroundPackage() } catch (_: Exception) { null }
                            }
                        } catch (_: Exception) {
                        } finally {
                            try {
                                Shizuku.unbindUserService(userServiceArgs, this, true)
                            } catch (_: Exception) {}
                        }
                        if (cont.isActive) cont.resume(dump to fgPkg)
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        if (cont.isActive) cont.resume(null to null)
                    }
                }

                cont.invokeOnCancellation {
                    try {
                        Shizuku.unbindUserService(userServiceArgs, connection, true)
                    } catch (_: Exception) {}
                }

                try {
                    Shizuku.bindUserService(userServiceArgs, connection)
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(null to null)
                }
            }
        } ?: (null to null)
    }

    private suspend fun waitForBinder(timeoutMs: Long): Boolean {
        if (Shizuku.pingBinder()) return true
        return withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Boolean> { cont ->
                    val listener = object : Shizuku.OnBinderReceivedListener {
                        override fun onBinderReceived() {
                            Shizuku.removeBinderReceivedListener(this)
                            if (cont.isActive) cont.resume(Shizuku.pingBinder())
                        }
                    }
                    cont.invokeOnCancellation { Shizuku.removeBinderReceivedListener(listener) }
                    Shizuku.addBinderReceivedListenerSticky(listener)
                }
            }
        } ?: false
    }
}

data class ScheduleApplyResult(
    val effectiveConfig: IntervalConfig,
    val clampedToMinimum: Boolean,
    val nextRunMillis: Long
)

object WorkSchedulers {
    private const val LOG_WORK_NAME = "mycore_pil_auto_logger_v1"
    private const val NIGHT_RES_WORK_NAME = "mycore_pil_night_resistance_v1"
    const val MIN_BG_MINUTES = 15L

    fun applyAutoLogSchedule(context: Context, requested: IntervalConfig): ScheduleApplyResult {
        val wm = WorkManager.getInstance(context)
        if (!requested.enabled) {
            BatteryStorage.saveBgConfig(context, requested)
            BatteryStorage.saveNextAutoLogMillis(context, 0L)
            wm.cancelUniqueWork(LOG_WORK_NAME)
            return ScheduleApplyResult(requested, false, 0L)
        }

        val requestedMin = requested.toMinutesRoundedUp()
        val clamped = requestedMin < MIN_BG_MINUTES
        val effective = if (clamped) {
            IntervalConfig(true, MIN_BG_MINUTES.toInt(), TimeUnitOption.MINUTES)
        } else requested

        val effectiveMin = effective.toMinutesRoundedUp().coerceAtLeast(MIN_BG_MINUTES)
        BatteryStorage.saveBgConfig(context, effective)
        val nextRun = System.currentTimeMillis() + effectiveMin * 60_000L
        BatteryStorage.saveNextAutoLogMillis(context, nextRun)

        val req = PeriodicWorkRequestBuilder<BatteryLogWorker>(effectiveMin, TimeUnit.MINUTES)
            .setInitialDelay(effectiveMin, TimeUnit.MINUTES)
            .build()

        wm.enqueueUniquePeriodicWork(
            LOG_WORK_NAME,
            ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,
            req
        )
        return ScheduleApplyResult(effective, clamped, nextRun)
    }

    fun applyNightResistanceSchedule(context: Context, cfg: NightResistanceConfig) {
        BatteryStorage.saveNightResConfig(context, cfg)
        val wm = WorkManager.getInstance(context)
        if (!cfg.enabled) {
            wm.cancelUniqueWork(NIGHT_RES_WORK_NAME)
            return
        }
        val req = PeriodicWorkRequestBuilder<NightResistanceWorker>(1, TimeUnit.HOURS).build()
        wm.enqueueUniquePeriodicWork(
            NIGHT_RES_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            req
        )
    }
}

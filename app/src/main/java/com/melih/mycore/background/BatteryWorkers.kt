package com.melih.mycore.background

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.melih.mycore.data.BatteryLogEntry
import com.melih.mycore.data.BatteryRepository
import com.melih.mycore.data.BatteryStorage
import com.melih.mycore.data.NightResistanceConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.concurrent.TimeUnit

class AutoBatteryLogWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            if (!BatteryStorage.isAutoLogEnabled(applicationContext)) {
                return@withContext Result.success()
            }
            val inputs = BatteryStorage.buildRepositoryInputs(applicationContext)
            val snap = BatteryRepository.collectSnapshot(
                context = applicationContext,
                liveDump = null,
                inputs = inputs,
                sourceLabel = "OtoKayıt",
                onNewPeak100Detected = { mah, ts -> BatteryStorage.savePeak100Mah(applicationContext, mah, ts) }
            )

            val entry = BatteryLogEntry(
                timestampMillis = snap.timestampMillis,
                triggerType = "Otomatik",
                shizukuSuccess = snap.shizukuLiveConnected,
                levelPercent = snap.levelPercent,
                tempCelsius = snap.tempCelsius,
                voltageVolts = snap.voltageVolts,
                currentNowMa = snap.currentNowMa,
                healthAsocPercent = snap.deepData.healthAsocPercent,
                healthBsohPercent = snap.deepData.healthBsohPercent,
                cycleCount = snap.deepData.cycleCount,
                recordMaxTempC = snap.deepData.recordMaxTempC,
                recordMaxCurrentMa = snap.deepData.recordMaxCurrentMa,
                fullWaitMinutes = snap.deepData.fullWaitRawMinutes,
                resistanceMohm = snap.nightAverageResistanceMohm
                    ?: snap.measuredResistanceMohm
                    ?: snap.modelResistanceMohm
            )
            BatteryStorage.appendEntry(applicationContext, entry)
            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

class NightResistanceSampleWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val cfg = BatteryStorage.getNightResConfig(applicationContext)
            if (!cfg.enabled || !isWithinNightWindow(cfg)) {
                return@withContext Result.success()
            }

            val inputs = BatteryStorage.buildRepositoryInputs(applicationContext)
            val snap = BatteryRepository.collectSnapshot(
                context = applicationContext,
                liveDump = null,
                inputs = inputs,
                sourceLabel = "GeceDirenç",
                onNewPeak100Detected = { mah, ts -> BatteryStorage.savePeak100Mah(applicationContext, mah, ts) }
            )

            val sampleMohm = snap.measuredResistanceMohm ?: snap.modelResistanceMohm
            if (sampleMohm != null) {
                BatteryStorage.appendNightResistanceSample(applicationContext, sampleMohm)
            }
            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun isWithinNightWindow(cfg: NightResistanceConfig): Boolean {
        val now = Calendar.getInstance()
        val curMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val startMin = cfg.startHour * 60 + cfg.startMinute
        val endMin = cfg.endHour * 60 + cfg.endMinute

        return if (startMin <= endMin) {
            curMin in startMin..endMin
        } else {
            curMin >= startMin || curMin <= endMin
        }
    }
}

object WorkSchedulers {
    private const val AUTO_LOG_WORK_NAME = "mycore_auto_battery_log_work"
    private const val NIGHT_RES_WORK_NAME = "mycore_night_resistance_work"
    private const val MIN_PERIOD_MINUTES = 15L

    fun syncAutoLogSchedule(context: Context) {
        val appCtx = context.applicationContext
        val wm = WorkManager.getInstance(appCtx)
        if (!BatteryStorage.isAutoLogEnabled(appCtx)) {
            wm.cancelUniqueWork(AUTO_LOG_WORK_NAME)
            return
        }
        val intervalMin = BatteryStorage.getAutoLogIntervalMinutes(appCtx).coerceAtLeast(15).toLong()
        val request = PeriodicWorkRequestBuilder<AutoBatteryLogWorker>(intervalMin, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, MIN_PERIOD_MINUTES, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(
            AUTO_LOG_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun applyNightResistanceSchedule(context: Context, config: NightResistanceConfig) {
        val appCtx = context.applicationContext
        BatteryStorage.saveNightResConfig(appCtx, config)
        val wm = WorkManager.getInstance(appCtx)
        if (!config.enabled) {
            wm.cancelUniqueWork(NIGHT_RES_WORK_NAME)
            return
        }
        val intervalMin = config.intervalMinutes.coerceAtLeast(15).toLong()
        val request = PeriodicWorkRequestBuilder<NightResistanceSampleWorker>(intervalMin, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, MIN_PERIOD_MINUTES, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(
            NIGHT_RES_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }
}

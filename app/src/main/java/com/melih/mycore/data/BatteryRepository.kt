package com.melih.mycore.data

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp

data class RepositoryInputs(
    val cachedDeep: DeepBatterySnapshot = DeepBatterySnapshot(),
    val forceMicroToMilli: Boolean = false,
    val fullWaitInSeconds: Boolean = false,
    val nominalMah: Int = 4855,
    val peak100Mah: Float = 0f,
    val manualFirstUseDate: String = "",
    val resistanceSamples: List<ResistanceMeasurement> = emptyList(),
    val learnerProfile: ChargeLearnerProfile = ChargeLearnerProfile(),
    val labsConfig: LabsConfig = LabsConfig(),
    val peak100TimestampMillis: Long = 0L,
    val deviceProfile: DeviceProfile = DeviceProfile.S24_ULTRA,
    val lastChargeSession: LastChargeSession = LastChargeSession()
)

object BatteryRepository {

    private val INT_REGEX = Regex("-?\\d+")
    private val FLOAT_REGEX = Regex("-?\\d+(?:\\.\\d+)?")
    private val DATE_8_REGEX = Regex("(20[1-3][0-9]{5})")

    @Volatile
    private var smoothedDischargeMa: Float = 0f

    @Volatile
    private var lastDischargeSampleMs: Long = 0L

    fun microToMilli(rawMicroValue: Long): Float = rawMicroValue / 1000f

    fun normalizeCurrentToMa(rawValue: Int, forceMicroToMilli: Boolean = false): Float {
        if (rawValue == Int.MIN_VALUE) return 0f
        return if (forceMicroToMilli || abs(rawValue) > 20_000) {
            rawValue / 1000f
        } else {
            rawValue.toFloat()
        }
    }

    fun computeCalibratedRemainingMah(
        remainingMah: Float,
        levelPercent: Int,
        nominalMah: Int,
        estimatedFullCapacityMah: Float
    ): Float {
        val pct = levelPercent.coerceIn(0, 100) / 100f
        val estFull = estimatedFullCapacityMah.coerceAtLeast(1000f)
        if (remainingMah <= 50f) {
            return estFull * pct
        }
        val nomF = nominalMah.toFloat().coerceAtLeast(1000f)
        val estExpected = estFull * pct
        val nomExpected = nomF * pct
        return if (abs(remainingMah - estExpected) <= abs(remainingMah - nomExpected)) {
            remainingMah.coerceIn(0f, estFull)
        } else {
            (remainingMah * (estFull / nomF)).coerceIn(0f, estFull)
        }
    }

    private fun cleanBrackets(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().removePrefix("[").removeSuffix("]").trim()
        return cleaned.ifBlank { null }
    }

    private fun parseIntClean(raw: String?): Int? {
        val cleaned = cleanBrackets(raw) ?: return null
        return cleaned.toIntOrNull() ?: INT_REGEX.find(cleaned)?.value?.toIntOrNull()
    }

    private fun parseLongClean(raw: String?): Long? {
        val cleaned = cleanBrackets(raw) ?: return null
        return cleaned.toLongOrNull() ?: INT_REGEX.find(cleaned)?.value?.toLongOrNull()
    }

    private fun parseFloatClean(raw: String?): Float? {
        val cleaned = cleanBrackets(raw) ?: return null
        return cleaned.toFloatOrNull() ?: FLOAT_REGEX.find(cleaned)?.value?.toFloatOrNull()
    }

    private fun extract8DigitDate(raw: String?): String? {
        val cleaned = cleanBrackets(raw) ?: return null
        return DATE_8_REGEX.find(cleaned)?.groupValues?.getOrNull(1)
    }

    fun parseDeepDump(
        dumpsysOutput: String?,
        sourceLabel: String,
        fullWaitInSeconds: Boolean = false,
        timestampMillis: Long = System.currentTimeMillis()
    ): DeepBatterySnapshot? {
        if (dumpsysOutput.isNullOrBlank() || dumpsysOutput.startsWith("ERROR:")) return null
        val map = parseKeyValues(dumpsysOutput)

        val asoc = parseIntClean(map["msavedbatteryasoc"])
            ?: Regex("AsocData\\s+efisValue\\s*:\\s*(\\d+)", RegexOption.IGNORE_CASE)
                .find(dumpsysOutput)?.groupValues?.getOrNull(1)?.toIntOrNull()

        val bsoh = parseFloatClean(map["msavedbatterybsoh"])

        val rawUsage = parseFloatClean(map["msavedbatteryusage"])
            ?: Regex("DischargeLevelData\\s+efisValue\\s*:\\s*(\\d+)", RegexOption.IGNORE_CASE)
                .find(dumpsysOutput)?.groupValues?.getOrNull(1)?.toFloatOrNull()
        val cycles = rawUsage?.div(100f)

        val maxTempC = parseFloatClean(map["msavedbatterymaxtemp"])?.div(10f)
        val maxRecordCurrentMa = parseIntClean(map["msavedbatterymaxcurrent"])?.let {
            normalizeCurrentToMa(it, forceMicroToMilli = false)
        }
        val maxChargeMa = parseLongClean(map["max charging current"])?.takeIf { it > 0L }?.let {
            if (it > 20_000) microToMilli(it) else it.toFloat()
        }
        val maxChargeV = parseLongClean(map["max charging voltage"])?.takeIf { it > 0L }?.let {
            if (it > 100_000) it / 1_000_000f else it / 1000f
        }

        val rawFullWait = parseLongClean(map["msavedfullstatusduration"])
            ?: parseLongClean(map["msavedfullstatususage"])
            ?: parseLongClean(map["mfullstatususage"])
            ?: parseLongClean(map["full status usage"])
            ?: parseLongClean(map["fullstatusduration"])
            ?: Regex("FullStatusUsageData\\s+efisValue\\s*:\\s*(\\d+)", RegexOption.IGNORE_CASE)
                .find(dumpsysOutput)?.groupValues?.getOrNull(1)?.toLongOrNull()
        val fullWaitMinutes = rawFullWait?.let { if (fullWaitInSeconds) it / 60L else it }

        val protocol = detectProtocolFromDump(map, maxChargeV, maxChargeMa)

        val firstUse = extract8DigitDate(map["battery firstusedate"])
            ?: extract8DigitDate(map["first_use_sys"])
            ?: extract8DigitDate(map["first_use_ps"])
            ?: extract8DigitDate(map["prop_first_use"])
            ?: extract8DigitDate(map["batteryfirstusedate"])
            ?: extract8DigitDate(map["mbatteryfirstusedate"])
            ?: extractFirstUseFromDump(dumpsysOutput)

        val mfgDate = extract8DigitDate(map["mfg_date_sys"])
            ?: extract8DigitDate(map["mfg_date_ps"])
            ?: extract8DigitDate(map["manufacture date"])
            ?: extract8DigitDate(map["llb man"])
            ?: extract8DigitDate(map["llb cal"])
            ?: extractManfFromLlb(dumpsysOutput)

        return DeepBatterySnapshot(
            timestampMillis = timestampMillis,
            sourceLabel = sourceLabel,
            healthAsocPercent = asoc,
            healthBsohPercent = bsoh,
            cycleCount = cycles,
            maxChargingCurrentMa = maxChargeMa,
            maxChargingVoltageV = maxChargeV,
            recordMaxTempC = maxTempC,
            recordMaxCurrentMa = maxRecordCurrentMa,
            fullWaitRawMinutes = fullWaitMinutes,
            chargeProtocolLabel = protocol,
            firstUseDateStr = firstUse,
            manufactureDateStr = mfgDate,
            filteredDump = dumpsysOutput
        )
    }

    private fun detectProtocolFromDump(
        map: Map<String, String>,
        maxV: Float?,
        maxMa: Float?
    ): String? {
        val direct = map["direct charging"]?.equals("true", ignoreCase = true) == true
        val chargeType = map["charge type"]
        val maxPowerW = if (maxV != null && maxMa != null) maxV * (maxMa / 1000f) else 0f

        return when {
            direct && maxPowerW >= 35f -> "Süper Hızlı Şarj 2.0 (45W PPS)"
            direct || maxPowerW >= 22f -> "Süper Hızlı Şarj (25W PPS)"
            maxPowerW >= 13f -> "Hızlı Şarj (15W)"
            !chargeType.isNullOrBlank() && chargeType != "0" -> "Şarj Modu #$chargeType"
            else -> null
        }
    }

    private fun extractFirstUseFromDump(dump: String): String? {
        val firstUseRegex = Regex("(?:FIRST\\s*USE|FirstUseDate)[^0-9]*(20[1-3][0-9]{5})", RegexOption.IGNORE_CASE)
        firstUseRegex.find(dump)?.groupValues?.getOrNull(1)?.let { return it }
        val calRegex = Regex("LLB\\s*CAL[^0-9]*(20[1-3][0-9]{5})", RegexOption.IGNORE_CASE)
        return calRegex.find(dump)?.groupValues?.getOrNull(1)
    }

    private fun extractManfFromLlb(dump: String): String? {
        val manRegex = Regex("(?:MANF|LLB\\s*MAN)[^0-9\\n]*(20[1-3][0-9]{5})", RegexOption.IGNORE_CASE)
        manRegex.find(dump)?.groupValues?.getOrNull(1)?.let { return it }
        val calRegex = Regex("LLB\\s*CAL[^0-9\\n]*(20[1-3][0-9]{5})", RegexOption.IGNORE_CASE)
        return calRegex.find(dump)?.groupValues?.getOrNull(1)
    }

    fun calibratePeak100Mah(
        remainingMah: Float,
        nominalMah: Int,
        effectiveHealthPercent: Float?,
        previousPeak100Mah: Float,
        previousPeak100Ts: Long,
        isSettledFull: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): Float? {
        if (remainingMah <= 1500f) return null
        val nominalF = nominalMah.toFloat()
        val healthBasedMah = effectiveHealthPercent?.takeIf { it in 50f..100f }?.let {
            nominalF * (it / 100f)
        }

        val normalizedMeasured100 = when {
            healthBasedMah != null && effectiveHealthPercent != null &&
                effectiveHealthPercent < 100f && remainingMah > nominalF -> {
                (remainingMah * (effectiveHealthPercent / 100f))
                    .coerceIn(healthBasedMah * 0.90f, nominalF)
            }
            else -> remainingMah.coerceIn(nominalF * 0.50f, nominalF * 1.03f)
        }

        val isFirstCapture = previousPeak100Mah <= 0f
        val isNewChargeSession = (nowMillis - previousPeak100Ts) > 30L * 60L * 1000L

        return when {
            isFirstCapture -> normalizedMeasured100
            !isNewChargeSession && normalizedMeasured100 > previousPeak100Mah + 5f -> {
                normalizedMeasured100
            }
            isNewChargeSession && isSettledFull -> {
                (previousPeak100Mah * 0.65f) + (normalizedMeasured100 * 0.35f)
            }
            else -> null
        }
    }

    fun estimateModelResistanceMohm(
        asocPercent: Int?,
        cycleCount: Float?,
        ageYears: Float?,
        tempCelsius: Float,
        baseResistance25C: Float = 58f
    ): Float {
        val healthLoss = (100 - (asocPercent ?: 93)).coerceIn(0, 50)
        val cycles = (cycleCount ?: 0f).coerceIn(0f, 3000f)
        val years = (ageYears ?: 0f).coerceIn(0f, 10f)

        val agingIncrement = (healthLoss * 2.1f) + (cycles * 0.018f) + (years * 4.5f)
        val rAt25 = baseResistance25C + agingIncrement

        val tempDelta = 25f - tempCelsius.coerceIn(5f, 50f)
        val thermalFactor = exp(0.022 * tempDelta).toFloat().coerceIn(0.75f, 2.2f)

        return (rAt25 * thermalFactor).coerceIn(40f, 320f)
    }

    fun computeStepResistanceMohm(
        v1Volts: Float,
        i1Ma: Float,
        v2Volts: Float,
        i2Ma: Float
    ): Pair<Float, Float>? {
        val deltaI = abs(i2Ma - i1Ma)
        val deltaVMv = abs(v2Volts - v1Volts) * 1000f
        if (deltaI < 150f || deltaVMv < 3f) return null
        val mohm = (deltaVMv / deltaI) * 1000f
        if (mohm !in 20f..350f) return null
        return mohm to deltaVMv
    }

    fun computeSmartEta(
        learner: ChargeLearnerProfile,
        levelPercent: Int,
        isCharging: Boolean,
        isBypassActive: Boolean,
        currentNowMa: Float,
        currentAvgMa: Float,
        powerWatts: Float,
        remainingMah: Float,
        fullCapacityMah: Float,
        tempCelsius: Float = 30f,
        healthPercent: Float? = null,
        cycleCount: Float? = null,
        ageYears: Float? = null
    ): String {
        if (isBypassActive) {
            smoothedDischargeMa = 0f
            lastDischargeSampleMs = 0L
            return "Prizden besleniyor (Bypass)"
        }

        if (isCharging) {
            smoothedDischargeMa = 0f
            lastDischargeSampleMs = 0L
            if (levelPercent >= 100) return "Tam dolu"
            val bucketMap = learner.buckets.associateBy { it.bucketIndex }

            val currentBucketIdx = (levelPercent.coerceIn(0, 99)) / 10
            val learnedCurrentW = bucketMap[currentBucketIdx]?.emaWatts
            val liveW = abs(powerWatts)
            val speedScale = if (learnedCurrentW != null && learnedCurrentW > 3f && liveW > 3f) {
                (liveW / learnedCurrentW).coerceIn(0.45f, 1.8f)
            } else 1f

            val healthLoss = (100f - (healthPercent ?: 95f)).coerceIn(0f, 40f)
            val cycles = (cycleCount ?: 0f).coerceIn(0f, 3000f)
            val years = (ageYears ?: 0f).coerceIn(0f, 8f)
            val agingPenalty = ((healthLoss * 0.008f) + (cycles * 0.00008f) + (years * 0.015f))
                .coerceIn(0f, 0.30f)

            val capacityScale = (fullCapacityMah / 4855f).coerceIn(0.65f, 1.25f)

            var totalMinutes = 0f
            for (pct in levelPercent until 100) {
                val bIdx = pct / 10
                val learned = bucketMap[bIdx]

                val refTemp = if (learned != null && learned.emaTempCelsius in 10f..50f) {
                    learned.emaTempCelsius
                } else 32f
                val tempDelta = tempCelsius - refTemp
                val thermalFactor = when {
                    tempCelsius >= 41f -> 0.72f
                    tempCelsius >= 38f && tempDelta > 2f -> (1f - (tempDelta * 0.03f)).coerceIn(0.75f, 1.0f)
                    tempDelta > 4f -> (1f - ((tempDelta - 4f) * 0.02f)).coerceIn(0.82f, 1.0f)
                    tempCelsius < 15f -> 0.85f
                    else -> 1f
                }

                val pctPerMin = if (learned != null && learned.sampleCount >= 2) {
                    (learned.emaPercentPerMin * speedScale * thermalFactor).coerceIn(0.18f, 3.8f)
                } else {
                    val baseRate = (if (liveW > 2f) (liveW / 18.5f) else 1.0f) / capacityScale
                    val baseCvTaper = when {
                        pct >= 90 -> 0.38f
                        pct >= 80 -> 0.62f
                        pct >= 65 -> 0.84f
                        else -> 1.0f
                    }
                    val ageAdjustedTaper = if (pct >= 75) {
                        (baseCvTaper * (1f - agingPenalty)).coerceAtLeast(0.22f)
                    } else {
                        baseCvTaper
                    }
                    (baseRate * ageAdjustedTaper * thermalFactor).coerceIn(0.20f, 3.2f)
                }
                totalMinutes += (1f / pctPerMin.coerceAtLeast(0.15f))
            }
            return "%100'e ~${TimeFormatters.formatEtaMinutes(totalMinutes.toInt())}"
        } else {
            val now = System.currentTimeMillis()
            val absAvg = abs(currentAvgMa)
            val absNow = abs(currentNowMa)

            // Ortalama akıma yüksek ağırlık verip anlık sıçramaları yumuşat
            val rawDrainMa = when {
                absAvg > 80f && absNow > 50f -> (absAvg * 0.82f) + (absNow * 0.18f)
                absAvg > 80f -> absAvg
                absNow > 60f -> absNow
                else -> 320f
            }.coerceIn(110f, 2400f)

            val elapsedMs = now - lastDischargeSampleMs
            val effectiveDrainMa = if (smoothedDischargeMa <= 0f || elapsedMs > 5L * 60_000L) {
                smoothedDischargeMa = rawDrainMa
                lastDischargeSampleMs = now
                rawDrainMa
            } else {
                val alpha = when {
                    elapsedMs >= 30_000L -> 0.35f
                    elapsedMs >= 10_000L -> 0.22f
                    else -> 0.10f
                }
                val next = (smoothedDischargeMa * (1f - alpha)) + (rawDrainMa * alpha)
                smoothedDischargeMa = next
                lastDischargeSampleMs = now
                next
            }

            val mahLeft = if (remainingMah > 100f) {
                remainingMah
            } else {
                fullCapacityMah * (levelPercent / 100f)
            }
            val hoursLeft = (mahLeft / effectiveDrainMa).coerceIn(0.1f, 72f)
            return "${TimeFormatters.formatEtaMinutes((hoursLeft * 60f).toInt())} kaldı"
        }
    }

    fun detectChargerAccessory(
        isPlugged: Boolean,
        isWireless: Boolean,
        isBypass: Boolean,
        liveWatts: Float,
        deep: DeepBatterySnapshot,
        labs: LabsConfig,
        supports45W: Boolean = true
    ): DetectedAccessory? {
        if (!isPlugged) return null

        val maxW = if (deep.maxChargingVoltageV != null && deep.maxChargingCurrentMa != null) {
            deep.maxChargingVoltageV * (deep.maxChargingCurrentMa / 1000f)
        } else 0f
        val effectiveW = maxOf(abs(liveWatts), maxW)

        if (isWireless) {
            val code = labs.wireless15wModel.ifBlank { "EP-P5400T" }
            return DetectedAccessory(
                modelCode = code,
                title = "Samsung Kablosuz Şarj Pedi",
                subtitle = "$code • Samsung Orijinal 15W Kablosuz Şarj bağlı",
                wattageBadge = "15W Kablosuz",
                isWireless = true,
                isOriginalSamsung = true
            )
        }

        if (isBypass) {
            val code = labs.wired25wModel.ifBlank { "EP-TA800" }
            return DetectedAccessory(
                modelCode = code,
                title = "USB PD Bypass Bağlantısı",
                subtitle = "$code • Prizden doğrudan anakart beslemesi aktif",
                wattageBadge = "PPS Bypass",
                isWireless = false,
                isOriginalSamsung = true
            )
        }

        return when {
            supports45W && (effectiveW >= 34f || deep.chargeProtocolLabel?.contains("45W") == true) -> {
                val code = labs.wired45wModel.ifBlank { "EP-T4510" }
                DetectedAccessory(
                    modelCode = code,
                    title = "Samsung 45W Süper Hızlı Adaptör",
                    subtitle = "$code • Süper Hızlı Şarj 2.0 (PPS) bağlı",
                    wattageBadge = "45W PPS",
                    isWireless = false,
                    isOriginalSamsung = true
                )
            }
            effectiveW >= 18f ||
                deep.chargeProtocolLabel?.contains("25W") == true ||
                deep.chargeProtocolLabel?.contains("45W") == true -> {
                val code = labs.wired25wModel.ifBlank { "EP-TA800" }
                DetectedAccessory(
                    modelCode = code,
                    title = "Samsung 25W Süper Hızlı Adaptör",
                    subtitle = "$code • Samsung Orijinal 25W PPS Adaptör bağlı",
                    wattageBadge = "25W PPS",
                    isWireless = false,
                    isOriginalSamsung = true
                )
            }
            else -> DetectedAccessory(
                modelCode = "USB-PD",
                title = "Kablolu Şarj Cihazı",
                subtitle = "Standart / Hızlı kablolu şarj bağlantısı",
                wattageBadge = String.format(Locale.US, "%.0fW", effectiveW.coerceAtLeast(5f)),
                isWireless = false,
                isOriginalSamsung = false
            )
        }
    }

    fun collectSnapshot(
        context: Context,
        liveDump: String?,
        inputs: RepositoryInputs,
        sourceLabel: String = "Canlı",
        onNewPeak100Detected: ((Float, Long) -> Unit)? = null
    ): DetailedBatteryInfo {
        val now = System.currentTimeMillis()
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val tempRaw = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0

        val isPlugged = plugged != 0
        val isWirelessPlugged = plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING

        val rawCurrentNow = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val rawCurrentAvg = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE)
        val rawChargeCounterUah = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)

        var currentNowMa = normalizeCurrentToMa(rawCurrentNow, inputs.forceMicroToMilli)
        val currentAvgMa = normalizeCurrentToMa(rawCurrentAvg, inputs.forceMicroToMilli)
        var remainingMah = if (rawChargeCounterUah > 0) microToMilli(rawChargeCounterUah.toLong()) else 0f

        val tempC = tempRaw / 10f
        val voltageV = voltageMv / 1000f
        val percent = if (level >= 0 && scale > 0) (level * 100) / scale else 0

        val freshDeep = parseDeepDump(
            dumpsysOutput = liveDump,
            sourceLabel = sourceLabel,
            fullWaitInSeconds = inputs.fullWaitInSeconds,
            timestampMillis = now
        )
        val effectiveDeep = if (freshDeep != null) {
            freshDeep.copy(
                healthAsocPercent = freshDeep.healthAsocPercent ?: inputs.cachedDeep.healthAsocPercent,
                healthBsohPercent = freshDeep.healthBsohPercent ?: inputs.cachedDeep.healthBsohPercent,
                cycleCount = freshDeep.cycleCount ?: inputs.cachedDeep.cycleCount,
                maxChargingCurrentMa = freshDeep.maxChargingCurrentMa?.takeIf { it > 0f }
                    ?: inputs.cachedDeep.maxChargingCurrentMa?.takeIf { it > 0f },
                maxChargingVoltageV = freshDeep.maxChargingVoltageV?.takeIf { it > 0f }
                    ?: inputs.cachedDeep.maxChargingVoltageV?.takeIf { it > 0f },
                recordMaxTempC = freshDeep.recordMaxTempC ?: inputs.cachedDeep.recordMaxTempC,
                recordMaxCurrentMa = freshDeep.recordMaxCurrentMa ?: inputs.cachedDeep.recordMaxCurrentMa,
                fullWaitRawMinutes = freshDeep.fullWaitRawMinutes ?: inputs.cachedDeep.fullWaitRawMinutes,
                chargeProtocolLabel = freshDeep.chargeProtocolLabel ?: inputs.cachedDeep.chargeProtocolLabel,
                firstUseDateStr = freshDeep.firstUseDateStr ?: inputs.cachedDeep.firstUseDateStr,
                manufactureDateStr = freshDeep.manufactureDateStr ?: inputs.cachedDeep.manufactureDateStr
            )
        } else {
            inputs.cachedDeep
        }

        if (!liveDump.isNullOrBlank() && !liveDump.startsWith("ERROR:")) {
            val map = parseKeyValues(liveDump)
            if (remainingMah <= 0f) {
                parseLongClean(map["charge counter"])?.let { remainingMah = microToMilli(it) }
            }
            if (currentNowMa == 0f) {
                parseIntClean(map["current now"])?.let {
                    currentNowMa = normalizeCurrentToMa(it, inputs.forceMicroToMilli)
                }
            }
        }

        val isBypassActive = isPlugged &&
            (status == BatteryManager.BATTERY_STATUS_NOT_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL) &&
            abs(currentNowMa) <= 65f

        val statusText = when {
            isBypassActive -> "Bypass aktif (Prizden besleniyor)"
            status == BatteryManager.BATTERY_STATUS_CHARGING -> "Şarj oluyor"
            status == BatteryManager.BATTERY_STATUS_FULL -> "Tam dolu"
            status == BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Şarj duraklatıldı"
            status == BatteryManager.BATTERY_STATUS_DISCHARGING -> "Deşarj oluyor"
            else -> "Bilinmiyor"
        }

        val watts = voltageV * (currentNowMa / 1000f)
        val supports45W = inputs.deviceProfile.supports45W

        val rawDeepProto = effectiveDeep.chargeProtocolLabel
        val adjustedDeepProto = if (!supports45W && rawDeepProto?.contains("45W") == true) {
            "Süper Hızlı Şarj (25W PPS)"
        } else rawDeepProto

        val protocolDisplay = when {
            isBypassActive -> "USB Güç Dağıtımı Duraklatıldı (Bypass)"
            !isPlugged -> "Batarya kullanımı"
            isWirelessPlugged -> "Hızlı Kablosuz Şarj"
            !adjustedDeepProto.isNullOrBlank() -> adjustedDeepProto
            supports45W && abs(watts) >= 28f -> "Süper Hızlı Şarj 2.0"
            abs(watts) >= 18f -> "Süper Hızlı Şarj"
            abs(watts) >= 11f -> "Hızlı Şarj"
            else -> "Standart Kablolu Şarj"
        }

        val nominalF = inputs.nominalMah.toFloat()
        val effectiveHealthPercent: Float? = when {
            effectiveDeep.healthBsohPercent != null && effectiveDeep.healthBsohPercent in 50f..100f ->
                effectiveDeep.healthBsohPercent
            effectiveDeep.healthAsocPercent != null && effectiveDeep.healthAsocPercent in 50..100 ->
                effectiveDeep.healthAsocPercent.toFloat()
            else -> null
        }
        val healthBasedMah: Float? = effectiveHealthPercent?.let { hp ->
            nominalF * (hp / 100f)
        }

        var effectivePeak = inputs.peak100Mah
        if (percent >= 100 && remainingMah > 1500f) {
            val isSettledFull = (status == BatteryManager.BATTERY_STATUS_FULL) ||
                !isCharging ||
                abs(currentNowMa) <= 300f

            val calibratedPeak = calibratePeak100Mah(
                remainingMah = remainingMah,
                nominalMah = inputs.nominalMah,
                effectiveHealthPercent = effectiveHealthPercent,
                previousPeak100Mah = inputs.peak100Mah,
                previousPeak100Ts = inputs.peak100TimestampMillis,
                isSettledFull = isSettledFull,
                nowMillis = now
            )

            if (calibratedPeak != null) {
                effectivePeak = calibratedPeak
                onNewPeak100Detected?.invoke(calibratedPeak, now)
            }
        }

        val estimatedFullMah = when {
            effectivePeak > 1500f -> {
                if (healthBasedMah != null) {
                    val lowerBound = healthBasedMah * 0.85f
                    val upperBound = minOf(nominalF, healthBasedMah * 1.06f)
                    when {
                        effectivePeak in lowerBound..upperBound -> effectivePeak
                        effectivePeak > upperBound -> {
                            ((effectivePeak * 0.35f) + (healthBasedMah * 0.65f))
                                .coerceIn(lowerBound, upperBound)
                        }
                        else -> effectivePeak.coerceIn(nominalF * 0.50f, nominalF)
                    }
                } else {
                    effectivePeak.coerceIn(nominalF * 0.50f, nominalF * 1.03f)
                }
            }
            healthBasedMah != null -> healthBasedMah
            percent >= 20 && remainingMah > 500f ->
                (remainingMah / (percent / 100f)).coerceIn(nominalF * 0.60f, nominalF)
            else -> nominalF
        }

        val dateCandidate = effectiveDeep.firstUseDateStr
            ?: effectiveDeep.manufactureDateStr
            ?: inputs.manualFirstUseDate.ifBlank { null }
        val ageYears = TimeFormatters.parseBatteryAge(dateCandidate)?.second

        val modelRes = estimateModelResistanceMohm(
            asocPercent = effectiveDeep.healthAsocPercent,
            cycleCount = effectiveDeep.cycleCount,
            ageYears = ageYears,
            tempCelsius = tempC,
            baseResistance25C = inputs.deviceProfile.baseResistanceMohm
        )
        val lastMeasured = inputs.resistanceSamples.firstOrNull()?.mohm
        val nightSamples = inputs.resistanceSamples.filter { it.source == "Gece Dinlenme" }.take(12)
        val nightAvg = if (nightSamples.isNotEmpty()) {
            nightSamples.map { it.mohm }.average().toFloat()
        } else null

        val eta = computeSmartEta(
            learner = inputs.learnerProfile,
            levelPercent = percent,
            isCharging = isCharging,
            isBypassActive = isBypassActive,
            currentNowMa = currentNowMa,
            currentAvgMa = currentAvgMa,
            powerWatts = watts,
            remainingMah = remainingMah,
            fullCapacityMah = estimatedFullMah,
            tempCelsius = tempC,
            healthPercent = effectiveHealthPercent,
            cycleCount = effectiveDeep.cycleCount,
            ageYears = ageYears
        )

        val accessory = detectChargerAccessory(
            isPlugged = isPlugged,
            isWireless = isWirelessPlugged,
            isBypass = isBypassActive,
            liveWatts = watts,
            deep = effectiveDeep,
            labs = inputs.labsConfig,
            supports45W = supports45W
        )

        return DetailedBatteryInfo(
            liveUpdatedAtMillis = now,
            levelPercent = percent,
            isCharging = isCharging,
            isPlugged = isPlugged,
            isWirelessPlugged = isWirelessPlugged,
            isBypassActive = isBypassActive,
            statusText = statusText,
            chargeProtocolDisplay = protocolDisplay,
            tempCelsius = tempC,
            voltageVolts = voltageV,
            currentNowMa = currentNowMa,
            currentAvgMa = currentAvgMa,
            powerWatts = watts,
            remainingCapacityMah = remainingMah,
            estimatedFullCapacityMah = estimatedFullMah,
            shizukuLiveConnected = freshDeep != null,
            deepData = effectiveDeep,
            modelResistanceMohm = modelRes,
            measuredResistanceMohm = lastMeasured,
            nightAverageResistanceMohm = nightAvg,
            etaLabel = eta,
            detectedAccessory = accessory,
            lastChargeSession = inputs.lastChargeSession
        )
    }

    private fun parseKeyValues(dump: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        dump.lineSequence().forEach { line ->
            val idx = line.indexOf(':')
            if (idx > 0) {
                val key = line.substring(0, idx).trim().lowercase(Locale.US)
                val rawValue = line.substring(idx + 1).trim()
                val cleaned = rawValue.removePrefix("[").removeSuffix("]").trim()
                if (cleaned.isNotEmpty() || !result.containsKey(key)) {
                    result[key] = cleaned
                }
            }
        }
        return result
    }
}

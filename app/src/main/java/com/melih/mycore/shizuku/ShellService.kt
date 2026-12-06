package com.melih.mycore.shizuku

import com.melih.mycore.IShellService
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

class ShellService : IShellService.Stub() {

    private val relevantKeys = listOf(
        "mSavedBatteryAsoc",
        "mSavedBatteryBsoh",
        "mSavedBatteryUsage",
        "mSavedBatteryMaxTemp",
        "mSavedBatteryMaxCurrent",
        "mSavedFullStatusDuration",
        "mSavedFullStatusUsage",
        "mFullStatusUsage",
        "full status usage",
        "FullStatusDuration",
        "FullStatusUsageData",
        "AsocData",
        "DischargeLevelData",
        "Max charging current",
        "Max charging voltage",
        "Charge type",
        "charge type",
        "Super Fast Charging",
        "Direct charging",
        "mSecPlugTypeSummary",
        "mBatteryProtection",
        "charge counter",
        "current now",
        "LLB",
        "Manufacture",
        "FirstUse",
        "first_use",
        "manufacture_date",
        "BatteryFirstUseDate",
        "battery FirstUseDate"
    )

    private val pkgRegex = Regex("([a-zA-Z0-9_]+(?:\\.[a-zA-Z0-9_]+)+)/")

    // Sabit üretim/ilk kullanım tarihlerini her yenilemede 5 yeni süreç açmadan tek seferde önbellekle
    @Volatile
    private var staticDateLinesCache: String? = null

    override fun destroy() {
        exitProcess(0)
    }

    override fun getFilteredBatteryDump(): String {
        val sb = StringBuilder()
        var process: Process? = null
        try {
            process = ProcessBuilder("dumpsys", "battery")
                .redirectErrorStream(true)
                .start()
            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { rawLine ->
                    val trimmed = rawLine.trim()
                    if (relevantKeys.any { key -> trimmed.contains(key, ignoreCase = true) }) {
                        sb.append(trimmed).append('\n')
                    }
                }
            }
            process.waitFor(1800, TimeUnit.MILLISECONDS)
        } catch (e: Exception) {
            return "ERROR: ${e.message}"
        } finally {
            safeDestroy(process)
        }

        val cachedDates = getOrProbeStaticDates()
        if (cachedDates.isNotEmpty()) {
            sb.append(cachedDates)
        }

        return sb.toString()
    }

    private fun getOrProbeStaticDates(): String {
        staticDateLinesCache?.let { return it }

        val dateProbes = listOf(
            "first_use_sys" to arrayOf("cat", "/efs/FactoryApp/batt_first_use_date"),
            "mfg_date_sys" to arrayOf("cat", "/efs/FactoryApp/batt_manufacture_date"),
            "first_use_ps" to arrayOf("cat", "/sys/class/power_supply/battery/batt_first_use_date"),
            "mfg_date_ps" to arrayOf("cat", "/sys/class/power_supply/battery/batt_manufacture_date"),
            "prop_first_use" to arrayOf("getprop", "ril.battery_first_use_date")
        )

        val probeBuilder = StringBuilder()
        for ((tag, cmd) in dateProbes) {
            val value = runTinyCmd(cmd)
            if (!value.isNullOrBlank() && value.any { it.isDigit() } && !value.contains("Permission denied", true)) {
                probeBuilder.append("$tag:$value\n")
            }
        }

        val result = probeBuilder.toString()
        staticDateLinesCache = result
        return result
    }

    override fun getFullBatteryDump(): String {
        var process: Process? = null
        return try {
            process = ProcessBuilder("dumpsys", "battery")
                .redirectErrorStream(true)
                .start()
            val out = process.inputStream.bufferedReader().use { it.readText() }
            process.waitFor(2000, TimeUnit.MILLISECONDS)
            out
        } catch (e: Exception) {
            "ERROR: ${e.message}"
        } finally {
            safeDestroy(process)
        }
    }

    override fun getForegroundPackage(): String {
        extractPackageFromCommand(
            cmd = arrayOf("dumpsys", "window"),
            lineMarkers = listOf("mCurrentFocus", "mFocusedApp")
        )?.let { return it }

        extractPackageFromCommand(
            cmd = arrayOf("dumpsys", "activity", "activities"),
            lineMarkers = listOf("topResumedActivity", "mResumedActivity", "ResumedActivity")
        )?.let { return it }

        return ""
    }

    private fun extractPackageFromCommand(cmd: Array<String>, lineMarkers: List<String>): String? {
        var process: Process? = null
        return try {
            process = ProcessBuilder(*cmd).redirectErrorStream(true).start()
            var found: String? = null
            process.inputStream.bufferedReader().useLines { lines ->
                for (raw in lines) {
                    if (lineMarkers.any { raw.contains(it, ignoreCase = false) }) {
                        val match = pkgRegex.find(raw)?.groupValues?.getOrNull(1)
                        if (!match.isNullOrBlank()) {
                            found = match
                            break
                        }
                    }
                }
            }
            // Erken break sonrası kalan çıktının pipe'ı kilitlememesi için süreci derhal sonlandır
            safeDestroy(process)
            process = null
            found
        } catch (_: Exception) {
            null
        } finally {
            safeDestroy(process)
        }
    }

    private fun runTinyCmd(cmd: Array<String>): String? {
        var process: Process? = null
        return try {
            process = ProcessBuilder(*cmd).redirectErrorStream(true).start()
            val txt = process.inputStream.bufferedReader().use { it.readText() }.trim()
            process.waitFor(800, TimeUnit.MILLISECONDS)
            if (txt.length in 6..24) txt else null
        } catch (_: Exception) {
            null
        } finally {
            safeDestroy(process)
        }
    }

    private fun safeDestroy(process: Process?) {
        if (process == null) return
        try {
            if (process.isAlive) {
                process.destroy()
                if (!process.waitFor(150, TimeUnit.MILLISECONDS)) {
                    process.destroyForcibly()
                }
            }
        } catch (_: Exception) {
            try {
                process.destroyForcibly()
            } catch (_: Exception) {}
        }
    }
}

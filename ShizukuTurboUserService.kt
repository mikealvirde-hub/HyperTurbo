package com.mikebear.hyperturbo

import android.content.Context
import android.os.Process
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import kotlin.system.exitProcess

class ShizukuTurboUserService() : IShizukuTurboService.Stub() {

    constructor(context: Context) : this()

    override fun executeShell(command: String): String {
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
            val output = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
            val errors = BufferedReader(InputStreamReader(process.errorStream)).use { it.readText() }
            process.waitFor()
            if (output.isNotBlank()) output.trim() else errors.trim()
        } catch (e: Exception) {
            "ERR: ${e.message ?: "shell failed"}"
        }
    }

    override fun readCpuFrequencies(): String {
        val freqs = StringBuilder()
        for (i in 0 until 8) {
            val path = "/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq"
            val f = File(path)
            val khz = if (f.exists() && f.canRead()) {
                f.readText().trim().toIntOrNull() ?: 0
            } else {
                0
            }
            if (i > 0) freqs.append(",")
            freqs.append(khz / 1000)
        }
        return freqs.toString()
    }

    override fun readMemoryInfo(): String {
        return try {
            val memFile = File("/proc/meminfo")
            if (!memFile.exists()) return "0,0"
            var totalKb = 0L
            var availKb = 0L
            memFile.forEachLine { line ->
                when {
                    line.startsWith("MemTotal:") -> {
                        totalKb = line.filter { it.isDigit() }.toLongOrNull() ?: 0L
                    }
                    line.startsWith("MemAvailable:") -> {
                        availKb = line.filter { it.isDigit() }.toLongOrNull() ?: 0L
                    }
                }
            }
            val usedMb = ((totalKb - availKb) / 1024L).coerceAtLeast(0L)
            val totalMb = (totalKb / 1024L).coerceAtLeast(1L)
            "$usedMb,$totalMb"
        } catch (_: Exception) {
            "0,0"
        }
    }

    override fun readThermalInfo(): String {
        return try {
            val candidates = listOf(
                "/sys/class/thermal/thermal_zone0/temp",
                "/sys/class/thermal/thermal_zone1/temp"
            )
            for (path in candidates) {
                val f = File(path)
                if (f.exists() && f.canRead()) {
                    val raw = f.readText().trim().toFloatOrNull() ?: continue
                    val celsius = if (raw > 1000f) raw / 1000f else raw
                    if (celsius in 15f..110f) {
                        return String.format("%.1f", celsius)
                    }
                }
            }
            "38.0"
        } catch (_: Exception) {
            "38.0"
        }
    }

    override fun readPingLatency(): String {
        return try {
            val out = executeShell("ping -c 1 -W 1 1.1.1.1")
            val marker = "time="
            val idx = out.indexOf(marker)
            if (idx >= 0) {
                val sub = out.substring(idx + marker.length)
                val msStr = sub.takeWhile { it.isDigit() || it == '.' }
                val ms = msStr.toFloatOrNull()?.toInt() ?: -1
                if (ms >= 0) "$ms" else "-1"
            } else {
                "-1"
            }
        } catch (_: Exception) {
            "-1"
        }
    }

    override fun isPackageRunning(packageName: String): Boolean {
        return try {
            val pidOut = executeShell("pidof $packageName")
            pidOut.trim().any { it.isDigit() }
        } catch (_: Exception) {
            true
        }
    }

    override fun stopScreenRecord() {
        executeShell("pkill -SIGINT screenrecord || killall -2 screenrecord")
    }

    override fun destroy() {
        Process.killProcess(Process.myPid())
        exitProcess(0)
    }
}

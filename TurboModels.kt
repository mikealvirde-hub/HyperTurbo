package com.mikebear.hyperturbo

import androidx.compose.ui.graphics.Color

enum class PerformanceMode(
    val label: String,
    val shortLabel: String,
    val badge: String,
    val subtitle: String,
    val accentColor: Color,
    val secondaryColor: Color,
    val targetRefreshHz: Float,
    val touchBoostHz: Int,
    val shaderSpeed: Float,
    val estimatedFps: Int
) {
    ECO(
        label = "Ahorro Eco",
        shortLabel = "ECO",
        badge = "60Hz • ECO",
        subtitle = "Baja temperatura y autonomía extendida",
        accentColor = Color(0xFF00E5FF),
        secondaryColor = Color(0xFF1DE9B6),
        targetRefreshHz = 60.0f,
        touchBoostHz = 120,
        shaderSpeed = 0.75f,
        estimatedFps = 60
    ),
    BALANCED(
        label = "Balanceado",
        shortLabel = "BAL",
        badge = "90Hz • STD",
        subtitle = "Equilibrio térmico en Dimensity 7400",
        accentColor = Color(0xFF2979FF),
        secondaryColor = Color(0xFF00E5FF),
        targetRefreshHz = 90.0f,
        touchBoostHz = 180,
        shaderSpeed = 1.4f,
        estimatedFps = 90
    ),
    TURBO_PRO(
        label = "Turbo Pro",
        shortLabel = "TURBO",
        badge = "120Hz • MAX",
        subtitle = "Cortex-A78 2.6GHz + Mali-G615 al máximo",
        accentColor = Color(0xFFFF3D00),
        secondaryColor = Color(0xFFFFAB00),
        targetRefreshHz = 120.0f,
        touchBoostHz = 240,
        shaderSpeed = 2.6f,
        estimatedFps = 120
    )
}

enum class RecordingQuality(val label: String, val bitRate: Int) {
    HD_8M("8 Mbps (Ligero)", 8_000_000),
    FHD_14M("14 Mbps (Estándar)", 14_000_000),
    ULTRA_20M("20 Mbps (Ultra)", 20_000_000)
}

enum class SoundPreset(val title: String, val freqStart: Double, val freqEnd: Double, val durationMs: Int) {
    TURBINE_IGNITION("Turbina D7400", 190.0, 1080.0, 260),
    CYBER_CLICK("Pulso Táctico", 680.0, 1360.0, 110),
    RAM_PURGE("Purga Memoria", 880.0, 220.0, 220),
    SHIELD_LOCK("Escudo Térmico", 460.0, 960.0, 160)
}

data class GameEntry(
    val packageName: String,
    val appName: String,
    val mode: PerformanceMode = PerformanceMode.TURBO_PRO,
    val vulkanBoost: Boolean = true,
    val dndEnabled: Boolean = true,
    val touchSensitivity: Float = 0.88f,
    val touchResponse: Float = 0.92f
)

data class AppCandidate(
    val packageName: String,
    val appName: String,
    val isCategoryGame: Boolean
)

data class TelemetrySnapshot(
    val coreFreqsMhz: List<Int> = listOf(2450, 2410, 2380, 2340, 1850, 1820, 1790, 1760),
    val ramUsedMb: Long = 3680L,
    val ramTotalMb: Long = 8192L,
    val tempCelsius: Float = 38.2f,
    val realFps: Int = 90,
    val netDownKbps: Int = 0,
    val netUpKbps: Int = 0,
    val pingMs: Int = 28,
    val batteryPct: Int = 85,
    val isCharging: Boolean = false,
    val shizukuConnected: Boolean = false,
    val lastShellLog: String = "Motor HyperTurbo v5 listo • Widget + Dimensity 7400"
)

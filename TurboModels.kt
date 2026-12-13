package com.mikebear.hyperturbo

import androidx.compose.ui.graphics.Color

enum class PerformanceMode(
    val label: String,
    val badge: String,
    val accentColor: Color,
    val secondaryColor: Color,
    val targetRefreshHz: Float,
    val touchBoostHz: Int,
    val shaderSpeed: Float
) {
    ECO(
        label = "Ahorro Eco",
        badge = "ECO 60Hz",
        accentColor = Color(0xFF00E5FF),
        secondaryColor = Color(0xFF1DE9B6),
        targetRefreshHz = 60.0f,
        touchBoostHz = 120,
        shaderSpeed = 0.65f
    ),
    BALANCED(
        label = "Balanceado",
        badge = "STD 90Hz",
        accentColor = Color(0xFF7C4DFF),
        secondaryColor = Color(0xFF00B0FF),
        targetRefreshHz = 90.0f,
        touchBoostHz = 180,
        shaderSpeed = 1.25f
    ),
    TURBO_PRO(
        label = "Turbo Pro",
        badge = "MAX 120Hz",
        accentColor = Color(0xFFFF3D00),
        secondaryColor = Color(0xFFFFAB00),
        targetRefreshHz = 120.0f,
        touchBoostHz = 240,
        shaderSpeed = 2.35f
    )
}

enum class SoundPreset(val title: String, val freqStart: Double, val freqEnd: Double, val durationMs: Int) {
    TURBINE_IGNITION("Turbina Dimensity", 180.0, 960.0, 220),
    CYBER_CLICK("Pulso Táctico", 620.0, 1240.0, 85),
    RAM_PURGE("Purga de Memoria", 780.0, 210.0, 190),
    SHIELD_LOCK("Bloqueo Térmico", 440.0, 880.0, 130)
}

data class GameEntry(
    val packageName: String,
    val appName: String,
    val mode: PerformanceMode = PerformanceMode.TURBO_PRO,
    val vulkanBoost: Boolean = true,
    val touchSensitivity: Float = 0.85f
)

data class TelemetrySnapshot(
    val coreFreqsMhz: List<Int> = listOf(2400, 2380, 2350, 2310, 1850, 1820, 1790, 1750),
    val ramUsedMb: Long = 3920L,
    val ramTotalMb: Long = 8192L,
    val tempCelsius: Float = 38.4f,
    val shizukuConnected: Boolean = false,
    val lastShellLog: String = "Listo para Dimensity 7400 + Mali-G615 MC2"
)

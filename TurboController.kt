package com.mikebear.hyperturbo

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku

class TurboController(private val context: Context) {

    private val scope = CoroutineScope(Dispatchers.IO)
    private val soundEngine = SoundAndHapticsEngine(context)

    private var turboService: IShizukuTurboService? = null
    private var telemetryJob: Job? = null

    private val _telemetry = MutableStateFlow(TelemetrySnapshot())
    val telemetry: StateFlow<TelemetrySnapshot> = _telemetry.asStateFlow()

    private val _games = MutableStateFlow<List<GameEntry>>(emptyList())
    val games: StateFlow<List<GameEntry>> = _games.asStateFlow()

    private val _selectedGame = MutableStateFlow<GameEntry?>(null)
    val selectedGame: StateFlow<GameEntry?> = _selectedGame.asStateFlow()

    private val _activeMode = MutableStateFlow(PerformanceMode.TURBO_PRO)
    val activeMode: StateFlow<PerformanceMode> = _activeMode.asStateFlow()

    private val _soundEnabled = MutableStateFlow(true)
    val soundEnabled: StateFlow<Boolean> = _soundEnabled.asStateFlow()

    private val _selectedSoundPreset = MutableStateFlow(SoundPreset.TURBINE_IGNITION)
    val selectedSoundPreset: StateFlow<SoundPreset> = _selectedSoundPreset.asStateFlow()

    private val userServiceArgs = Shizuku.UserServiceArgs(
        ComponentName(context.packageName, ShizukuTurboUserService::class.java.name)
    )
        .daemon(false)
        .processNameSuffix("hyperturbo_d7400_service")
        .debuggable(false)
        .version(1)

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            turboService = IShizukuTurboService.Stub.asInterface(service)
            _telemetry.update {
                it.copy(
                    shizukuConnected = true,
                    lastShellLog = "Shizuku AIDL conectado (Dimensity 7400 activo)"
                )
            }
            startTelemetryLoop()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            turboService = null
            telemetryJob?.cancel()
            _telemetry.update {
                it.copy(
                    shizukuConnected = false,
                    lastShellLog = "Shizuku AIDL desconectado"
                )
            }
        }
    }

    fun bindShizukuIfReady() {
        try {
            if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                Shizuku.bindUserService(userServiceArgs, serviceConnection)
            } else {
                _telemetry.update {
                    it.copy(
                        shizukuConnected = false,
                        lastShellLog = "Esperando permiso o servicio de Shizuku"
                    )
                }
            }
        } catch (e: Exception) {
            _telemetry.update {
                it.copy(lastShellLog = "Aviso Shizuku: ${e.message}")
            }
        }
    }

    fun scanInstalledGames() {
        scope.launch {
            val pm = context.packageManager
            val installed = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            val keywords = listOf(
                "game", "genshin", "pubg", "cod", "freefire", "ff", "wildrift",
                "starrail", "roblox", "minecraft", "asphalt", "mlbb", "honkai"
            )
            val detected = installed.filter { appInfo ->
                val isUserApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) == 0
                val pkgLower = appInfo.packageName.lowercase()
                val labelLower = pm.getApplicationLabel(appInfo).toString().lowercase()
                isUserApp && (keywords.any { kw -> pkgLower.contains(kw) || labelLower.contains(kw) })
            }.map { appInfo ->
                GameEntry(
                    packageName = appInfo.packageName,
                    appName = pm.getApplicationLabel(appInfo).toString(),
                    mode = _activeMode.value
                )
            }.sortedBy { it.appName.lowercase() }

            _games.value = detected
            if (_selectedGame.value == null && detected.isNotEmpty()) {
                _selectedGame.value = detected.first()
            }
            _telemetry.update {
                it.copy(lastShellLog = "Escaneo completado: ${detected.size} juegos detectados")
            }
        }
    }

    fun getAppIcon(packageName: String): Drawable? {
        return try {
            context.packageManager.getApplicationIcon(packageName)
        } catch (_: Exception) {
            null
        }
    }

    fun selectGame(game: GameEntry) {
        _selectedGame.value = game
        applyPerformanceMode(game.mode, targetPackage = game.packageName)
    }

    fun setSoundPreset(preset: SoundPreset) {
        _selectedSoundPreset.value = preset
        soundEngine.playPreset(preset, _soundEnabled.value)
    }

    fun toggleSoundEnabled(enabled: Boolean) {
        _soundEnabled.value = enabled
        if (enabled) {
            soundEngine.playPreset(_selectedSoundPreset.value, true)
        }
    }

    fun applyPerformanceMode(mode: PerformanceMode, targetPackage: String? = _selectedGame.value?.packageName) {
        _activeMode.value = mode
        soundEngine.playPreset(_selectedSoundPreset.value, _soundEnabled.value)

        _selectedGame.value?.let { current ->
            if (current.packageName == targetPackage) {
                val updated = current.copy(mode = mode)
                _selectedGame.value = updated
                _games.update { list -> list.map { if (it.packageName == updated.packageName) updated else it } }
            }
        }

        scope.launch {
            val svc = turboService
            if (svc == null) {
                _telemetry.update {
                    it.copy(lastShellLog = "Perfil UI ${mode.label} listo (conecta Shizuku para aplicar al kernel)")
                }
                return@launch
            }

            val gameModeArg = when (mode) {
                PerformanceMode.ECO -> "battery"
                PerformanceMode.BALANCED -> "standard"
                PerformanceMode.TURBO_PRO -> "performance"
            }
            val fixedPerfArg = if (mode == PerformanceMode.TURBO_PRO) "true" else "false"
            val hz = mode.targetRefreshHz

            val commands = buildList {
                add("cmd power set-fixed-performance-mode-enabled $fixedPerfArg")
                add("settings put system peak_refresh_rate $hz")
                add("settings put system min_refresh_rate $hz")
                if (!targetPackage.isNullOrBlank()) {
                    add("cmd game mode $gameModeArg $targetPackage")
                }
            }

            val results = commands.map { cmd -> svc.executeShell(cmd) }
            _telemetry.update {
                it.copy(
                    lastShellLog = "${mode.badge} aplicado (${results.size} comandos ejecutados)"
                )
            }
        }
    }

    fun purgeRamAndBoost() {
        soundEngine.playPreset(SoundPreset.RAM_PURGE, _soundEnabled.value)
        scope.launch {
            val svc = turboService
            if (svc == null) {
                _telemetry.update {
                    it.copy(lastShellLog = "Purga simulada: conecta Shizuku para liberar procesos")
                }
                return@launch
            }
            svc.executeShell("am kill-all")
            _telemetry.update {
                it.copy(lastShellLog = "Purga de caché/procesos ejecutada en Dimensity 7400")
            }
        }
    }

    private fun startTelemetryLoop() {
        telemetryJob?.cancel()
        telemetryJob = scope.launch {
            while (isActive) {
                val svc = turboService
                if (svc != null) {
                    try {
                        val freqs = svc.readCpuFrequencies()
                            .split(",")
                            .mapNotNull { it.trim().toIntOrNull() }
                            .let { list -> if (list.size == 8) list else _telemetry.value.coreFreqsMhz }

                        val memParts = svc.readMemoryInfo().split(",")
                        val usedMb = memParts.getOrNull(0)?.toLongOrNull() ?: _telemetry.value.ramUsedMb
                        val totalMb = memParts.getOrNull(1)?.toLongOrNull() ?: _telemetry.value.ramTotalMb
                        val temp = svc.readThermalInfo().toFloatOrNull() ?: _telemetry.value.tempCelsius

                        _telemetry.update {
                            it.copy(
                                coreFreqsMhz = freqs,
                                ramUsedMb = usedMb,
                                ramTotalMb = totalMb.coerceAtLeast(1L),
                                tempCelsius = temp
                            )
                        }
                    } catch (_: Exception) {
                        // Mantiene última lectura válida
                    }
                }
                delay(1500L)
            }
        }
    }

    fun unbind() {
        telemetryJob?.cancel()
        try {
            Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
        } catch (_: Exception) {
        }
    }
}

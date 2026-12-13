package com.mikebear.hyperturbo

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import androidx.core.content.ContextCompat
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
    private val prefs = context.getSharedPreferences("hyperturbo_games_prefs", Context.MODE_PRIVATE)

    private var turboService: IShizukuTurboService? = null
    private var telemetryJob: Job? = null

    private val _telemetry = MutableStateFlow(TelemetrySnapshot())
    val telemetry: StateFlow<TelemetrySnapshot> = _telemetry.asStateFlow()

    private val _games = MutableStateFlow<List<GameEntry>>(emptyList())
    val games: StateFlow<List<GameEntry>> = _games.asStateFlow()

    private val _manualCandidates = MutableStateFlow<List<AppCandidate>>(emptyList())
    val manualCandidates: StateFlow<List<AppCandidate>> = _manualCandidates.asStateFlow()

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
        .version(3)

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            turboService = IShizukuTurboService.Stub.asInterface(service)
            _telemetry.update {
                it.copy(
                    shizukuConnected = true,
                    lastShellLog = "Shizuku AIDL activo • Dimensity 7400 bajo control"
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
                        lastShellLog = "Esperando autorización de Shizuku"
                    )
                }
            }
        } catch (e: Exception) {
            _telemetry.update {
                it.copy(lastShellLog = "Aviso Shizuku: ${e.message}")
            }
        }
    }

    private fun isRealAndroidGame(appInfo: ApplicationInfo): Boolean {
        if (appInfo.packageName == context.packageName) return false
        val isCategoryGame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appInfo.category == ApplicationInfo.CATEGORY_GAME
        } else {
            false
        }
        @Suppress("DEPRECATION")
        val isLegacyGameFlag = (appInfo.flags and ApplicationInfo.FLAG_IS_GAME) != 0
        return isCategoryGame || isLegacyGameFlag
    }

    fun scanInstalledGames() {
        scope.launch {
            val pm = context.packageManager
            val installed = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            val savedManualPkgs = prefs.getStringSet("manual_game_pkgs", emptySet()) ?: emptySet()
            val excludedPkgs = prefs.getStringSet("excluded_game_pkgs", emptySet()) ?: emptySet()

            val detectedGames = mutableListOf<GameEntry>()
            val otherUserApps = mutableListOf<AppCandidate>()

            for (appInfo in installed) {
                val pkg = appInfo.packageName
                if (pkg == context.packageName) continue
                pm.getLaunchIntentForPackage(pkg) ?: continue
                val label = pm.getApplicationLabel(appInfo).toString()
                val officialGame = isRealAndroidGame(appInfo)

                if ((officialGame || savedManualPkgs.contains(pkg)) && !excludedPkgs.contains(pkg)) {
                    detectedGames.add(
                        GameEntry(
                            packageName = pkg,
                            appName = label,
                            mode = _activeMode.value
                        )
                    )
                } else if ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) == 0) {
                    otherUserApps.add(
                        AppCandidate(
                            packageName = pkg,
                            appName = label,
                            isCategoryGame = officialGame
                        )
                    )
                }
            }

            val sortedGames = detectedGames.sortedBy { it.appName.lowercase() }
            _games.value = sortedGames
            _manualCandidates.value = otherUserApps.sortedBy { it.appName.lowercase() }

            if (_selectedGame.value == null || sortedGames.none { it.packageName == _selectedGame.value?.packageName }) {
                _selectedGame.value = sortedGames.firstOrNull()
            }

            _telemetry.update {
                it.copy(lastShellLog = "Biblioteca lista: ${sortedGames.size} juegos listos para lanzar")
            }
        }
    }

    fun addManualGame(packageName: String) {
        val current = (prefs.getStringSet("manual_game_pkgs", emptySet()) ?: emptySet()).toMutableSet()
        current.add(packageName)
        val excluded = (prefs.getStringSet("excluded_game_pkgs", emptySet()) ?: emptySet()).toMutableSet()
        excluded.remove(packageName)
        prefs.edit()
            .putStringSet("manual_game_pkgs", current)
            .putStringSet("excluded_game_pkgs", excluded)
            .apply()
        soundEngine.playPreset(SoundPreset.CYBER_CLICK, _soundEnabled.value)
        scanInstalledGames()
    }

    fun removeGameFromLibrary(packageName: String) {
        val current = (prefs.getStringSet("manual_game_pkgs", emptySet()) ?: emptySet()).toMutableSet()
        current.remove(packageName)
        val excluded = (prefs.getStringSet("excluded_game_pkgs", emptySet()) ?: emptySet()).toMutableSet()
        excluded.add(packageName)
        prefs.edit()
            .putStringSet("manual_game_pkgs", current)
            .putStringSet("excluded_game_pkgs", excluded)
            .apply()
        soundEngine.playPreset(SoundPreset.CYBER_CLICK, _soundEnabled.value)
        scanInstalledGames()
    }

    /**
     * Lanza automáticamente la barra lateral flotante y abre el juego seleccionado encima.
     */
    fun launchGameWithOverlay(game: GameEntry) {
        _selectedGame.value = game
        applyPerformanceMode(game.mode, targetPackage = game.packageName)
        soundEngine.playPreset(SoundPreset.TURBINE_IGNITION, _soundEnabled.value)

        if (!Settings.canDrawOverlays(context)) {
            _telemetry.update {
                it.copy(lastShellLog = "Concede permiso de superposición para mostrar la barra en ${game.appName}")
            }
            val permIntent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(permIntent)
            return
        }

        // 1. Iniciar/actualizar automáticamente la barra lateral con el juego activo
        val overlayIntent = Intent(context, OverlayTurboService::class.java).apply {
            putExtra(OverlayTurboService.EXTRA_GAME_PACKAGE, game.packageName)
            putExtra(OverlayTurboService.EXTRA_GAME_NAME, game.appName)
            putExtra(OverlayTurboService.EXTRA_GAME_MODE, game.mode.name)
        }
        ContextCompat.startForegroundService(context, overlayIntent)

        // 2. Lanzar inmediatamente el videojuego seleccionado
        val launchIntent = context.packageManager.getLaunchIntentForPackage(game.packageName)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(launchIntent)
            _telemetry.update {
                it.copy(lastShellLog = "Lanzando ${game.appName} + Barra Lateral HyperTurbo")
            }
        } else {
            _telemetry.update {
                it.copy(lastShellLog = "No se encontró actividad de inicio para ${game.appName}")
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

    fun updateGameTuning(
        vulkanBoost: Boolean? = null,
        dndEnabled: Boolean? = null,
        touchSensitivity: Float? = null,
        touchResponse: Float? = null
    ) {
        val current = _selectedGame.value ?: return
        val updated = current.copy(
            vulkanBoost = vulkanBoost ?: current.vulkanBoost,
            dndEnabled = dndEnabled ?: current.dndEnabled,
            touchSensitivity = touchSensitivity ?: current.touchSensitivity,
            touchResponse = touchResponse ?: current.touchResponse
        )
        _selectedGame.value = updated
        _games.update { list -> list.map { if (it.packageName == updated.packageName) updated else it } }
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
                    it.copy(lastShellLog = "Modo ${mode.label} listo • Conecta Shizuku para kernel")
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

            commands.forEach { cmd -> svc.executeShell(cmd) }
            _telemetry.update {
                it.copy(lastShellLog = "${mode.badge} aplicado en Dimensity 7400")
            }
        }
    }

    fun purgeRamAndBoost() {
        soundEngine.playPreset(SoundPreset.RAM_PURGE, _soundEnabled.value)
        scope.launch {
            val svc = turboService
            if (svc == null) {
                _telemetry.update {
                    it.copy(lastShellLog = "Conecta Shizuku para liberar procesos en segundo plano")
                }
                return@launch
            }
            svc.executeShell("am kill-all")
            _telemetry.update {
                it.copy(lastShellLog = "RAM purgada • Procesos secundarios detenidos")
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

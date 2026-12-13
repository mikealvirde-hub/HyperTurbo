package com.mikebear.hyperturbo

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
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

class TurboController private constructor(context: Context) {

    companion object {
        @Volatile
        private var instance: TurboController? = null

        fun getInstance(context: Context): TurboController {
            return instance ?: synchronized(this) {
                instance ?: TurboController(context.applicationContext).also { instance = it }
            }
        }
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(Dispatchers.IO)
    private val soundEngine = SoundAndHapticsEngine(appContext)
    private val prefs = appContext.getSharedPreferences("hyperturbo_games_prefs", Context.MODE_PRIVATE)

    private var turboService: IShizukuTurboService? = null
    private var telemetryJob: Job? = null
    private var toastClearJob: Job? = null
    private var isBound = false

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

    private val _overlayToastMessage = MutableStateFlow<String?>(null)
    val overlayToastMessage: StateFlow<String?> = _overlayToastMessage.asStateFlow()

    private val userServiceArgs = Shizuku.UserServiceArgs(
        ComponentName(appContext.packageName, ShizukuTurboUserService::class.java.name)
    )
        .daemon(false)
        .processNameSuffix("hyperturbo_d7400_service")
        .debuggable(false)
        .version(3)

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            turboService = IShizukuTurboService.Stub.asInterface(service)
            isBound = true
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
            isBound = false
            telemetryJob?.cancel()
            _telemetry.update {
                it.copy(
                    shizukuConnected = false,
                    lastShellLog = "Shizuku AIDL desconectado"
                )
            }
        }
    }

    fun showSubtleOverlayNotice(message: String) {
        _overlayToastMessage.value = message
        toastClearJob?.cancel()
        toastClearJob = scope.launch {
            delay(2600L)
            _overlayToastMessage.value = null
        }
    }

    fun bindShizukuIfReady() {
        try {
            if (isBound && turboService != null) return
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
        if (appInfo.packageName == appContext.packageName) return false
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
            val pm = appContext.packageManager
            val installed = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            val savedManualPkgs = prefs.getStringSet("manual_game_pkgs", emptySet()) ?: emptySet()
            val excludedPkgs = prefs.getStringSet("excluded_game_pkgs", emptySet()) ?: emptySet()

            val detectedGames = mutableListOf<GameEntry>()
            val otherUserApps = mutableListOf<AppCandidate>()

            for (appInfo in installed) {
                val pkg = appInfo.packageName
                if (pkg == appContext.packageName) continue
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
                it.copy(lastShellLog = "Biblioteca verificada: ${sortedGames.size} videojuegos reales")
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

    fun launchSelectedGame() {
        val target = _selectedGame.value ?: return
        applyPerformanceMode(target.mode, targetPackage = target.packageName)
        val intent = appContext.packageManager.getLaunchIntentForPackage(target.packageName)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
        }
    }

    fun getAppIcon(packageName: String): Drawable? {
        return try {
            appContext.packageManager.getApplicationIcon(packageName)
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
        showSubtleOverlayNotice("Audio: ${preset.title}")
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
        showSubtleOverlayNotice("Modo ${mode.label} (${mode.badge})")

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
                    it.copy(lastShellLog = "Modo ${mode.label} activo • Conecta Shizuku para kernel")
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

    private fun readAvailableRamMbSystem(): Long {
        return try {
            val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            mi.availMem / (1024L * 1024L)
        } catch (_: Exception) {
            0L
        }
    }

    fun purgeRamAndBoost() {
        soundEngine.playPreset(SoundPreset.RAM_PURGE, _soundEnabled.value)
        scope.launch {
            val beforeAvail = readAvailableRamMbSystem()
            val svc = turboService
            if (svc == null) {
                showSubtleOverlayNotice("Conecta Shizuku para liberar RAM del sistema")
                _telemetry.update {
                    it.copy(lastShellLog = "Conecta Shizuku para liberar procesos en segundo plano")
                }
                return@launch
            }
            svc.executeShell("am kill-all")
            delay(350L)
            val afterAvail = readAvailableRamMbSystem()
            val freed = (afterAvail - beforeAvail).coerceAtLeast(0L)
            val msg = if (freed > 0L) {
                "✓ RAM optimizada • +${freed} MB liberados"
            } else {
                "✓ Memoria purgada • Procesos secundarios cerrados"
            }
            showSubtleOverlayNotice(msg)
            _telemetry.update {
                it.copy(lastShellLog = msg)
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
}

package com.mikebear.hyperturbo

import android.app.ActivityManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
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
import org.json.JSONArray
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    private var recordJob: Job? = null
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

    private val _miniHudEnabled = MutableStateFlow(true)
    val miniHudEnabled: StateFlow<Boolean> = _miniHudEnabled.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _recordingSeconds = MutableStateFlow(0)
    val recordingSeconds: StateFlow<Int> = _recordingSeconds.asStateFlow()

    private val _recordingQuality = MutableStateFlow(RecordingQuality.FHD_14M)
    val recordingQuality: StateFlow<RecordingQuality> = _recordingQuality.asStateFlow()

    private val _cleanRecordHideOverlays = MutableStateFlow(true)
    val cleanRecordHideOverlays: StateFlow<Boolean> = _cleanRecordHideOverlays.asStateFlow()

    private val _suspendOverlaysForCleanCapture = MutableStateFlow(false)
    val suspendOverlaysForCleanCapture: StateFlow<Boolean> = _suspendOverlaysForCleanCapture.asStateFlow()

    private var lastRecordingPath: String = ""

    private val userServiceArgs = Shizuku.UserServiceArgs(
        ComponentName(appContext.packageName, ShizukuTurboUserService::class.java.name)
    )
        .daemon(false)
        .processNameSuffix("hyperturbo_d7400_service")
        .debuggable(false)
        .version(5)

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            turboService = IShizukuTurboService.Stub.asInterface(service)
            isBound = true
            _telemetry.update {
                it.copy(
                    shizukuConnected = true,
                    lastShellLog = "Shizuku AIDL v5 activo • Widget y Dimensity 7400 listos"
                )
            }
            startTelemetryLoop()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            turboService = null
            isBound = false
            _telemetry.update {
                it.copy(
                    shizukuConnected = false,
                    lastShellLog = "Shizuku AIDL desconectado"
                )
            }
        }
    }

    init {
        loadCachedGamesFromPrefs()
        startTelemetryLoop()
    }

    fun setRecordingQuality(quality: RecordingQuality) {
        _recordingQuality.value = quality
        soundEngine.playPreset(SoundPreset.CYBER_CLICK, _soundEnabled.value)
        showSubtleOverlayNotice("Calidad grabación: ${quality.label}")
    }

    fun setCleanRecordHideOverlays(enabled: Boolean) {
        _cleanRecordHideOverlays.value = enabled
        soundEngine.playPreset(SoundPreset.CYBER_CLICK, _soundEnabled.value)
    }

    fun setMiniHudEnabled(enabled: Boolean) {
        _miniHudEnabled.value = enabled
        soundEngine.playPreset(SoundPreset.CYBER_CLICK, _soundEnabled.value)
        showSubtleOverlayNotice(if (enabled) "Mini-HUD flotante activado" else "Mini-HUD flotante oculto")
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

    private fun saveGameProfile(game: GameEntry) {
        try {
            val json = JSONObject().apply {
                put("mode", game.mode.name)
                put("vulkanBoost", game.vulkanBoost)
                put("dndEnabled", game.dndEnabled)
                put("touchSensitivity", game.touchSensitivity.toDouble())
                put("touchResponse", game.touchResponse.toDouble())
            }
            prefs.edit().putString("profile_${game.packageName}", json.toString()).apply()
        } catch (_: Exception) {
        }
    }

    private fun loadGameProfile(packageName: String, appName: String): GameEntry {
        return try {
            val raw = prefs.getString("profile_$packageName", null) ?: return GameEntry(
                packageName = packageName,
                appName = appName,
                mode = _activeMode.value
            )
            val json = JSONObject(raw)
            val modeName = json.optString("mode", PerformanceMode.TURBO_PRO.name)
            val mode = runCatching { PerformanceMode.valueOf(modeName) }.getOrDefault(PerformanceMode.TURBO_PRO)
            GameEntry(
                packageName = packageName,
                appName = appName,
                mode = mode,
                vulkanBoost = json.optBoolean("vulkanBoost", true),
                dndEnabled = json.optBoolean("dndEnabled", true),
                touchSensitivity = json.optDouble("touchSensitivity", 0.88).toFloat(),
                touchResponse = json.optDouble("touchResponse", 0.92).toFloat()
            )
        } catch (_: Exception) {
            GameEntry(packageName = packageName, appName = appName, mode = _activeMode.value)
        }
    }

    private fun persistCatalogForWidget(gamesList: List<GameEntry>) {
        try {
            val arr = JSONArray()
            for (g in gamesList) {
                val obj = JSONObject().apply {
                    put("pkg", g.packageName)
                    put("name", g.appName)
                    put("mode", g.mode.name)
                }
                arr.put(obj)
            }
            val ramPct = ((_telemetry.value.ramUsedMb * 100L) / _telemetry.value.ramTotalMb.coerceAtLeast(1L)).toInt()
            prefs.edit()
                .putString("cached_widget_catalog", arr.toString())
                .putString("widget_active_mode", _activeMode.value.name)
                .putString("widget_temp", String.format(Locale.US, "%.1f", _telemetry.value.tempCelsius))
                .putString("widget_ram_pct", "$ramPct%")
                .apply()
            notifyWidgetUpdate()
        } catch (_: Exception) {
        }
    }

    private fun loadCachedGamesFromPrefs() {
        try {
            val raw = prefs.getString("cached_widget_catalog", null) ?: return
            val arr = JSONArray(raw)
            val list = mutableListOf<GameEntry>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val pkg = obj.optString("pkg")
                val name = obj.optString("name")
                if (pkg.isNotBlank() && name.isNotBlank()) {
                    list.add(loadGameProfile(pkg, name))
                }
            }
            if (list.isNotEmpty()) {
                _games.value = list
                if (_selectedGame.value == null) {
                    _selectedGame.value = list.first()
                }
            }
        } catch (_: Exception) {
        }
    }

    fun notifyWidgetUpdate() {
        try {
            val mgr = AppWidgetManager.getInstance(appContext)
            val component = ComponentName(appContext, HyperTurboWidgetProvider::class.java)
            val ids = mgr.getAppWidgetIds(component)
            if (ids != null && ids.isNotEmpty()) {
                for (id in ids) {
                    HyperTurboWidgetProvider.updateWidgetInstance(appContext, mgr, id)
                }
            }
        } catch (_: Exception) {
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
                    detectedGames.add(loadGameProfile(pkg, label))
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
            persistCatalogForWidget(sortedGames)

            if (_selectedGame.value == null || sortedGames.none { it.packageName == _selectedGame.value?.packageName }) {
                val first = sortedGames.firstOrNull()
                _selectedGame.value = first
                if (first != null) {
                    _activeMode.value = first.mode
                }
            }

            _telemetry.update {
                it.copy(lastShellLog = "Biblioteca sincronizada: ${sortedGames.size} juegos en app y widget")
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

    fun prepareGameLaunchState(packageName: String, appName: String) {
        bindShizukuIfReady()
        val entry = loadGameProfile(packageName, appName)
        _selectedGame.value = entry
        applyPerformanceMode(entry.mode, targetPackage = entry.packageName)
    }

    fun launchGameWithAutoOverlay(packageName: String, appName: String? = null) {
        val resolvedName = appName ?: try {
            val ai = appContext.packageManager.getApplicationInfo(packageName, 0)
            appContext.packageManager.getApplicationLabel(ai).toString()
        } catch (_: Exception) {
            packageName
        }
        prepareGameLaunchState(packageName, resolvedName)

        val svcIntent = Intent(appContext, OverlayTurboService::class.java).apply {
            putExtra(OverlayTurboService.EXTRA_AUTO_EXPAND, true)
            putExtra(OverlayTurboService.EXTRA_LAUNCHED_GAME, resolvedName)
        }
        try {
            ContextCompat.startForegroundService(appContext, svcIntent)
        } catch (_: Exception) {
        }

        val launchIntent = appContext.packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(launchIntent)
        }
    }

    fun launchSelectedGame() {
        val target = _selectedGame.value ?: return
        launchGameWithAutoOverlay(target.packageName, target.appName)
    }

    fun getAppIcon(packageName: String): Drawable? {
        return try {
            appContext.packageManager.getApplicationIcon(packageName)
        } catch (_: Exception) {
            null
        }
    }

    fun selectGame(game: GameEntry) {
        val persisted = loadGameProfile(game.packageName, game.appName)
        _selectedGame.value = persisted
        applyPerformanceMode(persisted.mode, targetPackage = persisted.packageName)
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
        saveGameProfile(updated)
        _games.update { list -> list.map { if (it.packageName == updated.packageName) updated else it } }
        persistCatalogForWidget(_games.value)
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
                saveGameProfile(updated)
                _games.update { list -> list.map { if (it.packageName == updated.packageName) updated else it } }
            }
        }
        persistCatalogForWidget(_games.value)

        scope.launch {
            val svc = turboService
            if (svc == null) {
                _telemetry.update {
                    it.copy(lastShellLog = "Modo ${mode.label} guardado • Conecta Shizuku para kernel")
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
                it.copy(lastShellLog = "${mode.badge} aplicado y sincronizado con widget")
            }
        }
    }

    fun captureGameScreenshot(onBeforeCapture: () -> Unit = {}) {
        soundEngine.playPreset(SoundPreset.CYBER_CLICK, _soundEnabled.value)
        scope.launch {
            val svc = turboService
            if (svc == null) {
                showSubtleOverlayNotice("Conecta Shizuku para capturar pantalla")
                return@launch
            }
            onBeforeCapture()
            delay(160L)
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val dir = "/sdcard/Pictures/HyperTurbo"
            val filePath = "$dir/HT_$stamp.png"
            svc.executeShell("mkdir -p $dir && screencap -p $filePath")
            svc.executeShell("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://$filePath")
            showSubtleOverlayNotice("✓ Captura guardada en Galería")
            _telemetry.update { it.copy(lastShellLog = "Captura guardada: HT_$stamp.png") }
        }
    }

    fun toggleScreenRecording() {
        soundEngine.playPreset(SoundPreset.SHIELD_LOCK, _soundEnabled.value)
        scope.launch {
            val svc = turboService
            if (svc == null) {
                showSubtleOverlayNotice("Conecta Shizuku para grabar pantalla")
                return@launch
            }
            if (!_isRecording.value) {
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val dir = "/sdcard/Movies/HyperTurbo"
                lastRecordingPath = "$dir/REC_$stamp.mp4"
                _isRecording.value = true
                _recordingSeconds.value = 0

                if (_cleanRecordHideOverlays.value) {
                    _suspendOverlaysForCleanCapture.value = true
                    delay(180L)
                } else {
                    showSubtleOverlayNotice("● Grabando partida (${_recordingQuality.value.label})")
                }

                recordJob?.cancel()
                recordJob = scope.launch {
                    while (isActive && _isRecording.value) {
                        delay(1000L)
                        _recordingSeconds.update { it + 1 }
                    }
                }

                val bitrate = _recordingQuality.value.bitRate
                svc.executeShell("mkdir -p $dir && nohup screenrecord --bit-rate $bitrate $lastRecordingPath >/dev/null 2>&1 &")
            } else {
                _isRecording.value = false
                _suspendOverlaysForCleanCapture.value = false
                recordJob?.cancel()
                svc.stopScreenRecord()
                delay(450L)
                if (lastRecordingPath.isNotBlank()) {
                    svc.executeShell("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://$lastRecordingPath")
                }
                showSubtleOverlayNotice("✓ Video guardado en Movies/HyperTurbo")
                _telemetry.update { it.copy(lastShellLog = "Grabación finalizada y guardada") }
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

    private fun readBatterySnapshot(): Pair<Int, Boolean> {
        return try {
            val ifilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val batteryStatus = appContext.registerReceiver(null, ifilter)
            val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 85
            val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            pct to charging
        } catch (_: Exception) {
            85 to false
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
        if (telemetryJob?.isActive == true) return
        telemetryJob = scope.launch {
            var prevRx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
            var prevTx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
            var prevTimeMs = System.currentTimeMillis()
            var tickCounter = 0

            while (isActive) {
                delay(1200L)
                tickCounter++

                val nowMs = System.currentTimeMillis()
                val elapsedSec = ((nowMs - prevTimeMs).coerceAtLeast(250L)) / 1000.0
                val currRx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
                val currTx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)

                val downKbps = (((currRx - prevRx).coerceAtLeast(0L) / 1024.0) / elapsedSec).toInt()
                val upKbps = (((currTx - prevTx).coerceAtLeast(0L) / 1024.0) / elapsedSec).toInt()
                prevRx = currRx
                prevTx = currTx
                prevTimeMs = nowMs

                val (batPct, charging) = readBatterySnapshot()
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

                        val pingVal = if (tickCounter % 3 == 0) {
                            svc.readPingLatency().toIntOrNull()?.takeIf { it >= 0 } ?: _telemetry.value.pingMs
                        } else {
                            _telemetry.value.pingMs
                        }

                        val avgBig = freqs.take(4).average().toFloat()
                        val loadFactor = (avgBig / 2600f).coerceIn(0.75f, 1.0f)
                        val dynamicFps = (_activeMode.value.estimatedFps * loadFactor).toInt()
                            .coerceIn(30, _activeMode.value.estimatedFps)

                        _telemetry.update {
                            it.copy(
                                coreFreqsMhz = freqs,
                                ramUsedMb = usedMb,
                                ramTotalMb = totalMb.coerceAtLeast(1L),
                                tempCelsius = temp,
                                realFps = dynamicFps,
                                netDownKbps = downKbps,
                                netUpKbps = upKbps,
                                pingMs = pingVal,
                                batteryPct = batPct,
                                isCharging = charging
                            )
                        }
                    } catch (_: Exception) {
                    }
                } else {
                    _telemetry.update {
                        it.copy(
                            realFps = _activeMode.value.estimatedFps,
                            netDownKbps = downKbps,
                            netUpKbps = upKbps,
                            batteryPct = batPct,
                            isCharging = charging
                        )
                    }
                }
            }
        }
    }
}

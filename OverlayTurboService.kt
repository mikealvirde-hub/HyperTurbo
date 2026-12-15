package com.mikebear.hyperturbo

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class OverlayTurboService : Service() {

    companion object {
        const val EXTRA_AUTO_EXPAND = "extra_auto_expand"
        const val EXTRA_LAUNCHED_GAME = "extra_launched_game"
        const val EXTRA_TARGET_PACKAGE = "extra_target_package"
    }

    private var windowManager: WindowManager? = null
    private var sidePanelView: ComposeView? = null
    private var miniHudView: ComposeView? = null
    private lateinit var controller: TurboController
    private val autoExpandTrigger = mutableStateOf(true)
    private val serviceScope = CoroutineScope(Dispatchers.IO)
    private var gameWatchdogJob: Job? = null

    private val lifecycleOwner = object : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val store = ViewModelStore()
        private val savedStateController = SavedStateRegistryController.create(this)

        init {
            savedStateController.performRestore(null)
            registry.currentState = Lifecycle.State.RESUMED
        }

        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore: ViewModelStore get() = store
        override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry
    }

    override fun onCreate() {
        super.onCreate()
        controller = TurboController.getInstance(this)
        controller.bindShizukuIfReady()
        startForegroundNotification()
        if (Settings.canDrawOverlays(this)) {
            windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            attachMiniTelemetryHud()
            attachSidePanel()
        } else {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.getBooleanExtra(EXTRA_AUTO_EXPAND, false) == true) {
            autoExpandTrigger.value = true
            val gameName = intent.getStringExtra(EXTRA_LAUNCHED_GAME)
            if (!gameName.isNullOrBlank()) {
                controller.showSubtleOverlayNotice("▶ $gameName • Barra HyperTurbo activa")
            }
        }
        val targetPkg = intent?.getStringExtra(EXTRA_TARGET_PACKAGE)
        if (!targetPkg.isNullOrBlank()) {
            startGameCloseWatchdog(targetPkg)
        }
        return START_STICKY
    }

    private fun startGameCloseWatchdog(targetPackage: String) {
        gameWatchdogJob?.cancel()
        gameWatchdogJob = serviceScope.launch {
            // Give the game 4 seconds to cold-boot before monitoring exit
            delay(4000L)
            var seenRunning = false
            var missingStreak = 0

            while (isActive) {
                val alive = controller.isPackageCurrentlyAlive(targetPackage)
                if (alive) {
                    seenRunning = true
                    missingStreak = 0
                } else if (seenRunning) {
                    missingStreak++
                    if (missingStreak >= 2) {
                        stopSelf()
                        break
                    }
                }
                delay(1800L)
            }
        }
    }

    private fun startForegroundNotification() {
        val channelId = "hyperturbo_overlay_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "HyperTurbo D7400 HUD y Barra Lateral",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
        val notification: Notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
                .setContentTitle("HyperTurbo D7400 v5 Activo")
                .setContentText("Mini-HUD y Barra lateral • Creador: Mike 🐻")
                .setSmallIcon(R.mipmap.ic_launcher)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("HyperTurbo D7400 v5 Activo")
                .setContentText("Mini-HUD y Barra lateral • Creador: Mike 🐻")
                .setSmallIcon(R.mipmap.ic_launcher)
                .build()
        }
        startForeground(1042, notification)
    }

    private fun attachMiniTelemetryHud() {
        val hudParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 24
            y = 18
        }

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            setContent {
                val hudEnabled by controller.miniHudEnabled.collectAsState()
                val suspendClean by controller.suspendOverlaysForCleanCapture.collectAsState()
                val telemetry by controller.telemetry.collectAsState()
                val activeMode by controller.activeMode.collectAsState()
                val isRecording by controller.isRecording.collectAsState()
                val recSecs by controller.recordingSeconds.collectAsState()

                AnimatedVisibility(
                    visible = hudEnabled && !suspendClean,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    hudParams.x = (hudParams.x - dragAmount.x.toInt()).coerceAtLeast(0)
                                    hudParams.y = (hudParams.y + dragAmount.y.toInt()).coerceAtLeast(0)
                                    try {
                                        windowManager?.updateViewLayout(this@apply, hudParams)
                                    } catch (_: Exception) {
                                    }
                                }
                            }
                            .clip(RoundedCornerShape(50))
                            .background(Color(0x99070B14))
                            .border(1.dp, activeMode.accentColor.copy(alpha = 0.45f), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        if (isRecording) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFFF1744))
                            )
                            Text(
                                text = String.format("%02d:%02d", recSecs / 60, recSecs % 60),
                                color = Color(0xFFFF5252),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Text(
                            text = "${telemetry.realFps} FPS",
                            color = activeMode.accentColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(text = "•", color = Color(0xFF56637A), fontSize = 10.sp)
                        Text(
                            text = "↓${formatNetSpeed(telemetry.netDownKbps)}",
                            color = Color(0xFFE0E8F5),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(text = "•", color = Color(0xFF56637A), fontSize = 10.sp)
                        Text(
                            text = "${telemetry.pingMs}ms",
                            color = if (telemetry.pingMs < 60) Color(0xFF00E676) else Color(0xFFFFAB00),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(text = "•", color = Color(0xFF56637A), fontSize = 10.sp)
                        Text(
                            text = "${telemetry.tempCelsius}°C",
                            color = Color(0xFFBAC5D9),
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (telemetry.isCharging) {
                                Icon(
                                    imageVector = Icons.Rounded.BatteryChargingFull,
                                    contentDescription = null,
                                    tint = Color(0xFF00E676),
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                            Text(
                                text = "${telemetry.batteryPct}%",
                                color = Color(0xFFBAC5D9),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }

        miniHudView = view
        windowManager?.addView(view, hudParams)
    }

    private fun attachSidePanel() {
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
        }

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            setContent {
                var expanded by remember { autoExpandTrigger }
                val suspendClean by controller.suspendOverlaysForCleanCapture.collectAsState()
                val activeMode by controller.activeMode.collectAsState()
                val telemetry by controller.telemetry.collectAsState()
                val subtleNotice by controller.overlayToastMessage.collectAsState()
                val isRecording by controller.isRecording.collectAsState()
                val recSecs by controller.recordingSeconds.collectAsState()
                val miniHudEnabled by controller.miniHudEnabled.collectAsState()

                AnimatedVisibility(visible = !suspendClean, enter = fadeIn(), exit = fadeOut()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AnimatedVisibility(
                            visible = expanded,
                            enter = slideInHorizontally() + fadeIn(),
                            exit = slideOutHorizontally() + fadeOut()
                        ) {
                            val panelShape = CutCornerShape(topEnd = 20.dp, bottomEnd = 20.dp)
                            Column(
                                modifier = Modifier
                                    .width(286.dp)
                                    .clip(panelShape)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color(0xF50B101D), Color(0xF5121A2E))
                                        )
                                    )
                                    .border(1.4.dp, activeMode.accentColor, panelShape)
                                    .padding(14.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        HyperTurboBrandLogo(
                                            accent = activeMode.accentColor,
                                            secondary = activeMode.secondaryColor,
                                            modifier = Modifier.size(30.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = "HYPERTURBO D7400",
                                                color = Color.White,
                                                fontWeight = FontWeight.Black,
                                                fontSize = 12.sp
                                            )
                                            Text(
                                                text = "Creador: Mike 🐻",
                                                color = activeMode.secondaryColor,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Cerrar",
                                        tint = Color(0xFF9AA5B8),
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clickable { stopSelf() }
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF161E31))
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Column {
                                        Text("FPS", color = Color(0xFF8C99B0), fontSize = 9.sp)
                                        Text(
                                            "${telemetry.realFps}",
                                            color = activeMode.accentColor,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 14.sp
                                        )
                                    }
                                    Column {
                                        Text("RED / PING", color = Color(0xFF8C99B0), fontSize = 9.sp)
                                        Text(
                                            "${telemetry.pingMs}ms",
                                            color = Color(0xFF00E676),
                                            fontWeight = FontWeight.ExtraBold,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 14.sp
                                        )
                                    }
                                    Column {
                                        Text("TEMP / BAT", color = Color(0xFF8C99B0), fontSize = 9.sp)
                                        Text(
                                            "${telemetry.tempCelsius}° • ${telemetry.batteryPct}%",
                                            color = activeMode.secondaryColor,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    PerformanceMode.entries.forEach { mode ->
                                        val isSel = activeMode == mode
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(
                                                    if (isSel) mode.accentColor else Color(0xFF1A2338)
                                                )
                                                .clickable { controller.applyPerformanceMode(mode) }
                                                .padding(vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = mode.shortLabel,
                                                color = if (isSel) Color(0xFF07090E) else Color.White,
                                                fontWeight = FontWeight.Black,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF1E2840))
                                            .clickable {
                                                controller.captureGameScreenshot {
                                                    expanded = false
                                                }
                                            }
                                            .padding(vertical = 8.dp)
                                    ) {
                                        Icon(Icons.Rounded.CameraAlt, contentDescription = null, tint = activeMode.secondaryColor, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Captura", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isRecording) Color(0x4DFF1744) else Color(0xFF1E2840))
                                            .border(
                                                1.dp,
                                                if (isRecording) Color(0xFFFF1744) else Color.Transparent,
                                                RoundedCornerShape(10.dp)
                                            )
                                            .clickable { controller.toggleScreenRecording() }
                                            .padding(vertical = 8.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
                                            contentDescription = null,
                                            tint = Color(0xFFFF5252),
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (isRecording) String.format("%02d:%02d", recSecs / 60, recSecs % 60) else "Grabar",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF1E2840))
                                            .clickable { controller.purgeRamAndBoost() }
                                            .padding(vertical = 8.dp)
                                    ) {
                                        Icon(Icons.Rounded.Memory, contentDescription = null, tint = activeMode.accentColor, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Limpiar RAM", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (miniHudEnabled) activeMode.accentColor.copy(alpha = 0.2f) else Color(0xFF1E2840))
                                            .clickable { controller.setMiniHudEnabled(!miniHudEnabled) }
                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = "HUD",
                                            color = if (miniHudEnabled) activeMode.accentColor else Color(0xFF9AA5B8),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF1E2840))
                                            .clickable { expanded = false }
                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        Icon(Icons.Rounded.Speed, contentDescription = null, tint = Color(0xFF9AA5B8), modifier = Modifier.size(14.dp))
                                    }
                                }

                                AnimatedVisibility(visible = subtleNotice != null) {
                                    Column {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color(0xB3090E1A))
                                                .border(1.dp, activeMode.accentColor.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = subtleNotice.orEmpty(),
                                                color = Color(0xFFE2E8F4),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        val tabShape = CutCornerShape(topEnd = 12.dp, bottomEnd = 12.dp)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(tabShape)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xEB0E1422), Color(0xEB182238))
                                    )
                                )
                                .border(1.4.dp, activeMode.accentColor, tabShape)
                                .clickable { expanded = !expanded }
                                .padding(horizontal = 6.dp, vertical = 22.dp)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = "HyperTurbo",
                                    tint = activeMode.accentColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(22.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(activeMode.secondaryColor)
                                )
                            }
                        }
                    }
                }
            }
        }

        sidePanelView = view
        windowManager?.addView(view, params)
    }

    override fun onDestroy() {
        super.onDestroy()
        gameWatchdogJob?.cancel()
        sidePanelView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
        }
        miniHudView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

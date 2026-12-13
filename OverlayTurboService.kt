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
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Speed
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
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

class OverlayTurboService : Service() {

    companion object {
        const val EXTRA_GAME_PACKAGE = "extra_game_package"
        const val EXTRA_GAME_NAME = "extra_game_name"
        const val EXTRA_GAME_MODE = "extra_game_mode"
    }

    private var windowManager: WindowManager? = null
    private var overlayView: ComposeView? = null
    private lateinit var controller: TurboController

    private var activeGameName by mutableStateOf("Sesión Game Turbo")
    private var activeGamePackage by mutableStateOf<String?>(null)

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
        controller = TurboController(this)
        controller.bindShizukuIfReady()
        startForegroundNotification()
        if (Settings.canDrawOverlays(this)) {
            attachSidePanel()
        } else {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.let {
            val gameName = it.getStringExtra(EXTRA_GAME_NAME)
            val gamePkg = it.getStringExtra(EXTRA_GAME_PACKAGE)
            val modeName = it.getStringExtra(EXTRA_GAME_MODE)

            if (!gameName.isNullOrBlank()) {
                activeGameName = gameName
            }
            if (!gamePkg.isNullOrBlank()) {
                activeGamePackage = gamePkg
            }
            if (!modeName.isNullOrBlank()) {
                val parsedMode = runCatching { PerformanceMode.valueOf(modeName) }.getOrNull()
                if (parsedMode != null) {
                    controller.applyPerformanceMode(parsedMode, targetPackage = gamePkg)
                }
            }
        }
        return START_STICKY
    }

    private fun startForegroundNotification() {
        val channelId = "hyperturbo_overlay_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "HyperTurbo D7400 Barra Lateral",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
        val notification: Notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
                .setContentTitle("HyperTurbo D7400 Activo")
                .setContentText("Barra lateral flotante • Creador: Mike 🐻")
                .setSmallIcon(R.mipmap.ic_launcher)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("HyperTurbo D7400 Activo")
                .setContentText("Barra lateral flotante • Creador: Mike 🐻")
                .setSmallIcon(R.mipmap.ic_launcher)
                .build()
        }
        startForeground(1042, notification)
    }

    private fun attachSidePanel() {
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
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
                var expanded by remember { mutableStateOf(false) }
                val activeMode by controller.activeMode.collectAsState()
                val telemetry by controller.telemetry.collectAsState()

                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedVisibility(
                        visible = expanded,
                        enter = slideInHorizontally() + fadeIn(),
                        exit = slideOutHorizontally() + fadeOut()
                    ) {
                        val panelShape = CutCornerShape(topEnd = 20.dp, bottomEnd = 20.dp)
                        Column(
                            modifier = Modifier
                                .width(285.dp)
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
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    HyperTurboBrandLogo(
                                        accent = activeMode.accentColor,
                                        secondary = activeMode.secondaryColor,
                                        modifier = Modifier.size(30.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = activeGameName,
                                            color = Color.White,
                                            fontWeight = FontWeight.Black,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "HyperTurbo D7400 • Creador: Mike 🐻",
                                            color = activeMode.secondaryColor,
                                            fontSize = 9.sp,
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
                                        "${activeMode.estimatedFps}",
                                        color = activeMode.accentColor,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 14.sp
                                    )
                                }
                                Column {
                                    Text("TEMP", color = Color(0xFF8C99B0), fontSize = 9.sp)
                                    Text(
                                        "${telemetry.tempCelsius}°C",
                                        color = Color.White,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 14.sp
                                    )
                                }
                                Column {
                                    Text("A78 MAX", color = Color(0xFF8C99B0), fontSize = 9.sp)
                                    Text(
                                        "${telemetry.coreFreqsMhz.firstOrNull() ?: 2400}MHz",
                                        color = activeMode.secondaryColor,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 13.sp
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
                                            .clickable {
                                                controller.applyPerformanceMode(mode, targetPackage = activeGamePackage)
                                            }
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

                            Spacer(modifier = Modifier.height(10.dp))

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
                                    Text("RAM", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF1E2840))
                                        .clickable {
                                            expanded = false
                                            val homeIntent = Intent(this@OverlayTurboService, MainActivity::class.java).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            startActivity(homeIntent)
                                        }
                                        .padding(vertical = 8.dp)
                                ) {
                                    Icon(Icons.Rounded.Home, contentDescription = null, tint = activeMode.secondaryColor, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Hub", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text("Ocultar", color = Color(0xFF9AA5B8), fontSize = 11.sp)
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

        overlayView = view
        windowManager?.addView(view, params)
    }

    override fun onDestroy() {
        super.onDestroy()
        overlayView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
        }
        controller.unbind()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

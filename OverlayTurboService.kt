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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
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

class OverlayTurboService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayView: ComposeView? = null
    private lateinit var controller: TurboController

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

    private fun startForegroundNotification() {
        val channelId = "hyperturbo_overlay_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "HyperTurbo D7400 Panel Lateral",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
        val notification: Notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
                .setContentTitle("HyperTurbo D7400 Activo")
                .setContentText("Panel lateral listo • Creador: Mike 🐻")
                .setSmallIcon(android.R.drawable.ic_menu_manage)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("HyperTurbo D7400 Activo")
                .setContentText("Panel lateral listo • Creador: Mike 🐻")
                .setSmallIcon(android.R.drawable.ic_menu_manage)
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
                if (!expanded) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp))
                            .background(Color(0xE6111624))
                            .border(1.dp, Color(0xFFFF3D00), RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp))
                            .clickable { expanded = true }
                            .padding(horizontal = 8.dp, vertical = 18.dp)
                    ) {
                        Text(
                            text = "HT",
                            color = Color(0xFFFF3D00),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .width(220.dp)
                            .clip(RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp))
                            .background(Color(0xF2101420))
                            .border(1.dp, Color(0xFFFF3D00), RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp))
                            .padding(14.dp)
                    ) {
                        Text("HyperTurbo D7400", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("Creador: Mike 🐻", color = Color(0xFFFF3D00), fontSize = 11.sp)
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { controller.applyPerformanceMode(PerformanceMode.TURBO_PRO) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF3D00), contentColor = Color.Black)
                        ) {
                            Text("Turbo Pro", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Button(
                            onClick = { controller.purgeRamAndBoost() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F283D), contentColor = Color.White)
                        ) {
                            Text("Purgar RAM", fontSize = 12.sp)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = "Ocultar",
                                color = Color(0xFF9AA5B8),
                                fontSize = 12.sp,
                                modifier = Modifier.clickable { expanded = false }.padding(4.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Cerrar",
                                color = Color(0xFFFF6E40),
                                fontSize = 12.sp,
                                modifier = Modifier.clickable { stopSelf() }.padding(4.dp)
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

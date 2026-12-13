package com.mikebear.hyperturbo

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {

    private lateinit var controller: TurboController

    private val shizukuPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            controller.bindShizukuIfReady()
        }
    }

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            controller.bindShizukuIfReady()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = TurboController(this)
        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)

        requestShizukuPermissionIfNeeded()
        controller.scanInstalledGames()

        setContent {
            Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF07090E)) {
                HyperTurboDashboard(
                    controller = controller,
                    onOpenFloatingOverlay = { openOverlayWithPermissionCheck() }
                )
            }
        }
    }

    private fun requestShizukuPermissionIfNeeded() {
        try {
            if (Shizuku.pingBinder()) {
                if (Shizuku.isPreV11()) {
                    val perm = "moe.shizuku.manager.permission.API_V23"
                    if (ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED) {
                        shizukuPermissionLauncher.launch(perm)
                    } else {
                        controller.bindShizukuIfReady()
                    }
                } else if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                    Shizuku.requestPermission(1001)
                } else {
                    controller.bindShizukuIfReady()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun openOverlayWithPermissionCheck() {
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } else {
            val selected = controller.selectedGame.value
            val svcIntent = Intent(this, OverlayTurboService::class.java).apply {
                if (selected != null) {
                    putExtra(OverlayTurboService.EXTRA_GAME_PACKAGE, selected.packageName)
                    putExtra(OverlayTurboService.EXTRA_GAME_NAME, selected.appName)
                    putExtra(OverlayTurboService.EXTRA_GAME_MODE, selected.mode.name)
                }
            }
            ContextCompat.startForegroundService(this, svcIntent)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        controller.unbind()
    }
}

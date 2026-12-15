package com.mikebear.hyperturbo

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import org.json.JSONArray
import java.util.Locale

class WidgetLaunchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent.getStringExtra(HyperTurboWidgetProvider.EXTRA_GAME_PACKAGE)
        val appName = intent.getStringExtra(HyperTurboWidgetProvider.EXTRA_GAME_NAME) ?: pkg ?: "Juego"

        if (!pkg.isNullOrBlank()) {
            val controller = TurboController.getInstance(this)
            controller.prepareGameLaunchState(pkg, appName)

            if (Settings.canDrawOverlays(this)) {
                val svcIntent = Intent(this, OverlayTurboService::class.java).apply {
                    putExtra(OverlayTurboService.EXTRA_AUTO_EXPAND, true)
                    putExtra(OverlayTurboService.EXTRA_LAUNCHED_GAME, appName)
                }
                ContextCompat.startForegroundService(this, svcIntent)
            }

            Handler(Looper.getMainLooper()).postDelayed({
                val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(launchIntent)
                }
                finish()
            }, 220L)
        } else {
            finish()
        }
    }
}

class HyperTurboWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_WIDGET_MODE = "com.mikebear.hyperturbo.ACTION_WIDGET_MODE"
        const val ACTION_WIDGET_REFRESH = "com.mikebear.hyperturbo.ACTION_WIDGET_REFRESH"
        const val EXTRA_GAME_PACKAGE = "extra_game_package"
        const val EXTRA_GAME_NAME = "extra_game_name"

        private val SLOT_IDS = intArrayOf(
            R.id.slot_game_0,
            R.id.slot_game_1,
            R.id.slot_game_2,
            R.id.slot_game_3
        )

        fun updateWidgetInstance(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
            val prefs = context.getSharedPreferences("hyperturbo_games_prefs", Context.MODE_PRIVATE)
            val modeName = prefs.getString("widget_active_mode", PerformanceMode.TURBO_PRO.name)
            val mode = runCatching { PerformanceMode.valueOf(modeName ?: "") }.getOrDefault(PerformanceMode.TURBO_PRO)
            val tempStr = prefs.getString("widget_temp", "38.0") ?: "38.0"
            val ramPctStr = prefs.getString("widget_ram_pct", "45%") ?: "45%"
            val catalogRaw = prefs.getString("cached_widget_catalog", "[]") ?: "[]"

            val views = RemoteViews(context.packageName, R.layout.widget_hyperturbo)
            views.setTextViewText(R.id.widget_mode_btn, mode.badge)
            views.setTextViewText(R.id.widget_telemetry, "${tempStr}°C • RAM $ramPctStr • ${mode.label}")

            val modeIntent = Intent(context, HyperTurboWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_MODE
            }
            views.setOnClickPendingIntent(
                R.id.widget_mode_btn,
                PendingIntent.getBroadcast(
                    context,
                    101,
                    modeIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

            val refreshIntent = Intent(context, HyperTurboWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_REFRESH
            }
            views.setOnClickPendingIntent(
                R.id.widget_refresh_btn,
                PendingIntent.getBroadcast(
                    context,
                    102,
                    refreshIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

            val openAppIntent = Intent(context, MainActivity::class.java)
            views.setOnClickPendingIntent(
                R.id.widget_logo,
                PendingIntent.getActivity(
                    context,
                    103,
                    openAppIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

            val arr = runCatching { JSONArray(catalogRaw) }.getOrDefault(JSONArray())
            val count = arr.length()

            if (count == 0) {
                views.setViewVisibility(R.id.widget_cards_row, View.GONE)
                views.setViewVisibility(R.id.widget_empty_view, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_cards_row, View.VISIBLE)
                views.setViewVisibility(R.id.widget_empty_view, View.GONE)

                for (i in SLOT_IDS.indices) {
                    val slotId = SLOT_IDS[i]
                    if (i < count) {
                        val obj = arr.getJSONObject(i)
                        val pkg = obj.optString("pkg")
                        val name = obj.optString("name")
                        val gModeName = obj.optString("mode", mode.name)
                        val gMode = runCatching { PerformanceMode.valueOf(gModeName) }.getOrDefault(mode)

                        val cardViews = RemoteViews(context.packageName, R.layout.widget_game_item)
                        cardViews.setTextViewText(R.id.widget_item_badge, gMode.shortLabel.uppercase(Locale.US))
                        cardViews.setTextViewText(R.id.widget_item_name, name)

                        val bmp = loadAppIconBitmap(context, pkg)
                        if (bmp != null) {
                            cardViews.setImageViewBitmap(R.id.widget_item_icon, bmp)
                        } else {
                            cardViews.setImageViewResource(R.id.widget_item_icon, R.mipmap.ic_launcher)
                        }

                        val launchIntent = Intent(context, WidgetLaunchActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            putExtra(EXTRA_GAME_PACKAGE, pkg)
                            putExtra(EXTRA_GAME_NAME, name)
                        }
                        val pendingLaunch = PendingIntent.getActivity(
                            context,
                            300 + i,
                            launchIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        cardViews.setOnClickPendingIntent(R.id.widget_item_container, pendingLaunch)

                        views.removeAllViews(slotId)
                        views.addView(slotId, cardViews)
                        views.setViewVisibility(slotId, View.VISIBLE)
                    } else {
                        views.setViewVisibility(slotId, View.GONE)
                    }
                }
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun loadAppIconBitmap(context: Context, packageName: String): Bitmap? {
            return try {
                val drawable: Drawable = context.packageManager.getApplicationIcon(packageName)
                if (drawable is BitmapDrawable && drawable.bitmap != null) {
                    Bitmap.createScaledBitmap(drawable.bitmap, 112, 112, true)
                } else {
                    val bmp = Bitmap.createBitmap(112, 112, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    drawable.setBounds(0, 0, canvas.width, canvas.height)
                    drawable.draw(canvas)
                    bmp
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            updateWidgetInstance(context, appWidgetManager, id)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val controller = TurboController.getInstance(context)
        when (intent.action) {
            ACTION_WIDGET_MODE -> {
                val nextMode = when (controller.activeMode.value) {
                    PerformanceMode.ECO -> PerformanceMode.BALANCED
                    PerformanceMode.BALANCED -> PerformanceMode.TURBO_PRO
                    PerformanceMode.TURBO_PRO -> PerformanceMode.ECO
                }
                controller.applyPerformanceMode(nextMode)
            }
            ACTION_WIDGET_REFRESH -> {
                controller.scanInstalledGames()
            }
        }
        val mgr = AppWidgetManager.getInstance(context)
        val ids = mgr.getAppWidgetIds(ComponentName(context, HyperTurboWidgetProvider::class.java))
        for (id in ids) {
            updateWidgetInstance(context, mgr, id)
        }
    }
}

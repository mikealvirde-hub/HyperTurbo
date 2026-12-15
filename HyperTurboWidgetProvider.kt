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
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import org.json.JSONArray
import java.util.Locale

class WidgetLaunchActivity : Activity() {

    private var launched = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.apply {
            setLayout(1, 1)
            setGravity(Gravity.TOP or Gravity.START)
            addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !launched) {
            launched = true
            executeGameAndOverlayLaunch()
        }
    }

    override fun onResume() {
        super.onResume()
        Handler(Looper.getMainLooper()).postDelayed({
            if (!launched) {
                launched = true
                executeGameAndOverlayLaunch()
            }
        }, 120L)
    }

    private fun executeGameAndOverlayLaunch() {
        val pkg = intent.getStringExtra(HyperTurboWidgetProvider.EXTRA_GAME_PACKAGE)
        val appName = intent.getStringExtra(HyperTurboWidgetProvider.EXTRA_GAME_NAME) ?: pkg ?: "Juego"

        if (!pkg.isNullOrBlank()) {
            val controller = TurboController.getInstance(this)
            controller.prepareGameLaunchState(pkg, appName)

            if (!Settings.canDrawOverlays(this)) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(permIntent)
                finish()
                return
            }

            val svcIntent = Intent(this, OverlayTurboService::class.java).apply {
                putExtra(OverlayTurboService.EXTRA_AUTO_EXPAND, true)
                putExtra(OverlayTurboService.EXTRA_LAUNCHED_GAME, appName)
                putExtra(OverlayTurboService.EXTRA_TARGET_PACKAGE, pkg)
            }
            try {
                ContextCompat.startForegroundService(this, svcIntent)
            } catch (_: Exception) {
                startService(svcIntent)
            }

            Handler(Looper.getMainLooper()).postDelayed({
                val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(launchIntent)
                }
                finish()
            }, 300L)
        } else {
            finish()
        }
    }
}

class HyperTurboWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_WIDGET_MODE_ECO = "com.mikebear.hyperturbo.ACTION_WIDGET_MODE_ECO"
        const val ACTION_WIDGET_MODE_BAL = "com.mikebear.hyperturbo.ACTION_WIDGET_MODE_BAL"
        const val ACTION_WIDGET_MODE_TURBO = "com.mikebear.hyperturbo.ACTION_WIDGET_MODE_TURBO"
        const val ACTION_WIDGET_REFRESH = "com.mikebear.hyperturbo.ACTION_WIDGET_REFRESH"
        const val EXTRA_GAME_PACKAGE = "extra_game_package"
        const val EXTRA_GAME_NAME = "extra_game_name"

        private val SLOT_IDS = intArrayOf(
            R.id.slot_game_0,
            R.id.slot_game_1,
            R.id.slot_game_2,
            R.id.slot_game_3
        )

        fun updateWidgetTelemetryOnly(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            cpuMhz: Int,
            tempStr: String,
            ramPctStr: String
        ) {
            val partial = RemoteViews(context.packageName, R.layout.widget_hyperturbo)
            partial.setTextViewText(
                R.id.widget_telemetry,
                "A78: ${cpuMhz} MHz • Temp: ${tempStr}°C • RAM: $ramPctStr"
            )
            appWidgetManager.partiallyUpdateAppWidget(appWidgetId, partial)
        }

        fun updateWidgetInstance(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
            val prefs = context.getSharedPreferences("hyperturbo_games_prefs", Context.MODE_PRIVATE)
            val modeName = prefs.getString("widget_active_mode", PerformanceMode.TURBO_PRO.name)
            val mode = runCatching { PerformanceMode.valueOf(modeName ?: "") }.getOrDefault(PerformanceMode.TURBO_PRO)
            val tempStr = prefs.getString("widget_temp", "38.0") ?: "38.0"
            val ramPctStr = prefs.getString("widget_ram_pct", "53%") ?: "53%"
            val cpuMhzStr = prefs.getString("widget_cpu_mhz", "2450") ?: "2450"
            val catalogRaw = prefs.getString("cached_widget_catalog", "[]") ?: "[]"

            val views = RemoteViews(context.packageName, R.layout.widget_hyperturbo)
            views.setTextViewText(
                R.id.widget_telemetry,
                "A78: ${cpuMhzStr} MHz • Temp: ${tempStr}°C • RAM: $ramPctStr"
            )

            views.setInt(
                R.id.widget_btn_eco,
                "setBackgroundResource",
                if (mode == PerformanceMode.ECO) R.drawable.bg_widget_chip_eco else 0
            )
            views.setTextColor(
                R.id.widget_btn_eco,
                if (mode == PerformanceMode.ECO) Color.parseColor("#07090E") else Color.parseColor("#9AA8C2")
            )

            views.setInt(
                R.id.widget_btn_bal,
                "setBackgroundResource",
                if (mode == PerformanceMode.BALANCED) R.drawable.bg_widget_chip_bal else 0
            )
            views.setTextColor(
                R.id.widget_btn_bal,
                if (mode == PerformanceMode.BALANCED) Color.WHITE else Color.parseColor("#9AA8C2")
            )

            views.setInt(
                R.id.widget_btn_turbo,
                "setBackgroundResource",
                if (mode == PerformanceMode.TURBO_PRO) R.drawable.bg_widget_chip_accent else 0
            )
            views.setTextColor(
                R.id.widget_btn_turbo,
                if (mode == PerformanceMode.TURBO_PRO) Color.parseColor("#07090E") else Color.parseColor("#9AA8C2")
            )

            views.setOnClickPendingIntent(
                R.id.widget_btn_eco,
                buildBroadcastPending(context, 111, ACTION_WIDGET_MODE_ECO)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_bal,
                buildBroadcastPending(context, 112, ACTION_WIDGET_MODE_BAL)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_turbo,
                buildBroadcastPending(context, 113, ACTION_WIDGET_MODE_TURBO)
            )
            views.setOnClickPendingIntent(
                R.id.widget_refresh_btn,
                buildBroadcastPending(context, 114, ACTION_WIDGET_REFRESH)
            )

            val openAppIntent = Intent(context, MainActivity::class.java)
            views.setOnClickPendingIntent(
                R.id.widget_logo,
                PendingIntent.getActivity(
                    context,
                    115,
                    openAppIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

            val arr = runCatching { JSONArray(catalogRaw) }.getOrDefault(JSONArray())
            val count = arr.length()
            views.setTextViewText(R.id.widget_count_tag, "WIDGET • $count JUEGOS")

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

                        val badgeColor = when (gMode) {
                            PerformanceMode.ECO -> Color.parseColor("#00E5FF")
                            PerformanceMode.BALANCED -> Color.parseColor("#64B5F6")
                            PerformanceMode.TURBO_PRO -> Color.parseColor("#FFAB00")
                        }
                        cardViews.setTextColor(R.id.widget_item_badge, badgeColor)

                        val playBg = when (gMode) {
                            PerformanceMode.ECO -> R.drawable.bg_widget_chip_eco
                            PerformanceMode.BALANCED -> R.drawable.bg_widget_chip_bal
                            PerformanceMode.TURBO_PRO -> R.drawable.bg_widget_chip_accent
                        }
                        cardViews.setInt(R.id.widget_item_play, "setBackgroundResource", playBg)
                        cardViews.setTextColor(
                            R.id.widget_item_play,
                            if (gMode == PerformanceMode.BALANCED) Color.WHITE else Color.parseColor("#07090E")
                        )

                        val bmp = loadRoundedAppIconBitmap(context, pkg)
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
                        cardViews.setOnClickPendingIntent(R.id.widget_item_play, pendingLaunch)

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

        private fun buildBroadcastPending(context: Context, reqCode: Int, actionStr: String): PendingIntent {
            val intent = Intent(context, HyperTurboWidgetProvider::class.java).apply {
                action = actionStr
            }
            return PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun loadRoundedAppIconBitmap(context: Context, packageName: String): Bitmap? {
            return try {
                val drawable: Drawable = context.packageManager.getApplicationIcon(packageName)
                val size = 128
                val rawBmp = if (drawable is BitmapDrawable && drawable.bitmap != null) {
                    Bitmap.createScaledBitmap(drawable.bitmap, size, size, true)
                } else {
                    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    drawable.setBounds(0, 0, canvas.width, canvas.height)
                    drawable.draw(canvas)
                    bmp
                }
                val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(output)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                val rect = Rect(0, 0, size, size)
                val rectF = RectF(rect)
                canvas.drawRoundRect(rectF, 28f, 28f, paint)
                paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
                canvas.drawBitmap(rawBmp, rect, rect, paint)
                output
            } catch (_: Exception) {
                null
            }
        }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        TurboController.getInstance(context).bindShizukuIfReady()
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        TurboController.getInstance(context).bindShizukuIfReady()
        for (id in appWidgetIds) {
            updateWidgetInstance(context, appWidgetManager, id)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val controller = TurboController.getInstance(context)
        controller.bindShizukuIfReady()
        when (intent.action) {
            ACTION_WIDGET_MODE_ECO -> controller.applyPerformanceMode(PerformanceMode.ECO)
            ACTION_WIDGET_MODE_BAL -> controller.applyPerformanceMode(PerformanceMode.BALANCED)
            ACTION_WIDGET_MODE_TURBO -> controller.applyPerformanceMode(PerformanceMode.TURBO_PRO)
            ACTION_WIDGET_REFRESH -> controller.scanInstalledGames()
        }
        val mgr = AppWidgetManager.getInstance(context)
        val ids = mgr.getAppWidgetIds(ComponentName(context, HyperTurboWidgetProvider::class.java))
        for (id in ids) {
            updateWidgetInstance(context, mgr, id)
        }
    }
}

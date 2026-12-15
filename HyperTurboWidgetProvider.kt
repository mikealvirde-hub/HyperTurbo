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
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import org.json.JSONArray
import java.util.Locale

class WidgetLaunchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent.getStringExtra(HyperTurboWidgetProvider.EXTRA_GAME_PACKAGE)
        val appName = intent.getStringExtra(HyperTurboWidgetProvider.EXTRA_GAME_NAME)
        if (!pkg.isNullOrBlank()) {
            TurboController.getInstance(this).launchGameWithAutoOverlay(pkg, appName)
        }
        finish()
    }
}

class HyperTurboWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_WIDGET_MODE = "com.mikebear.hyperturbo.ACTION_WIDGET_MODE"
        const val ACTION_WIDGET_REFRESH = "com.mikebear.hyperturbo.ACTION_WIDGET_REFRESH"
        const val EXTRA_GAME_PACKAGE = "extra_game_package"
        const val EXTRA_GAME_NAME = "extra_game_name"

        fun updateWidgetInstance(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
            val prefs = context.getSharedPreferences("hyperturbo_games_prefs", Context.MODE_PRIVATE)
            val modeName = prefs.getString("widget_active_mode", PerformanceMode.TURBO_PRO.name)
            val mode = runCatching { PerformanceMode.valueOf(modeName ?: "") }.getOrDefault(PerformanceMode.TURBO_PRO)
            val tempStr = prefs.getString("widget_temp", "38.2") ?: "38.2"
            val catalogRaw = prefs.getString("cached_widget_catalog", "[]") ?: "[]"
            val hasGames = runCatching { JSONArray(catalogRaw).length() > 0 }.getOrDefault(false)

            val views = RemoteViews(context.packageName, R.layout.widget_hyperturbo)
            views.setTextViewText(R.id.widget_mode_btn, mode.badge)
            views.setTextViewText(R.id.widget_telemetry, "${tempStr}°C • ${mode.label} • Mike 🐻")

            val modeIntent = Intent(context, HyperTurboWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_MODE
            }
            val modePending = PendingIntent.getBroadcast(
                context,
                101,
                modeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_mode_btn, modePending)

            val refreshIntent = Intent(context, HyperTurboWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_REFRESH
            }
            val refreshPending = PendingIntent.getBroadcast(
                context,
                102,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPending)

            val openAppIntent = Intent(context, MainActivity::class.java)
            val openAppPending = PendingIntent.getActivity(
                context,
                103,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_logo, openAppPending)

            val serviceIntent = Intent(context, HyperTurboWidgetRemoteService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
            }
            views.setRemoteAdapter(R.id.widget_games_grid, serviceIntent)
            views.setEmptyView(R.id.widget_games_grid, R.id.widget_empty_view)
            views.setViewVisibility(R.id.widget_empty_view, if (hasGames) View.GONE else View.VISIBLE)

            val launchTemplate = Intent(context, WidgetLaunchActivity::class.java)
            val launchPending = PendingIntent.getActivity(
                context,
                201,
                launchTemplate,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            views.setPendingIntentTemplate(R.id.widget_games_grid, launchPending)

            appWidgetManager.updateAppWidget(appWidgetId, views)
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

class HyperTurboWidgetRemoteService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        return HyperTurboGameListFactory(applicationContext)
    }
}

class HyperTurboGameListFactory(private val context: Context) : RemoteViewsService.RemoteViewsFactory {

    private data class WidgetGameItem(
        val packageName: String,
        val appName: String,
        val modeShort: String
    )

    private val items = mutableListOf<WidgetGameItem>()

    override fun onCreate() {
        reloadItems()
    }

    override fun onDataSetChanged() {
        reloadItems()
    }

    private fun reloadItems() {
        items.clear()
        try {
            val prefs = context.getSharedPreferences("hyperturbo_games_prefs", Context.MODE_PRIVATE)
            val raw = prefs.getString("cached_widget_catalog", "[]") ?: "[]"
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val pkg = obj.optString("pkg")
                val name = obj.optString("name")
                val modeName = obj.optString("mode", PerformanceMode.TURBO_PRO.name)
                val mode = runCatching { PerformanceMode.valueOf(modeName) }.getOrDefault(PerformanceMode.TURBO_PRO)
                if (pkg.isNotBlank() && name.isNotBlank()) {
                    items.add(WidgetGameItem(pkg, name, mode.shortLabel))
                }
            }
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        items.clear()
    }

    override fun getCount(): Int = items.size

    override fun getViewAt(position: Int): RemoteViews {
        val item = items.getOrNull(position) ?: return RemoteViews(context.packageName, R.layout.widget_game_item)
        val rv = RemoteViews(context.packageName, R.layout.widget_game_item)
        rv.setTextViewText(R.id.widget_item_badge, item.modeShort.uppercase(Locale.US))
        rv.setTextViewText(R.id.widget_item_name, item.appName)

        val iconBmp = loadAppIconBitmap(item.packageName)
        if (iconBmp != null) {
            rv.setImageViewBitmap(R.id.widget_item_icon, iconBmp)
        } else {
            rv.setImageViewResource(R.id.widget_item_icon, R.mipmap.ic_launcher)
        }

        val fillIn = Intent().apply {
            putExtra(HyperTurboWidgetProvider.EXTRA_GAME_PACKAGE, item.packageName)
            putExtra(HyperTurboWidgetProvider.EXTRA_GAME_NAME, item.appName)
        }
        rv.setOnClickFillInIntent(R.id.widget_item_container, fillIn)
        return rv
    }

    private fun loadAppIconBitmap(packageName: String): Bitmap? {
        return try {
            val drawable: Drawable = context.packageManager.getApplicationIcon(packageName)
            if (drawable is BitmapDrawable && drawable.bitmap != null) {
                Bitmap.createScaledBitmap(drawable.bitmap, 96, 96, true)
            } else {
                val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                drawable.setBounds(0, 0, canvas.width, canvas.height)
                drawable.draw(canvas)
                bmp
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount(): Int = 1
    override fun getItemId(position: Int): Long = position.toLong()
    override fun hasStableIds(): Boolean = true
}

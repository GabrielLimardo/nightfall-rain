package com.lluvia.nocturna

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews

/** Widget de pantalla de inicio: inicia la última lluvia con 30 minutos de temporizador. */
class RainWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        if (!Rain.playing) Rain.load(ctx)
        mgr.updateAppWidget(ids, build(ctx))
    }

    companion object {
        /** Redibuja todos los widgets con el estado actual (lo llama el servicio). */
        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, RainWidget::class.java))
            if (ids.isNotEmpty()) mgr.updateAppWidget(ids, build(ctx))
        }

        /** En Android 12+ el sistema elige la versión según el tamaño: compacta (2 casillas) o completa. */
        private fun build(ctx: Context): RemoteViews =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) RemoteViews(mapOf(
                SizeF(100f, 40f) to build(ctx, small = true),
                SizeF(200f, 40f) to build(ctx, small = false),
            )) else build(ctx, small = false)

        private fun build(ctx: Context, small: Boolean): RemoteViews {
            val v = RemoteViews(ctx.packageName, if (small) R.layout.widget_rain_small else R.layout.widget_rain)
            val shown = if (Rain.playing) Rain.sound else Rain.resolve(Rain.widgetSound)
            v.setTextViewText(R.id.w_sound, Rain.name(shown))
            v.setTextViewText(R.id.w_play_label, if (small) "${Rain.widgetMinutes}" else Rain.fmtMin(Rain.widgetMinutes))
            val status = when {
                !Rain.playing -> t(if (small) R.string.w_idle_short else R.string.w_idle, Rain.fmtMin(Rain.widgetMinutes))
                Rain.endAt > 0 -> {
                    val min = ((maxOf(0L, Rain.endAt - System.currentTimeMillis()) + 59_999) / 60_000).toInt()
                    t(if (small) R.string.w_left_short else R.string.w_left, Rain.fmtMin(min))
                }
                else -> t(R.string.w_playing)
            }
            v.setTextViewText(R.id.w_status, status)
            v.setTextColor(R.id.w_status, ctx.getColor(if (Rain.playing) R.color.warm else R.color.muted))
            v.setViewVisibility(R.id.w_stop, if (Rain.playing) View.VISIBLE else View.GONE)
            // En la versión compacta el botón 30 se esconde mientras suena para dejar sitio a ■.
            if (small) v.setViewVisibility(R.id.w_play, if (Rain.playing) View.GONE else View.VISIBLE)

            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            v.setOnClickPendingIntent(R.id.w_play, PendingIntent.getForegroundService(
                ctx, 20, Intent(ctx, RainService::class.java).setAction(RainService.ACTION_WIDGET_PLAY), flags))
            v.setOnClickPendingIntent(R.id.w_stop, PendingIntent.getService(
                ctx, 21, Intent(ctx, RainService::class.java).setAction(RainService.ACTION_STOP), flags))
            v.setOnClickPendingIntent(R.id.w_open, PendingIntent.getActivity(
                ctx, 22, Intent(ctx, MainActivity::class.java).setAction(ACTION_FROM_WIDGET)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), flags))
            return v
        }

        /** Abrir la app desde el widget no debe disparar "Empezar a sonar". */
        const val ACTION_FROM_WIDGET = "com.lluvia.nocturna.FROM_WIDGET"
    }
}

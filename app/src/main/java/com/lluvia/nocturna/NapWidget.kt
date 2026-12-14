package com.lluvia.nocturna

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * Widget pequeño con dos botones: Siesta (20 min con alarma) y Dormir (30 min sin alarma).
 * El botón del modo en curso se ilumina, muestra cuánto falta y sirve para parar.
 */
class NapWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        if (!Rain.playing) Rain.load(ctx)
        mgr.updateAppWidget(ids, build(ctx))
    }

    companion object {
        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, NapWidget::class.java))
            if (ids.isNotEmpty()) mgr.updateAppWidget(ids, build(ctx))
        }

        private fun build(ctx: Context): RemoteViews {
            val v = RemoteViews(ctx.packageName, R.layout.widget_nap)
            val active = if (Rain.playing) QuickMode.active else null
            bind(ctx, v, QuickMode.NAP, active, R.id.n_nap, R.id.n_nap_title, R.id.n_nap_sub, 23)
            bind(ctx, v, QuickMode.SLEEP, active, R.id.n_sleep, R.id.n_sleep_title, R.id.n_sleep_sub, 24)
            return v
        }

        private fun bind(ctx: Context, v: RemoteViews, p: QuickMode, active: QuickMode?, btn: Int, title: Int, sub: Int, code: Int) {
            // Sin nada en curso, Siesta va resaltada; con un modo en curso se resalta ese.
            val lit = if (active != null) active == p else p == QuickMode.NAP
            v.setInt(btn, "setBackgroundResource", if (lit) R.drawable.bg_preset_nap else R.drawable.bg_preset_sleep)
            v.setTextColor(title, ctx.getColor(if (lit) R.color.ink else R.color.fg))
            v.setTextColor(sub, ctx.getColor(if (lit) R.color.ink else R.color.muted))
            v.setTextViewText(title, p.title)
            val text = if (active == p && Rain.endAt > 0) {
                t(R.string.w_left_short, Rain.fmtMin(QuickMode.minutesLeft(Rain.endAt, System.currentTimeMillis())))
            } else t(R.string.w_minutes, p.minutes)
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            if (active == p) {
                // El botón del modo en curso se vuelve "parar": tocarlo apaga la lluvia (y cancela la alarma de la siesta).
                v.setTextViewText(sub, "■ $text")
                v.setContentDescription(btn, p.title + ", " + text + ", " + t(R.string.stop))
                v.setOnClickPendingIntent(btn, PendingIntent.getService(
                    ctx, code, Intent(ctx, RainService::class.java).setAction(RainService.ACTION_STOP), flags))
            } else {
                v.setTextViewText(sub, text)
                v.setContentDescription(btn, p.title + ", " + p.subtitle)
                v.setOnClickPendingIntent(btn, PendingIntent.getForegroundService(ctx, code, RainService.presetIntent(ctx, p), flags))
            }
        }
    }
}

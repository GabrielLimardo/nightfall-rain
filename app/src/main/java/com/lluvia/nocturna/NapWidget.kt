package com.lluvia.nocturna

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews

/** Widget pequeño con dos botones: Siesta (20 min con alarma) y Dormir (30 min sin alarma). */
class NapWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val v = RemoteViews(ctx.packageName, R.layout.widget_nap)
        bind(ctx, v, QuickMode.NAP, R.id.n_nap, R.id.n_nap_title, R.id.n_nap_sub, 23)
        bind(ctx, v, QuickMode.SLEEP, R.id.n_sleep, R.id.n_sleep_title, R.id.n_sleep_sub, 24)
        mgr.updateAppWidget(ids, v)
    }

    private fun bind(ctx: Context, v: RemoteViews, p: QuickMode, btn: Int, title: Int, sub: Int, code: Int) {
        v.setTextViewText(title, p.title)
        v.setTextViewText(sub, t(R.string.w_minutes, p.minutes))
        v.setContentDescription(btn, p.title + ", " + p.subtitle)
        v.setOnClickPendingIntent(btn, PendingIntent.getForegroundService(
            ctx, code, RainService.presetIntent(ctx, p), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }
}

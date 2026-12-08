package com.lluvia.nocturna

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Botón "Lluvia" en Ajustes rápidos: un toque inicia la última lluvia y otro la detiene. */
class RainTile : TileService() {

    companion object {
        /** Pide al sistema que redibuje el botón (lo llama el servicio al empezar, cambiar o parar). */
        fun refresh(ctx: Context) {
            try { requestListeningState(ctx, ComponentName(ctx, RainTile::class.java)) } catch (e: Exception) { }
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        if (!Rain.playing) Rain.load(this)
        render()
    }

    override fun onClick() {
        super.onClick()
        if (Rain.playing) {
            startService(Intent(this, RainService::class.java).setAction(RainService.ACTION_STOP))
            Rain.playing = false
        } else {
            try {
                startForegroundService(Intent(this, RainService::class.java).setAction(RainService.ACTION_QUICK_PLAY))
                Rain.playing = true
            } catch (e: Exception) {
                // Si el sistema no deja iniciar el sonido desde aquí, se abre la app, que empieza a sonar sola.
                openApp()
            }
        }
        render()
    }

    private fun openApp() {
        val i = Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_PLAY_NOW)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 30, i, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(i)
        }
    }

    private fun render() {
        val tile = qsTile ?: return
        tile.state = if (Rain.playing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = t(R.string.tile_label)
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = when {
                !Rain.playing -> Rain.name(Rain.sound)
                Rain.endAt > 0 -> {
                    val min = ((maxOf(0L, Rain.endAt - System.currentTimeMillis()) + 59_999) / 60_000).toInt()
                    t(R.string.w_left_short, Rain.fmtMin(min))
                }
                else -> t(R.string.w_playing)
            }
        }
        tile.updateTile()
    }
}

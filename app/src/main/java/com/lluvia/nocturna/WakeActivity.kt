package com.lluvia.nocturna

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Pantalla de la alarma: aparece sobre la pantalla de bloqueo con "Apagar" y "Posponer". */
class WakeActivity : Activity() {
    private val ui by lazy { Ui(this) }

    override fun attachBaseContext(base: android.content.Context) = super.attachBaseContext(App.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        AlarmService.screen = WeakReference(this)
        Rain.load(this)
        if (!AlarmService.ringing) { finish(); return }

        val col = ui.vbox().apply {
            gravity = Gravity.CENTER
            setPadding(ui.dp(28), ui.dp(28), ui.dp(28), ui.dp(28))
        }
        col.addView(ui.text(t(R.string.good_morning), 18f, R.color.muted).apply { gravity = Gravity.CENTER }, ui.lp())
        col.addView(ui.text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()), 72f, serif = true)
            .apply { gravity = Gravity.CENTER }, ui.lp(top = 4))
        val info = ui.text("", 14f, R.color.muted).apply { gravity = Gravity.CENTER }
        col.addView(info, ui.lp(top = 12))
        col.addView(ui.button(t(R.string.turn_off), primary = true) { AlarmService.act(this, AlarmService.ACTION_DISMISS); finish() }
            .apply { gravity = Gravity.CENTER; textSize = 20f }, LinearLayout.LayoutParams(-1, ui.dp(64)).apply { topMargin = ui.dp(40) })
        col.addView(ui.button(t(R.string.snooze_n, Rain.wakeSnooze)) { AlarmService.act(this, AlarmService.ACTION_SNOOZE); finish() }
            .apply { gravity = Gravity.CENTER; textSize = 16f }, LinearLayout.LayoutParams(-1, ui.dp(54)).apply { topMargin = ui.dp(12) })
        // Se desplaza si la pantalla es baja (horizontal, ventana partida) y no se estira en pantallas anchas.
        val scroll = android.widget.ScrollView(this).apply {
            isFillViewport = true; setBackgroundColor(getColor(R.color.bg))
            addView(col, android.widget.FrameLayout.LayoutParams(ui.contentWidth(480), -1, Gravity.CENTER_HORIZONTAL))
        }
        setContentView(scroll)
        // Android 13+: el gesto atrás no cierra la alarma (con targetSdk 36 no se llama a onBackPressed).
        if (Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(
            android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { }

        // Resumen de la noche (estimado por el uso del móvil), calculado fuera del hilo principal.
        Thread {
            val n = try { SleepLog.analyze(this, SleepAnalyzer.nightOf(System.currentTimeMillis())) } catch (e: Exception) { null }
            val text = n?.let {
                val h = it.sleepMinutes / 60; val m = it.sleepMinutes % 60
                t(R.string.wake_slept, h, m, dec1(it.cycles)) +
                    if (it.wokeAtCycleEnd) "\n" + t(R.string.at_cycle_end) else ""
            } ?: ""
            runOnUiThread { info.text = text }
        }.start()
    }

    override fun onDestroy() {
        if (AlarmService.screen?.get() === this) AlarmService.screen = null
        super.onDestroy()
    }

    @Deprecated("Activity API")
    override fun onBackPressed() { /* hay que elegir Apagar o Posponer */ }
}

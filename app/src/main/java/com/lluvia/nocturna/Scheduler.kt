package com.lluvia.nocturna

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar

/**
 * Programa el inicio automático de la noche y el despertador con alarmas exactas del sistema.
 *
 * Despertador por ciclos: la hora elegida es el límite. Un rato antes ([Rain.wakeWindow] + 5 min) se revisa desde
 * cuándo estás durmiendo (por el uso del móvil) y la alarma se adelanta al final del último ciclo antes del límite.
 */
object Scheduler {
    private const val MIN = 60_000L
    private const val CODE_NIGHT = 40
    private const val CODE_WAKE = 41
    private const val CODE_SHOW = 42
    private const val CODE_SNOOZE = 44
    private const val CODE_CHECK = 45
    private const val CODE_REMIND = 46
    private const val CODE_NAP = 47

    private fun pending(ctx: Context, action: String, code: Int) = PendingIntent.getForegroundService(
        ctx, code, Intent(ctx, RainService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun ringIntent(ctx: Context, code: Int, snoozed: Boolean) = PendingIntent.getForegroundService(
        ctx, code, Intent(ctx, AlarmService::class.java).setAction(AlarmService.ACTION_RING)
            .putExtra(AlarmService.EXTRA_SNOOZED, snoozed),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun checkIntent(ctx: Context) = PendingIntent.getBroadcast(
        ctx, CODE_CHECK, Intent(ctx, CycleCheckReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun remindIntent(ctx: Context) = PendingIntent.getBroadcast(
        ctx, CODE_REMIND, Intent(ctx, BedtimeReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun showIntent(ctx: Context) =
        PendingIntent.getActivity(ctx, CODE_SHOW, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    /** Próxima vez (ms) a la hora [h]:[m] en uno de los días de [days] (bit 0 = lunes). null si no hay días. */
    fun next(h: Int, m: Int, days: Int, now: Long = System.currentTimeMillis()): Long? {
        if (days and 0x7F == 0) return null
        val c = Calendar.getInstance().apply {
            timeInMillis = now; set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        repeat(8) {
            // Calendar: domingo = 1 ... sábado = 7  ->  lunes = 0 ... domingo = 6
            val idx = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7
            if (c.timeInMillis > now && days and (1 shl idx) != 0) return c.timeInMillis
            c.add(Calendar.DAY_OF_YEAR, 1)
        }
        return null
    }

    /**
     * Hora a la que sonará el próximo despertador: el límite, o la hora adelantada por ciclos si ya se calculó para
     * ese mismo límite. null si está apagado.
     */
    fun nextWake(ctx: Context, now: Long = System.currentTimeMillis()): Long? {
        if (!Rain.wakeEnabled) return null
        val limit = next(Rain.wakeHour, Rain.wakeMinute, Rain.wakeDays, now) ?: return null
        val adj = adjusted(ctx)
        return if (Rain.wakeSmart && adj in (now + 1)..limit && limit - adj <= (Rain.wakeWindow + 10) * MIN) adj else limit
    }

    fun canSchedule(ctx: Context): Boolean {
        val am = ctx.getSystemService(AlarmManager::class.java)
        return Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
    }

    /** Vuelve a programar todo según los ajustes (o lo quita si está apagado). No toca una alarma pospuesta. */
    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val night = pending(ctx, RainService.ACTION_NIGHT, CODE_NIGHT)
        val wake = ringIntent(ctx, CODE_WAKE, false)
        val check = checkIntent(ctx)
        val remind = remindIntent(ctx)
        am.cancel(night); am.cancel(wake); am.cancel(check); am.cancel(remind)
        // Recordatorio de acostarse: no necesita ser exacto (ventana de 5 min), así no depende del permiso de alarmas exactas.
        if (Rain.remindEnabled) next(Rain.remindHour, Rain.remindMinute, Rain.remindDays)?.let {
            am.setWindow(AlarmManager.RTC_WAKEUP, it, 5 * MIN, remind)
        }
        // Versión anterior: el despertador lo hacía el servicio de lluvia con el mismo código.
        am.cancel(pending(ctx, "com.lluvia.nocturna.WAKE", CODE_WAKE))
        if (!canSchedule(ctx)) return
        if (Rain.nightEnabled) next(Rain.nightHour, Rain.nightMinute, Rain.nightDays)?.let {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it, night)
        }
        val now = System.currentTimeMillis()
        restoreNap(ctx, now)
        val at = nextWake(ctx, now) ?: return
        // Se muestra como alarma del sistema (icono de reloj) y suena aunque el teléfono esté en reposo.
        am.setAlarmClock(AlarmManager.AlarmClockInfo(at, showIntent(ctx)), wake)
        val limit = next(Rain.wakeHour, Rain.wakeMinute, Rain.wakeDays, now)!!
        if (Rain.wakeSmart && at == limit) {
            val checkAt = limit - (Rain.wakeWindow + 5) * MIN
            if (checkAt > now) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, checkAt, check)
        }
    }

    // ---------------------------------------------------------------- hora adelantada por ciclos

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("lluvia", Context.MODE_PRIVATE)
    fun adjusted(ctx: Context) = prefs(ctx).getLong("wakeAdjusted", 0L)
    fun setAdjusted(ctx: Context, at: Long) = prefs(ctx).edit().putLong("wakeAdjusted", at).apply()
    fun clearAdjusted(ctx: Context) = setAdjusted(ctx, 0L)

    // ---------------------------------------------------------------- siesta (alarma al terminar la lluvia)

    private fun napAt(ctx: Context) = prefs(ctx).getLong("napAt", 0L)

    /** Alarma de la siesta: usa el mismo despertador (tono, volumen, vibración, posponer) a la hora [at]. */
    fun nap(ctx: Context, at: Long) {
        prefs(ctx).edit().putLong("napAt", at).apply()
        if (!canSchedule(ctx)) return
        ctx.getSystemService(AlarmManager::class.java)
            .setAlarmClock(AlarmManager.AlarmClockInfo(at, showIntent(ctx)), ringIntent(ctx, CODE_NAP, true))
    }

    fun cancelNap(ctx: Context) {
        ctx.getSystemService(AlarmManager::class.java).cancel(ringIntent(ctx, CODE_NAP, true))
        prefs(ctx).edit().remove("napAt").apply()
    }

    /** Tras reiniciar o cambiar la hora la alarma se pierde: si la siesta sigue pendiente, se vuelve a poner. */
    private fun restoreNap(ctx: Context, now: Long) {
        val at = napAt(ctx)
        if (at > now) nap(ctx, at) else if (at != 0L) prefs(ctx).edit().remove("napAt").apply()
    }

    // ---------------------------------------------------------------- posponer

    fun snooze(ctx: Context, at: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        if (!canSchedule(ctx)) return
        am.setAlarmClock(AlarmManager.AlarmClockInfo(at, showIntent(ctx)), ringIntent(ctx, CODE_SNOOZE, true))
    }

    fun cancelSnooze(ctx: Context) {
        ctx.getSystemService(AlarmManager::class.java).cancel(ringIntent(ctx, CODE_SNOOZE, true))
    }
}

/** Revisión antes del despertador por ciclos: adelanta la alarma al final de un ciclo si estás durmiendo. */
class CycleCheckReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        Rain.load(ctx)
        if (!Rain.wakeEnabled || !Rain.wakeSmart) return
        val now = System.currentTimeMillis()
        val limit = Scheduler.next(Rain.wakeHour, Rain.wakeMinute, Rain.wakeDays, now) ?: return
        val pr = goAsync()
        Thread {
            try {
                val asleep = SleepLog.currentAsleep(ctx, now)
                val at = if (asleep == null) 0L else SleepAnalyzer.cycleWake(asleep, limit, Rain.cycle, Rain.wakeWindow)
                Scheduler.setAdjusted(ctx, if (at in (now + 1) until limit) at else 0L)
                Scheduler.schedule(ctx)
            } finally { pr.finish() }
        }.start()
    }
}

/** Al reiniciar, actualizar la app o cambiar la hora o la zona horaria, las alarmas se pierden o se desfasan: se vuelven a programar. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        Rain.load(ctx)
        Scheduler.schedule(ctx)
    }
}

/** Recordatorio de hora de acostarse: una notificación con un botón para poner la lluvia. */
class BedtimeReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        Rain.load(ctx)
        if (Rain.remindEnabled) notify(ctx)
        Scheduler.schedule(ctx) // el próximo día
    }

    companion object {
        private const val CHANNEL = "recordatorio"
        private const val NOTIF_ID = 31

        fun notify(ctx: Context) {
            val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) nm.createNotificationChannel(
                android.app.NotificationChannel(CHANNEL, t(R.string.remind_channel), android.app.NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(ctx, 70, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val play = PendingIntent.getForegroundService(ctx, 71,
                Intent(ctx, RainService::class.java).setAction(RainService.ACTION_QUICK_PLAY), PendingIntent.FLAG_IMMUTABLE)
            nm.notify(NOTIF_ID, android.app.Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_drop)
                .setContentTitle(t(R.string.remind_title))
                .setContentText(t(R.string.remind_text, Rain.name(Rain.sound)))
                .setContentIntent(open).setAutoCancel(true)
                .addAction(android.app.Notification.Action.Builder(null, t(R.string.remind_play), play).build())
                .build())
        }
    }
}

package com.lluvia.nocturna

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import org.json.JSONObject
import java.io.File

/**
 * Lee del sistema cuándo estuvo encendida la pantalla (permiso "Acceso al uso") y guarda cada noche analizada
 * en filesDir/sleep.jsonl. El sistema solo guarda unos días de eventos; por eso se guardan las noches ya calculadas.
 * Nada sale del teléfono.
 */
object SleepLog {
    private const val MIN = SleepAnalyzer.MIN

    fun hasAccess(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 28) return false // los eventos de pantalla existen desde Android 9
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29)
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Eventos (hora, ¿encendida?) de la pantalla entre [from] y [to]; incluye unas horas antes para saber el estado inicial. */
    private fun screenEvents(ctx: Context, from: Long, to: Long): List<Pair<Long, Boolean>>? {
        if (!hasAccess(ctx)) return null
        val usm = ctx.getSystemService(UsageStatsManager::class.java) ?: return null
        val out = ArrayList<Pair<Long, Boolean>>()
        try {
            val ev = usm.queryEvents(from - 6 * 60 * MIN, to)
            val e = UsageEvents.Event()
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e)
                when (e.eventType) {
                    UsageEvents.Event.SCREEN_INTERACTIVE -> out += e.timeStamp to true
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE -> out += e.timeStamp to false
                }
            }
        } catch (e: Exception) { return null }
        return out
    }

    /** Analiza la noche [night] con lo que hay hasta [now]. null si no hay datos o no hubo un sueño claro. */
    fun analyze(ctx: Context, night: Long, now: Long = System.currentTimeMillis()): SleepAnalyzer.Night? {
        val (from, winEnd) = SleepAnalyzer.window(night)
        val to = minOf(winEnd, now)
        if (to <= from) return null
        val events = screenEvents(ctx, from, to) ?: return null
        val uses = SleepAnalyzer.uses(events, from, to)
        val b = SleepAnalyzer.findSleep(uses, from, to) ?: return null
        val asleep = SleepAnalyzer.asleepAt(b.phoneDown, b.end, Rain.latency)
        // La lluvia de esa noche: la última que empezó de noche antes de dejar el móvil (o la primera si fue después).
        val rains = Stats.load(ctx).filter { it.start in from..b.end && SleepAnalyzer.isNightHour(it.start) }
        val rain = rains.lastOrNull { it.start <= b.phoneDown } ?: rains.firstOrNull()
        val alarm = alarms(ctx).lastOrNull { it.first in (b.end - 90 * MIN)..(to + 60 * MIN) }
        return SleepAnalyzer.Night(
            night = night, phoneDown = b.phoneDown, asleep = asleep, wake = b.end,
            awakenings = b.awakenings, awakeMinutes = (b.awakeMs / MIN).toInt(),
            rainStart = rain?.start ?: 0L, rainEnd = rain?.end ?: 0L, rainSound = rain?.sound ?: "",
            alarmAt = alarm?.first ?: 0L, snoozes = alarm?.second ?: 0, cycleMin = Rain.cycle,
        )
    }

    /**
     * Para el despertador por ciclos: si ahora mismo estás durmiendo (sin usar el móvil), desde cuándo cuentan los ciclos.
     * null si no hay permiso, si estás usando el móvil o si no hay un tramo de sueño claro.
     */
    fun currentAsleep(ctx: Context, now: Long = System.currentTimeMillis()): Long? {
        val (from, _) = SleepAnalyzer.window(SleepAnalyzer.nightOf(now))
        val events = screenEvents(ctx, from, now) ?: return null
        val uses = SleepAnalyzer.uses(events, from, now)
        val b = SleepAnalyzer.findSleep(uses, from, now, minSleep = 60 * MIN) ?: return null
        if (now - b.end > MIN) return null // el bloque terminó: estás despierto
        return SleepAnalyzer.asleepAt(b.anchorDown, now, Rain.latency)
    }

    // ---------------------------------------------------------------- archivo de noches

    private fun file(ctx: Context) = File(ctx.filesDir, "sleep.jsonl")
    private fun alarmFile(ctx: Context) = File(ctx.filesDir, "alarms.jsonl")

    fun load(ctx: Context): List<SleepAnalyzer.Night> = try {
        file(ctx).takeIf { it.exists() }?.readLines()?.mapNotNull { l ->
            try {
                JSONObject(l).run {
                    SleepAnalyzer.Night(getLong("n"), getLong("d"), getLong("a"), getLong("w"), getInt("aw"), getInt("am"),
                        optLong("rs"), optLong("re"), optString("snd"), optLong("al"), optInt("sn"), optInt("cy", 90))
                }
            } catch (e: Exception) { null }
        }?.sortedBy { it.night } ?: emptyList()
    } catch (e: Exception) { emptyList() }

    private fun save(ctx: Context, list: List<SleepAnalyzer.Night>) {
        val text = list.sortedBy { it.night }.joinToString("") { n ->
            JSONObject().put("n", n.night).put("d", n.phoneDown).put("a", n.asleep).put("w", n.wake)
                .put("aw", n.awakenings).put("am", n.awakeMinutes).put("rs", n.rainStart).put("re", n.rainEnd)
                .put("snd", n.rainSound).put("al", n.alarmAt).put("sn", n.snoozes).put("cy", n.cycleMin).toString() + "\n"
        }
        try { file(ctx).writeText(text) } catch (e: Exception) { }
    }

    /**
     * Analiza las noches terminadas de los últimos días que aún no estén guardadas (el sistema guarda unos 7 días).
     * La última noche se vuelve a calcular siempre, por si se abrió la app antes de terminar su ventana.
     */
    fun update(ctx: Context, now: Long = System.currentTimeMillis()): List<SleepAnalyzer.Night> {
        val stored = load(ctx).associateBy { it.night }.toMutableMap()
        if (!Rain.statsEnabled || !hasAccess(ctx)) return stored.values.sortedBy { it.night }
        val current = SleepAnalyzer.nightOf(now)
        var changed = false
        for (d in 0..7) {
            val c = java.util.Calendar.getInstance().apply { timeInMillis = current; add(java.util.Calendar.DAY_OF_YEAR, -d) }
            val night = c.timeInMillis
            val (_, end) = SleepAnalyzer.window(night)
            // Noche en curso: solo si ya despertaste (son más de las 5 y la ventana tiene un sueño cerrado)
            if (d > 1 && stored.containsKey(night)) continue
            val n = analyze(ctx, night, now) ?: continue
            if (end > now && now - n.wake < 5 * MIN) continue // sigues durmiendo o acabas de despertar
            if (stored[night] != n) { stored[night] = n; changed = true }
        }
        // Se guardan como mucho 400 noches.
        val list = stored.values.sortedBy { it.night }.takeLast(400)
        if (changed) save(ctx, list)
        return list
    }

    fun clear(ctx: Context) { file(ctx).delete(); alarmFile(ctx).delete() }

    // ---------------------------------------------------------------- alarmas apagadas

    /** Se apagó la alarma a la hora [at] tras posponerla [snoozes] veces. */
    fun recordAlarm(ctx: Context, at: Long, snoozes: Int) {
        try { alarmFile(ctx).appendText(JSONObject().put("t", at).put("s", snoozes).toString() + "\n") } catch (e: Exception) { }
    }

    private fun alarms(ctx: Context): List<Pair<Long, Int>> = try {
        alarmFile(ctx).takeIf { it.exists() }?.readLines()?.mapNotNull { l ->
            try { JSONObject(l).let { it.getLong("t") to it.getInt("s") } } catch (e: Exception) { null }
        } ?: emptyList()
    } catch (e: Exception) { emptyList() }
}

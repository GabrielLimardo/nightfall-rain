package com.lluvia.nocturna

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.Calendar

/** Registro de cada vez que sonó la lluvia, guardado solo en el teléfono (archivo stats.jsonl). */
object Stats {
    const val MANUAL = "manual"
    const val TIMER = "timer"
    const val UNPLUGGED = "auriculares"

    data class Session(val start: Long, val end: Long, val sound: String, val reason: String) {
        val minutes get() = ((end - start) / 60_000).toInt()
        /** Noche a la que pertenece: lo que empieza antes de las 12:00 cuenta como la noche anterior. */
        val night: Long get() = Calendar.getInstance().apply {
            timeInMillis = start - 12 * 3_600_000L
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    data class Summary(
        val nights: Int,
        val totalMinutes: Int,
        val favorite: String?,
        /** Hora media en que se apagó (minutos desde las 12:00 del mediodía), null si no hay datos. */
        val avgStop: Int?,
        /** Minutos de cada una de las últimas 7 noches, de la más antigua a anoche. */
        val week: List<Int>,
        val timerShare: Int,
    )

    private fun file(ctx: Context) = File(ctx.filesDir, "stats.jsonl")

    fun record(ctx: Context, start: Long, end: Long, sound: String, reason: String) {
        if (!Rain.statsEnabled || end - start < 60_000) return // menos de un minuto no cuenta
        val line = JSONObject().put("s", start).put("e", end).put("snd", sound).put("r", reason).toString()
        try { file(ctx).appendText(line + "\n") } catch (e: Exception) { }
    }

    fun load(ctx: Context): List<Session> = try {
        file(ctx).takeIf { it.exists() }?.readLines()?.mapNotNull { l ->
            try { JSONObject(l).let { Session(it.getLong("s"), it.getLong("e"), it.getString("snd"), it.getString("r")) } } catch (e: Exception) { null }
        } ?: emptyList()
    } catch (e: Exception) { emptyList() }

    fun clear(ctx: Context) { file(ctx).delete() }

    fun summary(list: List<Session>, now: Long = System.currentTimeMillis()): Summary {
        val byNight = list.groupBy { it.night }
        val fav = list.groupBy { it.sound }.maxByOrNull { (_, v) -> v.sumOf { it.minutes } }?.key
        val stops = list.map {
            val c = Calendar.getInstance().apply { timeInMillis = it.end }
            ((c.get(Calendar.HOUR_OF_DAY) + 12) % 24) * 60 + c.get(Calendar.MINUTE)
        }
        val today = Session(now, now, "", "").night
        val week = (6 downTo 0).map { d -> byNight[today - d * 86_400_000L]?.sumOf { it.minutes } ?: 0 }
        return Summary(
            nights = byNight.size,
            totalMinutes = list.sumOf { it.minutes },
            favorite = fav,
            avgStop = if (stops.isEmpty()) null else stops.average().toInt(),
            week = week,
            timerShare = if (list.isEmpty()) 0 else list.count { it.reason == TIMER } * 100 / list.size,
        )
    }

    /** "23:45" a partir de minutos desde el mediodía. */
    fun fmtNoon(m: Int) = Rain.fmtTime((m / 60 + 12) % 24, m % 60)
}

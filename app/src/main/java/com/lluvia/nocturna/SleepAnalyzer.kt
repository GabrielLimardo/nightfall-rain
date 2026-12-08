package com.lluvia.nocturna

import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Estima el sueño a partir de cuándo estuvo encendida la pantalla del teléfono (sin sensores ni internet).
 *
 * La idea: el sueño principal de la noche es el tramo más largo sin usar el móvil. Se considera que te dormiste
 * unos minutos (la latencia elegida en la calculadora) después de dejar el móvil, y que despertaste al volver a usarlo.
 * Miradas cortas a la hora (menos de [GLANCE] ms) cuentan como despertar breve pero no cortan la noche.
 *
 * Todo aquí es lógica pura (sin Android) para poder probarlo con tests.
 */
object SleepAnalyzer {
    const val MIN = 60_000L
    /** Uso del móvil más corto que esto = mirar la hora: no corta el sueño. */
    const val GLANCE = 2 * MIN
    /** Un despertar con el móvil de hasta esto (de noche) no parte la noche en dos. */
    const val MERGE_AWAKE = 20 * MIN
    /** Un tramo sin móvil más corto que esto no se considera sueño. */
    const val MIN_GAP = 30 * MIN
    /** Una noche de menos de esto no se registra (siesta o datos incompletos). */
    const val MIN_SLEEP = 2 * 60 * MIN
    /** Tras un despertar de al menos esto, los ciclos empiezan de nuevo. */
    const val RESET_AWAKE = 10 * MIN

    /** Un rato con la pantalla encendida. */
    data class Use(val on: Long, val off: Long) { val ms get() = off - on }

    /** El tramo de sueño encontrado. [anchorDown]: desde cuándo cuentan los ciclos (dejar el móvil la última vez). */
    data class Block(val phoneDown: Long, val end: Long, val awakenings: Int, val awakeMs: Long, val anchorDown: Long)

    /** Una noche analizada; se guarda en sleep.jsonl. */
    data class Night(
        /** Medianoche del día en que empezó la noche (clave). */
        val night: Long,
        val phoneDown: Long,
        val asleep: Long,
        val wake: Long,
        val awakenings: Int,
        val awakeMinutes: Int,
        val rainStart: Long = 0L,
        val rainEnd: Long = 0L,
        val rainSound: String = "",
        val alarmAt: Long = 0L,
        val snoozes: Int = 0,
        val cycleMin: Int = 90,
    ) {
        val sleepMinutes get() = maxOf(0, ((wake - asleep) / MIN).toInt() - awakeMinutes)
        val hadRain get() = rainStart > 0L
        /** Minutos que seguiste con el móvil después de poner la lluvia (0 si lo dejaste antes de que empezara). */
        val phoneAfterRain get() = if (!hadRain) 0 else maxOf(0, ((phoneDown - rainStart) / MIN).toInt())
        /** La lluvia ya sonaba (o se puso) antes de dormirte; si empezó después, fue en un despertar. */
        val rainAtBedtime get() = hadRain && rainStart <= asleep
        /** La lluvia empezó cuando ya dormías (por ejemplo, la pusiste al despertarte de madrugada). */
        val rainAfterAsleep get() = hadRain && rainStart > asleep
        /** Te dormiste mientras sonaba la lluvia. */
        val sleptWithRain get() = rainAtBedtime && asleep <= rainEnd
        /** Ciclos completos (con decimales) entre dormirte y despertar. */
        val cycles get() = (wake - asleep).toDouble() / (cycleMin * MIN)
        /** Despertaste cerca del final de un ciclo (±15 min). */
        val wokeAtCycleEnd: Boolean get() {
            val rest = ((wake - asleep) / MIN) % cycleMin
            return rest <= 15 || rest >= cycleMin - 15
        }
    }

    // ---------------------------------------------------------------- ventanas

    /** Medianoche del día en que empieza la noche de [t]: antes de las 14:00 cuenta como la noche anterior. */
    fun nightOf(t: Long): Long = Calendar.getInstance().apply {
        timeInMillis = t - 14 * 60 * MIN
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** La noche [night] va de las 18:00 de ese día a las 14:00 del siguiente. */
    fun window(night: Long): Pair<Long, Long> {
        val c = Calendar.getInstance().apply { timeInMillis = night; set(Calendar.HOUR_OF_DAY, 18) }
        val from = c.timeInMillis
        c.add(Calendar.DAY_OF_YEAR, 1); c.set(Calendar.HOUR_OF_DAY, 14)
        return from to c.timeInMillis
    }

    /** ¿La hora [t] es "de noche" (20:00 a 05:59)? La lluvia que se pone de día no cuenta para el análisis. */
    fun isNightHour(t: Long): Boolean {
        val h = Calendar.getInstance().apply { timeInMillis = t }.get(Calendar.HOUR_OF_DAY)
        return h >= 20 || h < 6
    }

    // ---------------------------------------------------------------- pantalla

    /**
     * Convierte eventos (hora, ¿pantalla encendida?) en ratos de uso dentro de [from]..[to].
     * Si el primer evento es "se apagó", la pantalla ya estaba encendida al empezar la ventana.
     */
    fun uses(events: List<Pair<Long, Boolean>>, from: Long, to: Long): List<Use> {
        val out = ArrayList<Use>()
        val sorted = events.sortedBy { it.first }
        // Estado al empezar la ventana: el del último evento anterior o, si no hay, lo contrario del primero.
        val before = sorted.lastOrNull { it.first < from }
        val wasOn = before?.second ?: (sorted.firstOrNull { it.first >= from }?.second == false)
        var onSince: Long? = if (wasOn) from else null
        for ((t, on) in sorted) {
            if (t < from) continue
            if (t > to) break
            if (on) { if (onSince == null) onSince = t }
            else onSince?.let { s -> if (t > s) out += Use(s, t); onSince = null }
        }
        onSince?.let { s -> if (to > s) out += Use(s, to) }
        return out
    }

    /** Busca el sueño principal entre [from] y [to]. null si no hay ningún tramo sin móvil suficientemente largo. */
    fun findSleep(uses: List<Use>, from: Long, to: Long, minSleep: Long = MIN_SLEEP): Block? {
        val real = uses.filter { it.ms >= GLANCE }.sortedBy { it.on }
        // Huecos sin uso real
        data class Gap(val start: Long, val end: Long)
        val gaps = ArrayList<Gap>()
        var prev = from
        for (u in real) { if (u.on - prev >= MIN_GAP) gaps += Gap(prev, u.on); prev = maxOf(prev, u.off) }
        if (to - prev >= MIN_GAP) gaps += Gap(prev, to)
        if (gaps.isEmpty()) return null

        // Une huecos separados por un despertar corto
        val blocks = ArrayList<MutableList<Gap>>()
        for (g in gaps) {
            val last = blocks.lastOrNull()
            if (last != null && g.start - last.last().end <= MERGE_AWAKE) last += g else blocks += mutableListOf(g)
        }
        // El sueño de la noche empieza entre las 18:00 y las 07:00 (así no gana una mañana entera sin tocar el móvil).
        val best = blocks.filter { startsAtNight(it.first().start) }
            .maxByOrNull { b -> b.sumOf { it.end - it.start } } ?: return null
        if (best.sumOf { it.end - it.start } < minSleep) return null
        val start = best.first().start; val end = best.last().end
        val inside = uses.filter { it.on > start && it.off < end }
        val anchor = inside.filter { it.ms >= RESET_AWAKE }.maxOfOrNull { it.off } ?: start
        return Block(start, end, inside.size, inside.sumOf { it.ms }, anchor)
    }

    private fun startsAtNight(t: Long): Boolean {
        val h = Calendar.getInstance().apply { timeInMillis = t }.get(Calendar.HOUR_OF_DAY)
        return h >= 18 || h < 7
    }

    /** Hora en que te dormiste según el bloque y lo que tardas en dormirte. */
    fun asleepAt(phoneDown: Long, end: Long, latencyMin: Int) = minOf(phoneDown + latencyMin * MIN, end)

    // ---------------------------------------------------------------- despertador por ciclos

    /**
     * Hora de despertar al final del último ciclo completo antes de [limit], contando desde [asleep].
     * Si ese final cae más de [windowMin] antes del límite (o no cabe ningún ciclo), suena en el límite.
     */
    fun cycleWake(asleep: Long, limit: Long, cycleMin: Int, windowMin: Int): Long {
        if (asleep >= limit) return limit
        val cycle = cycleMin * MIN
        val n = (limit - asleep) / cycle
        if (n < 1) return limit
        val t = asleep + n * cycle
        return if (limit - t <= windowMin * MIN) t else limit
    }

    // ---------------------------------------------------------------- estadísticas

    data class Summary(
        val nights: Int,
        val avgSleep: Int,
        /** Hora media de dormirte y de despertar, en minutos desde el mediodía. */
        val avgAsleep: Int,
        val avgWake: Int,
        /** Cuánto varía la hora de dormirte (desviación típica en minutos): menos es más regular. */
        val bedSpread: Int,
        /** Minutos que faltaron (o sobraron, si es negativo) respecto al objetivo, sumando todas las noches. */
        val debt: Int,
        val goalShare: Int,
        val avgAwakenings: Double,
        val cycleEndShare: Int,
        /** Noches con lluvia: media de sueño, y minutos de media con el móvil tras ponerla. */
        val rainNights: Int,
        val avgSleepRain: Int?,
        val avgSleepNoRain: Int?,
        val avgPhoneAfterRain: Int?,
        val sleptWithRainShare: Int?,
        /** Sonido con el que dejas antes el móvil (al menos 2 noches). */
        val bestSound: String?,
        val avgSnoozes: Double,
    )

    private fun sinceNoon(t: Long): Int {
        val c = Calendar.getInstance().apply { timeInMillis = t }
        return ((c.get(Calendar.HOUR_OF_DAY) + 12) % 24) * 60 + c.get(Calendar.MINUTE)
    }

    fun summary(list: List<Night>, goalHours: Double): Summary? {
        if (list.isEmpty()) return null
        val n = list.size
        val goal = (goalHours * 60).roundToInt()
        val asleep = list.map { sinceNoon(it.asleep) }
        val mean = asleep.average()
        val spread = sqrt(asleep.sumOf { (it - mean) * (it - mean) } / n)
        // Para comparar "con lluvia" y "sin lluvia" solo cuenta la lluvia puesta para dormirse.
        val rain = list.filter { it.rainAtBedtime }; val dry = list.filter { !it.rainAtBedtime }
        val best = rain.groupBy { it.rainSound }.filter { it.value.size >= 2 }
            .minByOrNull { (_, v) -> v.map { it.phoneAfterRain }.average() }?.key
        return Summary(
            nights = n,
            avgSleep = list.map { it.sleepMinutes }.average().roundToInt(),
            avgAsleep = mean.roundToInt(),
            avgWake = list.map { sinceNoon(it.wake) }.average().roundToInt(),
            bedSpread = spread.roundToInt(),
            debt = list.sumOf { goal - it.sleepMinutes },
            goalShare = list.count { it.sleepMinutes >= goal - 15 } * 100 / n,
            avgAwakenings = list.map { it.awakenings }.average(),
            cycleEndShare = list.count { it.wokeAtCycleEnd } * 100 / n,
            rainNights = rain.size,
            avgSleepRain = rain.takeIf { it.isNotEmpty() }?.map { it.sleepMinutes }?.average()?.roundToInt(),
            avgSleepNoRain = dry.takeIf { it.isNotEmpty() }?.map { it.sleepMinutes }?.average()?.roundToInt(),
            avgPhoneAfterRain = rain.takeIf { it.isNotEmpty() }?.map { it.phoneAfterRain }?.average()?.roundToInt(),
            sleptWithRainShare = rain.takeIf { it.isNotEmpty() }?.let { r -> r.count { it.sleptWithRain } * 100 / r.size },
            bestSound = best,
            avgSnoozes = list.filter { it.alarmAt > 0 }.takeIf { it.isNotEmpty() }?.map { it.snoozes }?.average() ?: 0.0,
        )
    }

    /** Minutos de sueño de cada una de las últimas 7 noches (la más antigua primero) terminando en [lastNight]. */
    fun week(list: List<Night>, lastNight: Long): List<Int> {
        val by = list.associateBy { it.night }
        return (6 downTo 0).map { d ->
            val c = Calendar.getInstance().apply { timeInMillis = lastNight; add(Calendar.DAY_OF_YEAR, -d) }
            by[c.timeInMillis]?.sleepMinutes ?: 0
        }
    }

    /** "± 25 min" etc. */
    fun fmtSpread(m: Int) = "± ${abs(m)} min"
}

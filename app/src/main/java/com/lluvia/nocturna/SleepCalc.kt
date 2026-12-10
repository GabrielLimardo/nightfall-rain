package com.lluvia.nocturna

import kotlin.math.roundToInt

/**
 * Calcula horas de despertar (o de acostarse) que caen al final de un ciclo de sueño, para no despertar a mitad de uno.
 *
 * Horas recomendadas por edad según la National Sleep Foundation / AASM. Estas guías dependen solo de la edad:
 * el sexo, el peso y la altura no cambian la cantidad recomendada.
 */
object SleepCalc {
    data class Need(val min: Double, val max: Double) {
        val mid get() = (min + max) / 2
        fun fmt() = "${fmtH(min)}–${fmtH(max)} h"
        private fun fmtH(h: Double) = if (h % 1.0 == 0.0) "${h.toInt()}" else dec1(h)
    }

    fun need(age: Int): Need = when {
        age <= 0 -> Need(7.0, 9.0) // sin edad: adulto
        age <= 2 -> Need(11.0, 14.0)
        age <= 5 -> Need(10.0, 13.0)
        age <= 13 -> Need(9.0, 11.0)
        age <= 17 -> Need(8.0, 10.0)
        age <= 64 -> Need(7.0, 9.0)
        else -> Need(7.0, 8.0)
    }

    /** [cycles] ciclos completos; [time] la hora resultante (ms); [kind] -1 = un ciclo menos, 0 = recomendada, 1 = uno más. */
    data class Option(val cycles: Int, val minutesAsleep: Int, val time: Long, val kind: Int)

    /** Horas objetivo: [goal] > 0 son horas fijas (por ejemplo 8); 0 = la mitad del rango para la edad. */
    fun targetHours(goal: Double, age: Int) = if (goal > 0) goal else need(age).mid

    private fun cyclesFor(hours: Double, cycle: Int) = maxOf(2, (hours * 60 / cycle).roundToInt())

    /** Me acuesto a [bedtime]: tres horas de despertar al final de un ciclo. */
    fun wakeOptions(bedtime: Long, hours: Double, latencyMin: Int, cycleMin: Int): List<Option> {
        val n = cyclesFor(hours, cycleMin)
        return (-1..1).map { k ->
            val c = n + k
            Option(c, c * cycleMin, bedtime + (latencyMin + c * cycleMin) * 60_000L, k)
        }
    }

    /** Quiero despertar a [wake]: tres horas para acostarse (ya cuenta el tiempo que tardo en dormirme). */
    fun bedOptions(wake: Long, hours: Double, latencyMin: Int, cycleMin: Int): List<Option> {
        val n = cyclesFor(hours, cycleMin)
        return (-1..1).map { k ->
            val c = n + k
            Option(c, c * cycleMin, wake - (latencyMin + c * cycleMin) * 60_000L, k)
        }
    }
}

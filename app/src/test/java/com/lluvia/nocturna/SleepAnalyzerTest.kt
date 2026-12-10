package com.lluvia.nocturna

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class SleepAnalyzerTest {
    private val min = 60_000L
    private val h = 60 * min

    /** Medianoche de un día fijo (lunes 2 de diciembre de 2024) en la zona horaria local. */
    private val day: Long = Calendar.getInstance().apply {
        set(2024, Calendar.DECEMBER, 2, 0, 0, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    /** Hora del día [day] (24 = medianoche siguiente, 31 = 07:00 del día siguiente). */
    private fun at(hours: Double) = day + (hours * h).toLong()

    private fun use(fromH: Double, toH: Double) = SleepAnalyzer.Use(at(fromH), at(toH))

    @Test fun eventosAUsos() {
        val ev = listOf(at(20.0) to true, at(20.5) to false, at(23.0) to true, at(23.25) to false)
        val u = SleepAnalyzer.uses(ev, at(18.0), at(38.0))
        assertEquals(listOf(use(20.0, 20.5), use(23.0, 23.25)), u)
    }

    @Test fun pantallaYaEncendidaAlEmpezarLaVentana() {
        // Se encendió a las 17:00 (antes de la ventana) y se apagó a las 18:30
        val ev = listOf(at(17.0) to true, at(18.5) to false)
        assertEquals(listOf(use(18.0, 18.5)), SleepAnalyzer.uses(ev, at(18.0), at(38.0)))
        // Sin eventos previos: si el primero es "apagada", estaba encendida desde el inicio
        assertEquals(listOf(use(18.0, 19.0)), SleepAnalyzer.uses(listOf(at(19.0) to false), at(18.0), at(38.0)))
    }

    @Test fun nocheNormal() {
        // Uso por la tarde, móvil hasta las 00:30, mirada corta a las 3:00, despierta a las 7:10
        val uses = listOf(use(20.0, 21.0), use(23.5, 24.5), SleepAnalyzer.Use(at(27.0), at(27.0) + min), use(31.0 + 10 / 60.0, 32.0))
        val b = SleepAnalyzer.findSleep(uses, at(18.0), at(38.0))!!
        assertEquals(at(24.5), b.phoneDown)
        assertEquals(at(31.0) + 10 * min, b.end)
        assertEquals(1, b.awakenings) // la mirada de 1 min cuenta como despertar pero no corta la noche
        assertEquals(at(24.5), b.anchorDown) // un minuto no reinicia los ciclos
    }

    @Test fun despertarLargoNoPartLaNocheYReiniciaCiclos() {
        // Duerme 0:30-3:00, 15 min con el móvil, duerme 3:15-7:00
        val uses = listOf(use(23.0, 24.5), use(27.0, 27.25), use(31.0, 32.0))
        val b = SleepAnalyzer.findSleep(uses, at(18.0), at(38.0))!!
        assertEquals(at(24.5), b.phoneDown)
        assertEquals(at(31.0), b.end)
        assertEquals(at(27.25), b.anchorDown)
        assertEquals(15 * min, b.awakeMs)
    }

    @Test fun sinTramoLargoNoHayNoche() {
        val uses = (0 until 20).map { i -> use(18.0 + i, 18.0 + i + 0.6) }
        assertNull(SleepAnalyzer.findSleep(uses, at(18.0), at(38.0)))
    }

    @Test fun despertadorPorCiclos() {
        val asleep = at(24.0 + 40 / 60.0) // 00:40
        val limit = at(31.0)              // 07:00
        // 4 ciclos de 90 -> 06:40, 20 min antes del límite
        assertEquals(at(30.0 + 40 / 60.0), SleepAnalyzer.cycleWake(asleep, limit, 90, 45))
        // Con una ventana de 15 min no se adelanta
        assertEquals(limit, SleepAnalyzer.cycleWake(asleep, limit, 90, 15))
        // Dormido justo antes del límite: suena en el límite
        assertEquals(limit, SleepAnalyzer.cycleWake(at(30.5), limit, 90, 45))
    }

    @Test fun cadaHoraPorCiclosCaeAlFinalDeUnCicloYNuncaDespuesDelLimite() {
        val limit = at(31.0)
        for (m in 0 until 300 step 7) {
            val asleep = at(22.0) + m * min
            val t = SleepAnalyzer.cycleWake(asleep, limit, 90, 90)
            assertTrue(t <= limit)
            assertEquals(0L, (t - asleep) % (90 * min))
        }
    }

    @Test fun nocheConLluviaQueTerminaAntesDeDormirse() {
        // Lluvia de 30 min a las 00:00; deja el móvil a la 01:00 y se duerme a las 01:15
        val n = SleepAnalyzer.Night(day, at(25.0), at(25.25), at(31.0), 0, 0,
            rainStart = at(24.0), rainEnd = at(24.5), rainSound = "suave")
        assertEquals(60, n.phoneAfterRain)
        assertFalse(n.sleptWithRain)
        assertEquals(5 * 60 + 45, n.sleepMinutes)
    }

    @Test fun nocheConLluviaQueSigueSonando() {
        val n = SleepAnalyzer.Night(day, at(24.1), at(24.35), at(31.0), 0, 0,
            rainStart = at(24.0), rainEnd = at(25.0), rainSound = "suave")
        assertTrue(n.sleptWithRain)
        assertEquals(6, n.phoneAfterRain)
    }

    @Test fun lluviaPuestaCuandoYaDormia() {
        // Se durmió a las 23:28 y la lluvia se puso a las 02:21 (en un despertar): no cuenta como "dormirse con lluvia".
        val n = SleepAnalyzer.Night(day, at(23.2), at(23.47), at(33.5), 18, 25,
            rainStart = at(26.35), rainEnd = at(26.85), rainSound = "ligera")
        assertTrue(n.rainAfterAsleep)
        assertFalse(n.rainAtBedtime)
        assertFalse(n.sleptWithRain)
        // En el resumen se compara como noche "sin lluvia"
        val s = SleepAnalyzer.summary(listOf(n), 7.5)!!
        assertEquals(0, s.rainNights)
        assertNotNull(s.avgSleepNoRain)
    }

    @Test fun finalDeCiclo() {
        // 00:30 + 4 ciclos de 90 = 06:30
        assertTrue(SleepAnalyzer.Night(day, at(24.25), at(24.5), at(30.5), 0, 0).wokeAtCycleEnd)
        assertFalse(SleepAnalyzer.Night(day, at(24.25), at(24.5), at(31.25), 0, 0).wokeAtCycleEnd)
    }

    @Test fun laNocheEmpiezaAntesDeLasCatorce() {
        assertEquals(day, SleepAnalyzer.nightOf(at(23.0)))
        assertEquals(day, SleepAnalyzer.nightOf(at(31.0)))   // 07:00 del día siguiente = noche anterior
        assertEquals(at(24.0), SleepAnalyzer.nightOf(at(39.0))) // 15:00 del día siguiente = noche nueva
    }

    @Test fun resumen() {
        val a = SleepAnalyzer.Night(day, at(23.75), at(24.0), at(32.0), 1, 5, rainStart = at(23.5), rainEnd = at(24.5), rainSound = "mar")
        val b = SleepAnalyzer.Night(day + 24 * h, at(24.0 + 24.75), at(24.0 + 25.0), at(24.0 + 31.0), 0, 0)
        val s = SleepAnalyzer.summary(listOf(a, b), 8.0)
        assertNotNull(s); s!!
        assertEquals(2, s.nights)
        assertEquals((475 + 360) / 2.0, s.avgSleep.toDouble(), 1.0)
        assertEquals(480 - 475 + 480 - 360, s.debt)
        assertEquals(50, s.goalShare)
        assertEquals(1, s.rainNights)
        assertEquals(100, s.sleptWithRainShare)
        assertEquals(30, s.bedSpread) // 00:00 y 01:00 -> ± 30 min
    }

    @Test fun semana() {
        val n = SleepAnalyzer.Night(day, at(23.0), at(23.25), at(30.25), 0, 0)
        val w = SleepAnalyzer.week(listOf(n), day)
        assertEquals(7, w.size)
        assertEquals(420, w.last())
        assertEquals(0, w.first())
    }
}

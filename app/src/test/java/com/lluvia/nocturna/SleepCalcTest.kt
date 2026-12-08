package com.lluvia.nocturna

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepCalcTest {
    private val min = 60_000L

    @Test fun ochoHorasDanCincoCiclosConUnoMenosYUnoMas() {
        val opts = SleepCalc.wakeOptions(0L, 8.0, 15, 90) // 8 h / 90 min = 5,33 -> 5 ciclos
        assertEquals(listOf(4, 5, 6), opts.map { it.cycles })
        // 15 min para dormirse + 5 ciclos de 90 = 7 h 45 min después de acostarse
        assertEquals((15 + 450) * min, opts[1].time)
        assertEquals(listOf(-1, 0, 1), opts.map { it.kind })
    }

    @Test fun cadaDespertarCaeAlFinalDeUnCiclo() {
        for (o in SleepCalc.wakeOptions(0L, 8.0, 10, 90))
            assertEquals(0L, (o.time - 10 * min) % (90 * min))
    }

    @Test fun alReves() {
        val wake = 24 * 60 * min
        val opts = SleepCalc.bedOptions(wake, 8.0, 15, 90)
        assertEquals(wake - (15 + 5 * 90) * min, opts[1].time)
        assertTrue(opts[0].time > opts[1].time && opts[1].time > opts[2].time)
    }

    @Test fun horasSegunEdad() {
        assertEquals(8.0, SleepCalc.targetHours(0.0, 30), 1e-9)   // 7–9 h
        assertEquals(9.0, SleepCalc.targetHours(0.0, 16), 1e-9)   // 8–10 h
        assertEquals(7.5, SleepCalc.targetHours(0.0, 70), 1e-9)   // 7–8 h
        assertEquals(8.0, SleepCalc.targetHours(8.0, 70), 1e-9)   // fijo gana
        assertEquals("7–9 h", SleepCalc.need(30).fmt())
    }
}

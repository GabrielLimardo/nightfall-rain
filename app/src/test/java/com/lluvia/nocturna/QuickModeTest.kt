package com.lluvia.nocturna

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickModeTest {
    private val min = 60_000L

    @Test fun siestaDura20MinutosYLlevaAlarma() {
        assertEquals(20, QuickMode.NAP.minutes)
        assertTrue(QuickMode.NAP.alarm)
        assertEquals(1_000L + 20 * min, QuickMode.NAP.endAt(1_000L))
    }

    @Test fun dormirDura30MinutosYNoLlevaAlarma() {
        assertEquals(30, QuickMode.SLEEP.minutes)
        assertFalse(QuickMode.SLEEP.alarm)
        assertEquals(1_000L + 30 * min, QuickMode.SLEEP.endAt(1_000L))
    }

    @Test fun laAlarmaSuenaJustoCuandoTerminaLaLluvia() {
        assertEquals(QuickMode.NAP.endAt(5_000L), QuickMode.NAP.alarmAt(5_000L))
        assertNull(QuickMode.SLEEP.alarmAt(5_000L))
    }

    @Test fun seRecuperaPorCodigo() {
        assertEquals(QuickMode.NAP, QuickMode.from("nap"))
        assertEquals(QuickMode.SLEEP, QuickMode.from("sleep"))
        assertNull(QuickMode.from(null))
        assertNull(QuickMode.from("otro"))
    }

    @Test fun minutosQueFaltanSeRedondeanHaciaArriba() {
        assertEquals(20, QuickMode.minutesLeft(20 * min, 0L))
        assertEquals(20, QuickMode.minutesLeft(20 * min, 1L))
        assertEquals(1, QuickMode.minutesLeft(10_000L, 0L))
        assertEquals(0, QuickMode.minutesLeft(0L, 5_000L))
    }
}

package com.lluvia.nocturna

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class BackupTest {
    private val prefs = mapOf(
        "sound" to "mix:Lluvia y fogata", "volume" to 0.7f, "wakeEnabled" to true, "wakeHour" to 7,
        "lastCheck" to 1_700_000_000_000L, "tags" to setOf("a", "b"),
        // No se copian:
        "plus" to true, "wakeAdjusted" to 123L, "alarmSnoozes" to 2,
        "mixes" to """[{"name":"Lluvia y fogata","parts":[{"id":"suave","g":1.0}]}]""",
    )
    private val files = mapOf("stats.jsonl" to "{\"s\":1}\n", "sleep.jsonl" to "", "otro.txt" to "no")

    @Test fun idaYVuelta() {
        val d = Backup.decode(Backup.encode(prefs, files, "2.5", 42L))
        assertEquals("mix:Lluvia y fogata", d.prefs["sound"])
        assertEquals(0.7f, d.prefs["volume"])
        assertEquals(true, d.prefs["wakeEnabled"])
        assertEquals(7, d.prefs["wakeHour"])
        assertEquals(1_700_000_000_000L, d.prefs["lastCheck"])
        assertEquals(setOf("a", "b"), d.prefs["tags"])
        assertEquals(prefs["mixes"], d.prefs["mixes"])
        assertEquals("{\"s\":1}\n", d.files["stats.jsonl"])
        assertEquals("", d.files["sleep.jsonl"])
    }

    @Test fun noCopiaEstadoDelTelefono() {
        val d = Backup.decode(Backup.encode(prefs, files, "2.5", 42L))
        assertFalse(d.prefs.containsKey("plus"))
        assertFalse(d.prefs.containsKey("wakeAdjusted"))
        assertFalse(d.prefs.containsKey("alarmSnoozes"))
        assertFalse(d.files.containsKey("otro.txt"))
    }

    @Test(expected = IllegalArgumentException::class) fun rechazaOtroJson() {
        Backup.decode("""{"hola":1}""")
    }

    @Test(expected = IllegalArgumentException::class) fun rechazaTexto() {
        Backup.decode("esto no es json")
    }

    @Test fun csvDeNoches() {
        val utc = TimeZone.getTimeZone("UTC")
        val day = Calendar.getInstance(utc).apply { clear(); set(2026, Calendar.DECEMBER, 9) }.timeInMillis
        val h = 3_600_000L
        val n = SleepAnalyzer.Night(day, day + 23 * h, day + 23 * h + 15 * 60_000L, day + 30 * h + 15 * 60_000L, 1, 5,
            rainStart = day + 23 * h, rainEnd = day + 24 * h, rainSound = "mix:a,b")
        val csv = Backup.sleepCsv(listOf(n), utc).trim().lines()
        assertEquals(2, csv.size)
        assertTrue(csv[0].startsWith("night,phone_down,asleep,wake"))
        assertEquals("2026-12-09,23:00,23:15,06:15,415,4.7,1,5,\"mix:a,b\",60,,0", csv[1])
    }
}

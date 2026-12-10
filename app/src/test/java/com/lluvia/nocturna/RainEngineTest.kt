package com.lluvia.nocturna

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

/** Prueba el sintetizador sin altavoz: genera audio en memoria y lo mide. */
class RainEngineTest {
    private val sr = 44100
    private val frames = 1024

    private class Stats(val rms: Double, val peak: Double, val bad: Boolean)

    private fun run(e: RainEngine, seconds: Double): Stats {
        val buf = FloatArray(frames * 2)
        var sum = 0.0; var n = 0L; var peak = 0.0; var bad = false
        repeat((seconds * sr / frames).toInt()) {
            e.render(buf, frames)
            for (x in buf) {
                if (x.isNaN() || x.isInfinite()) bad = true
                sum += x.toDouble() * x; n++; peak = maxOf(peak, abs(x.toDouble()))
            }
        }
        return Stats(sqrt(sum / n), peak, bad)
    }

    /** Grabación falsa de 20 s (ruido) para probar el bucle sin el decodificador del teléfono. */
    private val fakeClip = Clip(ShortArray(44100 * 20) { (java.util.Random(it.toLong()).nextGaussian() * 3000).toInt().toShort() }, 1)
    private val loaded = ArrayList<String>()
    private fun engineWith(sound: String) =
        RainEngine { name -> synchronized(loaded) { loaded += name }; fakeClip }.apply { setVolume(.7f); setSound(sound) }

    @Test fun cadaSonidoSuenaYNoSatura() {
        val limits = mapOf(0 to (.03 to .14), 1 to (.06 to .2), 2 to (.09 to .3), 3 to (.05 to .2))
        val errors = ArrayList<String>()
        for (s in Rain.SOUNDS.filter { it.file == null }) {
            val e = engineWith(s.id)
            run(e, 3.0) // pasa la subida inicial de volumen
            // ruidos con olas o ráfagas lentas: se mide más tiempo para promediar
            val st = run(e, if (s.group == 3) 20.0 else 5.0)
            println("%-9s rms=%.3f pico=%.3f".format(s.id, st.rms, st.peak))
            assertTrue("${s.id}: valores inválidos", !st.bad)
            val (lo, hi) = limits.getValue(s.group)
            // los truenos sueltos dependen de cuántos caen en la ventana medida
            if (st.rms <= (if (s.id == "truenos") lo * .4 else lo)) errors += "${s.id}: demasiado bajo (${"%.3f".format(st.rms)})"
            if (st.rms >= hi) errors += "${s.id}: demasiado alto (${"%.3f".format(st.rms)})"
            assertTrue("${s.id}: fuera de rango", st.peak <= 1.0)
        }
        assertTrue(errors.joinToString("; "), errors.isEmpty())
    }

    @Test fun suavesSuenanMenosQueIntensas() {
        fun avg(g: Int) = Rain.SOUNDS.filter { it.group == g && it.file == null }
            .map { val e = engineWith(it.id); run(e, 3.0); run(e, 5.0).rms }.average()
        val (a, b, c) = Triple(avg(0), avg(1), avg(2))
        println("promedio suaves=%.3f moderadas=%.3f intensas=%.3f".format(a, b, c))
        assertTrue(a < b && b < c)
    }

    @Test fun grabacionesSuenanEnBucleSinCortes() {
        for (s in Rain.SOUNDS.filter { it.file != null }) {
            val e = engineWith(s.id)
            Thread.sleep(50) // la carga ocurre en otro hilo
            run(e, 3.0)
            // 45 s cruza el final de la grabación de 20 s dos veces
            val buf = FloatArray(frames * 2); var minBlock = 1.0; var bad = false
            repeat((45.0 * sr / frames).toInt()) {
                e.render(buf, frames)
                var sum = 0.0; for (x in buf) { if (x.isNaN()) bad = true; sum += x * x }
                minBlock = minOf(minBlock, sqrt(sum / buf.size))
            }
            println("%-14s bloque más bajo rms=%.3f".format(s.id, minBlock))
            assertTrue("${s.id}: NaN", !bad)
            assertTrue("${s.id}: hay un hueco de silencio en el bucle ($minBlock)", minBlock > 0.01)
        }
        assertEquals(Rain.SOUNDS.count { it.file != null }, loaded.distinct().size)
    }

    @Test fun cadaGrabacionTieneSuArchivo() {
        val dir = java.io.File("src/main/assets/sounds")
        for (s in Rain.SOUNDS.filter { it.file != null })
            assertTrue("Falta ${s.file}.ogg", java.io.File(dir, "${s.file}.ogg").isFile)
    }

    @Test fun mezclaSuenaConVariasCapas() {
        val e = RainEngine { fakeClip }.apply { setVolume(.7f) }
        e.setMix(listOf("suave" to 1.0, "truenos" to .5, "fogata" to .8))
        run(e, 3.0)
        assertEquals(3, e.layerCount)
        assertTrue(run(e, 3.0).rms > .03)
        e.setGain("fogata", .2)
        run(e, 3.0)
        assertEquals(3, e.layerCount)
    }

    @Test fun despertadorSubePocoAPoco() {
        val e = engineWith("suave")
        e.fadeIn(4.0)
        val a = run(e, 1.0).rms; run(e, 2.0); val b = run(e, 1.5).rms
        assertTrue("debía subir ($a -> $b)", b > a * 2)
    }

    @Test fun tormentaTieneTruenos() {
        val e = engineWith("tormenta")
        run(e, 15.0)
        assertTrue("No sonó ningún trueno en 15 s", e.lastThunder > 0)
    }

    @Test fun elDesvanecidoLlegaASilencio() {
        val e = engineWith("fuerte")
        run(e, 3.0)
        e.fadeTo(0.0, 1.0)
        run(e, 1.2)
        val st = run(e, 0.5)
        assertTrue("Sigue sonando tras el desvanecido (${st.rms})", st.rms < 1e-4)
    }

    @Test fun cambiarDeSonidoNoAcumulaCapas() {
        val e = engineWith("suave")
        run(e, 1.0)
        e.setSound("tormenta"); e.setSound("bosque")
        run(e, 3.5)
        assertEquals(1, e.layerCount)
    }

    @Test fun volumeCeroEsSilencio() {
        val e = engineWith("techo")
        e.setVolume(0f)
        run(e, 4.0)
        assertTrue(run(e, 1.0).rms < 1e-3)
    }

    @Test fun generaMasRapidoQueTiempoReal() {
        val e = engineWith("tormenta")
        val t0 = System.nanoTime()
        run(e, 20.0)
        val secs = (System.nanoTime() - t0) / 1e9
        println("20 s de tormenta generados en %.2f s (%.0fx tiempo real)".format(secs, 20 / secs))
        assertTrue("Demasiado lento: $secs s", secs < 4.0)
    }
}

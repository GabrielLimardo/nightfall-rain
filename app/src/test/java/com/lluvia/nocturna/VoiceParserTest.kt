package com.lluvia.nocturna

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class VoiceParserTest {
    private fun p(s: String) = VoiceParser.parse(s, "es")

    private fun check(phrase: String, sound: String?, minutes: Int?) {
        val c = p(phrase)
        assertNotNull("No entendió: $phrase", c)
        assertFalse("No debía detener: $phrase", c!!.stop)
        assertEquals("Sonido de: $phrase", sound, c.sound)
        assertEquals("Minutos de: $phrase", minutes, c.minutes)
        assertTrue(c.play)
    }

    @Test fun sonidoYMinutos() {
        check("tormenta por 45 minutos", "tormenta", 45)
        check("Tormenta Eléctrica 10 minutos", "tormenta", 10)
        check("lluvia en el techo una hora", "techo", 60)
        check("media hora de lluvia suave", "suave", 30)
        check("pon lluvia fuerte dos horas", "fuerte", 120)
        check("una hora y media de tormenta", "tormenta", 90)
        check("dos horas y media de bosque", "bosque", 150)
        check("lluvia en la ventana quince minutos", "ventana", 15)
        check("aguacero cuarenta y cinco minutos", "fuerte", 45)
        check("llovizna veinte minutos", "suave", 20)
        check("un cuarto de hora de lluvia", null, 15)
        check("lluvia y pájaros una hora", "pajaros", 60)
        check("llovizna lejana media hora", "lejana", 30)
        check("tormenta real 20 minutos", "tormenta_real", 20)
        check("lluvia en el porche con truenos", "porche_trueno", null)
        check("lluvia en la carpa", "carpa", null)
        check("goteo 10 minutos", "goteo", 10)
        check("lluvia contra la ventana", "ventana_real", null)
        check("lluvia ligera", "ligera", null)
    }

    @Test fun soloSonidoOSoloTiempo() {
        check("pon la tormenta", "tormenta", null)
        check("lluvia 30 minutos", null, 30)
        check("lluvia para dormir 20 minutos", null, 20)
        check("lluvia sin límite", null, 0)
    }

    @Test fun limiteDeDoceHoras() {
        check("lluvia 900 minutos", null, Rain.MAX_MINUTES)
    }

    @Test fun detener() {
        for (s in listOf("para", "Para.", "para la lluvia", "apaga la lluvia", "detener", "silencio", "pausa", "quita el sonido"))
            assertTrue("Debía detener: $s", p(s)?.stop == true)
    }

    @Test fun volumen() {
        assertEquals(.15f, p("sube el volumen")!!.volumeDelta)
        assertEquals(-.15f, p("baja el volumen")!!.volumeDelta)
        assertEquals(-.15f, p("bájale")!!.volumeDelta)
    }

    @Test fun frasesSinSentido() {
        assertNull(p("hola qué tal"))
        assertNull(p(""))
        // "trabajar" contiene "baja" pero no es una orden de volumen
        assertEquals(0f, p("lluvia mientras trabajo")?.volumeDelta ?: 0f)
    }

    @Test fun formatoDeTiempo() {
        assertEquals("15 min", Rain.fmtMin(15))
        assertEquals("1 h", Rain.fmtMin(60))
        assertEquals("1 h 30 min", Rain.fmtMin(90))
        assertEquals("12 h", Rain.fmtMin(720))
    }

    private fun check(lang: String, phrase: String, sound: String?, minutes: Int?) {
        val c = VoiceParser.parse(phrase, lang)
        assertNotNull("[$lang] No entendió: $phrase", c)
        assertFalse("[$lang] No debía detener: $phrase", c!!.stop)
        assertEquals("[$lang] Sonido de: $phrase", sound, c.sound)
        assertEquals("[$lang] Minutos de: $phrase", minutes, c.minutes)
    }

    private fun stops(lang: String, phrase: String) = assertTrue("[$lang] Debía detener: $phrase", VoiceParser.parse(phrase, lang)!!.stop)
    private fun volume(lang: String, phrase: String, up: Boolean) {
        val d = VoiceParser.parse(phrase, lang)!!.volumeDelta
        assertTrue("[$lang] Volumen de: $phrase", if (up) d > 0 else d < 0)
    }

    /** Los ejemplos que muestra la ayuda de cada idioma tienen que funcionar. */
    @Test fun ingles() {
        check("en", "storm 45 minutes", "tormenta", 45)
        check("en", "sea one hour", "mar", 60)
        check("en", "distant drizzle half an hour", "lejana", 30)
        check("en", "heavy rain for an hour and a half", "fuerte", 90)
        check("en", "rain on the roof two hours", "techo", 120)
        check("en", "white noise", "blanco", null)
        volume("en", "volume up", true); volume("en", "turn it down", false)
        stops("en", "stop"); stops("en", "turn off the rain")
    }

    @Test fun aleman() {
        check("de", "Gewitter 45 Minuten", "tormenta", 45)
        check("de", "Meer eine Stunde", "mar", 60)
        check("de", "ferner Nieselregen eine halbe Stunde", "lejana", 30)
        check("de", "Regen auf dem Dach zwei Stunden", "techo", 120)
        check("de", "Lagerfeuer anderthalb Stunden", "fogata", 90)
        volume("de", "lauter", true); volume("de", "leiser", false)
        stops("de", "Stopp")
    }

    @Test fun italiano() {
        check("it", "temporale 45 minuti", "tormenta", 45)
        check("it", "mare un'ora", "mar", 60)
        check("it", "pioggerella lontana mezz'ora", "lejana", 30)
        check("it", "pioggia forte un'ora e mezza", "fuerte", 90)
        volume("it", "alza il volume", true); volume("it", "abbassa", false)
        stops("it", "ferma")
    }

    @Test fun frances() {
        check("fr", "orage 45 minutes", "tormenta", 45)
        check("fr", "mer une heure", "mar", 60)
        check("fr", "bruine lointaine une demi-heure", "lejana", 30)
        check("fr", "feu de camp une heure et demie", "fogata", 90)
        volume("fr", "plus fort", true); volume("fr", "baisse le son", false)
        stops("fr", "arrête")
    }

    @Test fun portugues() {
        check("pt", "tempestade 45 minutos", "tormenta", 45)
        check("pt", "mar uma hora", "mar", 60)
        check("pt", "garoa distante meia hora", "lejana", 30)
        check("pt", "chuva forte uma hora e meia", "fuerte", 90)
        volume("pt", "aumenta o volume", true); volume("pt", "abaixa", false)
        stops("pt", "para"); stops("pt", "desliga a chuva")
    }

    /** Si la frase viene en otro idioma que el de la app, se entiende igual. */
    @Test fun otroIdioma() {
        check("en", "tormenta 30 minutos", "tormenta", 30)
        check("es", "storm half an hour", "tormenta", 30)
    }
}

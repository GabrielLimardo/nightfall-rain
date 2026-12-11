package com.lluvia.nocturna

import android.content.Context
import java.text.Normalizer

/**
 * [group]: 0 = suave, 1 = moderada, 2 = intensa, 3 = ruidos y naturaleza.
 * [file]: grabación real en assets/sounds (null = sintetizada). [credit]: autor y licencia si la grabación lo pide.
 */
data class Sound(val id: String, val nameRes: Int, val hintRes: Int, val group: Int, val file: String? = null, val credit: String? = null) {
    val name: String get() = t(nameRes)
    val hint: String get() = t(hintRes)
}

/** Una mezcla guardada: varias capas, cada una con su volumen (0..1). */
data class Mix(val name: String, val parts: List<Pair<String, Double>>)

/** Mezcla prearmada que trae la app (id "preset:<key>"); no se guarda ni se puede borrar. */
data class Preset(val key: String, val nameRes: Int, val parts: List<Pair<String, Double>>)

/** Estado compartido entre la pantalla, el servicio, el widget y las alarmas. */
object Rain {
    val SOUNDS = listOf(
        Sound("lejana", R.string.snd_lejana, R.string.h_lejana, 0),
        Sound("ligera", R.string.snd_ligera, R.string.h_ligera, 0, "ligera"),
        Sound("goteo", R.string.snd_goteo, R.string.h_goteo, 0),
        Sound("suave", R.string.snd_suave, R.string.h_suave, 0),
        Sound("lluvia_real", R.string.snd_lluvia_real, R.string.h_rec_lluvia, 0, "lluvia_real"),
        Sound("ventana", R.string.snd_ventana, R.string.h_ventana, 0),

        Sound("ventana_real", R.string.snd_ventana_real, R.string.h_rec_ventana, 1, "ventana_real"),
        Sound("porche", R.string.snd_porche, R.string.h_rec_porche, 1, "porche"),
        Sound("pajaros", R.string.snd_pajaros, R.string.h_rec_pajaros, 1, "pajaros"),
        Sound("carpa", R.string.snd_carpa, R.string.h_carpa, 1),
        Sound("bosque", R.string.snd_bosque, R.string.h_bosque, 1),
        Sound("techo", R.string.snd_techo, R.string.h_techo, 1),

        Sound("fuerte", R.string.snd_fuerte, R.string.h_fuerte, 2),
        Sound("tormenta", R.string.snd_tormenta, R.string.h_tormenta, 2),
        Sound("tormenta_real", R.string.snd_tormenta_real, R.string.h_rec_tormenta, 2, "tormenta_real"),
        Sound("porche_trueno", R.string.snd_porche_trueno, R.string.h_rec_porche_trueno, 2, "porche_trueno"),

        Sound("rosa", R.string.snd_rosa, R.string.h_rosa, 3),
        Sound("marron", R.string.snd_marron, R.string.h_marron, 3),
        Sound("blanco", R.string.snd_blanco, R.string.h_blanco, 3),
        Sound("ventilador", R.string.snd_ventilador, R.string.h_ventilador, 3),
        Sound("mar", R.string.snd_mar, R.string.h_mar, 3),
        Sound("viento", R.string.snd_viento, R.string.h_viento, 3),
        Sound("fogata", R.string.snd_fogata, R.string.h_fogata, 3),
        Sound("grillos", R.string.snd_grillos, R.string.h_grillos, 3),
        Sound("truenos", R.string.snd_truenos, R.string.h_truenos, 3),
    ) + Extra.SOUNDS
    /** Mezclas prearmadas (gratis), además de las que arma cada uno. */
    val PRESETS_MIX = listOf(
        Preset("cabana", R.string.pm_cabin, listOf("techo" to 1.0, "fogata" to .5, "truenos" to .35)),
        Preset("camping", R.string.pm_camping, listOf("carpa_real" to 1.0, "grillos" to .35, "fogata" to .4)),
        Preset("ciudad", R.string.pm_city, listOf("calle" to 1.0, "ventana" to .45)),
        Preset("costa", R.string.pm_coast, listOf("mar" to .8, "suave" to .7, "viento" to .25)),
        Preset("foco", R.string.pm_focus, listOf("marron" to .7, "ligera" to .6)),
    )
    val GROUPS get() = listOf(t(R.string.grp_soft), t(R.string.grp_moderate), t(R.string.grp_heavy), t(R.string.grp_noise))
    val PRESETS = listOf(15, 30, 45, 60, 90, 0)
    const val MAX_MINUTES = 720

    /** Qué hace la app al abrirse (por ejemplo con "Ok Google, abre Nightfall Rain"). */
    const val OPEN_PLAY = 0
    const val OPEN_LISTEN = 1
    const val OPEN_NOTHING = 2

    // ---- estado de la reproducción
    @Volatile var playing = false
    @Volatile var sound = "suave"
    @Volatile var volume = 0.7f
    @Volatile var timerMinutes = 60
    /** Temporizador que se guarda y usa "Ok Google"; el widget y "+15 min" no lo cambian. */
    @Volatile var defaultTimer = 60
    /** Hora (ms) en que se apaga; 0 = sin temporizador activo. */
    @Volatile var endAt = 0L

    // ---- ajustes
    @Volatile var openMode = OPEN_PLAY
    /** Volumen multimedia del teléfono al empezar a sonar, en % (0 = no cambiarlo). Solo sube. */
    @Volatile var phoneVolume = 50
    val PHONE_VOLUMES = listOf(0, 30, 50, 70)
    /** Segundos que tarda en apagarse al final del temporizador. */
    @Volatile var fadeSeconds = 300
    val FADES = listOf(30, 120, 300, 600, 900)
    @Volatile var stopOnUnplug = true
    @Volatile var blackClock = true
    /** Brillo del reloj en la pantalla negra, en %. */
    @Volatile var blackDim = 25
    val DIMS = listOf(10, 25, 50)
    @Volatile var widgetMinutes = 30
    /** "last" = la última que sonó; si no, el id del sonido, "mix:<nombre>" o "preset:<key>". */
    @Volatile var widgetSound = "last"
    val WIDGET_MINUTES = listOf(15, 30, 45, 60, 90)
    @Volatile var statsEnabled = true

    /** Inicio automático por la noche. Días: bit 0 = lunes ... bit 6 = domingo. */
    @Volatile var nightEnabled = false
    @Volatile var nightHour = 23
    @Volatile var nightMinute = 30
    @Volatile var nightDays = 0x7F
    @Volatile var nightSound = "last"
    @Volatile var nightTimer = 60

    /** Despertador con tono de alarma (no lluvia). Con [wakeSmart], la hora es el límite y suena al final de un ciclo. */
    @Volatile var wakeEnabled = false
    @Volatile var wakeHour = 7
    @Volatile var wakeMinute = 0
    @Volatile var wakeDays = 0x1F
    /** URI del tono de alarma; "" = el de alarma del teléfono. */
    @Volatile var wakeTone = ""
    /** Minutos que tarda el tono en llegar a todo volumen (0 = de golpe). */
    @Volatile var wakeRamp = 1
    @Volatile var wakeVolume = 80
    @Volatile var wakeVibrate = true
    @Volatile var wakeSnooze = 10
    @Volatile var wakeSmart = true
    /** Cuánto antes del límite puede sonar como mucho para caer al final de un ciclo. */
    @Volatile var wakeWindow = 45
    /** Plus: para apagar la alarma hay que resolver una suma. */
    @Volatile var wakePuzzle = false
    val RAMPS = listOf(0, 1, 3, 5)
    val WAKE_VOLUMES = listOf(60, 80, 100)
    val SNOOZES = listOf(5, 10, 15)
    val WINDOWS = listOf(20, 30, 45, 60, 90)

    /** Calculadora de ciclos: edad (0 = sin decir), horas objetivo (0 = según la edad), minutos para dormirse, ciclo. */
    @Volatile var age = 0
    @Volatile var sleepGoal = 8.0
    @Volatile var latency = 15
    @Volatile var cycle = 90
    /** 0 = me acuesto ahora, 1 = me acuesto a una hora, 2 = quiero despertar a una hora. */
    @Volatile var calcMode = 0
    @Volatile var calcHour = 23
    @Volatile var calcMinute = 0
    val GOALS = listOf(0.0, 7.0, 7.5, 8.0, 9.0)
    val LATENCIES = listOf(5, 10, 15, 20, 30)
    val CYCLES = listOf(80, 90, 100)

    /** Recordatorio de hora de acostarse: una notificación a la hora elegida. */
    @Volatile var remindEnabled = false
    @Volatile var remindHour = 23
    @Volatile var remindMinute = 0
    @Volatile var remindDays = 0x7F

    val mixes = ArrayList<Mix>()

    fun find(id: String) = SOUNDS.firstOrNull { it.id == id }
    fun preset(id: String) = if (id.startsWith("preset:")) PRESETS_MIX.firstOrNull { it.key == id.substring(7) } else null
    fun mix(id: String) = if (id.startsWith("mix:")) mixes.firstOrNull { it.name == id.substring(4) }
        else preset(id)?.let { Mix(t(it.nameRes), it.parts) }
    fun name(id: String) = when {
        id == "last" -> t(R.string.last_used)
        id.startsWith("mix:") -> id.substring(4)
        id.startsWith("preset:") -> preset(id)?.let { t(it.nameRes) } ?: id
        else -> find(id)?.name ?: id
    }
    fun exists(id: String) = find(id) != null || mix(id) != null

    /** Capas que suenan para un sonido o una mezcla. */
    fun parts(id: String): List<Pair<String, Double>> =
        mix(id)?.parts?.filter { find(it.first) != null }?.takeIf { it.isNotEmpty() } ?: listOf((find(id)?.id ?: "suave") to 1.0)

    /** Resuelve "last" al sonido que sonó por última vez. */
    fun resolve(id: String) = if (id == "last" || !exists(id)) sound else id

    fun fmtMin(m: Int): String = when {
        m >= 60 && m % 60 != 0 -> "${m / 60} h ${m % 60} min"
        m >= 60 -> "${m / 60} h"
        else -> "$m min"
    }

    /** Porcentaje con el espacio que corresponde en cada idioma ("50%" en inglés, "50 %" en español). */
    fun pct(n: Int) = t(R.string.pct, n)

    fun fmtFade(s: Int) = if (s < 60) "$s s" else "${s / 60} min"
    fun fmtTime(h: Int, m: Int) = String.format(java.util.Locale.US, "%02d:%02d", h, m)
    /** Iniciales de lunes a domingo en el idioma de la app. */
    val DAY_LETTERS: List<String> get() = t(R.string.day_letters).split(",")
    fun fmtDays(mask: Int) = when (mask) {
        0x7F -> t(R.string.days_all); 0x1F -> t(R.string.days_week); 0x60 -> t(R.string.days_weekend); 0 -> t(R.string.days_none)
        else -> DAY_LETTERS.filterIndexed { i, _ -> mask and (1 shl i) != 0 }.joinToString(" ")
    }

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences("lluvia", Context.MODE_PRIVATE)
        loadMixes(p.getString("mixes", "[]")!!)
        sound = p.getString("sound", sound)!!.takeIf { exists(it) } ?: "suave"
        volume = p.getFloat("volume", volume)
        openMode = p.getInt("openMode", OPEN_PLAY)
        phoneVolume = p.getInt("phoneVolume", 50)
        defaultTimer = p.getInt("timer", 60)
        if (!playing) timerMinutes = defaultTimer
        fadeSeconds = p.getInt("fadeSeconds", 300)
        stopOnUnplug = p.getBoolean("stopOnUnplug", true)
        blackClock = p.getBoolean("blackClock", true)
        blackDim = p.getInt("blackDim", 25)
        widgetMinutes = p.getInt("widgetMinutes", 30)
        widgetSound = p.getString("widgetSound", "last")!!
        statsEnabled = p.getBoolean("statsEnabled", true)
        nightEnabled = p.getBoolean("nightEnabled", false)
        nightHour = p.getInt("nightHour", 23); nightMinute = p.getInt("nightMinute", 30)
        nightDays = p.getInt("nightDays", 0x7F); nightSound = p.getString("nightSound", "last")!!
        nightTimer = p.getInt("nightTimer", 60)
        wakeEnabled = p.getBoolean("wakeEnabled", false)
        wakeHour = p.getInt("wakeHour", 7); wakeMinute = p.getInt("wakeMinute", 0)
        wakeDays = p.getInt("wakeDays", 0x1F); wakeTone = p.getString("wakeTone", "")!!
        // Claves nuevas: los valores del despertador con lluvia (subía en 10 min al 60 %) no sirven para una alarma.
        wakeRamp = p.getInt("wakeRamp2", 1); wakeVolume = p.getInt("wakeVolume2", 80)
        wakeVibrate = p.getBoolean("wakeVibrate", true); wakeSnooze = p.getInt("wakeSnooze", 10)
        wakeSmart = p.getBoolean("wakeSmart", true); wakeWindow = p.getInt("wakeWindow", 45)
        wakePuzzle = p.getBoolean("wakePuzzle", false)
        remindEnabled = p.getBoolean("remindEnabled", false)
        remindHour = p.getInt("remindHour", 23); remindMinute = p.getInt("remindMinute", 0)
        remindDays = p.getInt("remindDays", 0x7F)
        age = p.getInt("age", 0); sleepGoal = p.getFloat("sleepGoal", 8f).toDouble()
        latency = p.getInt("latency", 15); cycle = p.getInt("cycle", 90)
        calcMode = p.getInt("calcMode", 0); calcHour = p.getInt("calcHour", 23); calcMinute = p.getInt("calcMinute", 0)
    }

    fun save(ctx: Context) {
        ctx.getSharedPreferences("lluvia", Context.MODE_PRIVATE).edit()
            .putString("sound", sound).putFloat("volume", volume)
            .putInt("openMode", openMode).putInt("phoneVolume", phoneVolume).putInt("timer", defaultTimer)
            .putInt("fadeSeconds", fadeSeconds).putBoolean("stopOnUnplug", stopOnUnplug)
            .putBoolean("blackClock", blackClock).putInt("blackDim", blackDim)
            .putInt("widgetMinutes", widgetMinutes).putString("widgetSound", widgetSound)
            .putBoolean("statsEnabled", statsEnabled)
            .putBoolean("nightEnabled", nightEnabled).putInt("nightHour", nightHour).putInt("nightMinute", nightMinute)
            .putInt("nightDays", nightDays).putString("nightSound", nightSound).putInt("nightTimer", nightTimer)
            .putBoolean("wakeEnabled", wakeEnabled).putInt("wakeHour", wakeHour).putInt("wakeMinute", wakeMinute)
            .putInt("wakeDays", wakeDays).putString("wakeTone", wakeTone).putInt("wakeRamp2", wakeRamp)
            .putInt("wakeVolume2", wakeVolume).putBoolean("wakeVibrate", wakeVibrate).putInt("wakeSnooze", wakeSnooze)
            .putBoolean("wakeSmart", wakeSmart).putInt("wakeWindow", wakeWindow).putBoolean("wakePuzzle", wakePuzzle)
            .putBoolean("remindEnabled", remindEnabled).putInt("remindHour", remindHour)
            .putInt("remindMinute", remindMinute).putInt("remindDays", remindDays)
            .putInt("age", age).putFloat("sleepGoal", sleepGoal.toFloat()).putInt("latency", latency).putInt("cycle", cycle)
            .putInt("calcMode", calcMode).putInt("calcHour", calcHour).putInt("calcMinute", calcMinute)
            .putString("mixes", mixesJson())
            .apply()
    }

    fun mixesJson(): String {
        val arr = org.json.JSONArray()
        for (m in mixes) {
            val parts = org.json.JSONArray()
            for ((id, g) in m.parts) parts.put(org.json.JSONObject().put("id", id).put("g", g))
            arr.put(org.json.JSONObject().put("name", m.name).put("parts", parts))
        }
        return arr.toString()
    }

    fun loadMixes(json: String) {
        mixes.clear()
        try {
            val arr = org.json.JSONArray(json)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i); val ps = o.getJSONArray("parts")
                mixes += Mix(o.getString("name"), (0 until ps.length()).map { ps.getJSONObject(it).let { p -> p.getString("id") to p.getDouble("g") } })
            }
        } catch (e: Exception) { }
    }
}

/** Resultado de interpretar una frase dicha por voz. */
data class Command(
    val stop: Boolean = false,
    val sound: String? = null,
    val minutes: Int? = null,
    val volumeDelta: Float = 0f,
    val play: Boolean = false,
)

/**
 * Entiende frases como "tormenta 45 minutos" o "storm half an hour" en español, inglés, alemán, italiano, francés y portugués.
 * Cada idioma tiene su vocabulario; se usa el del idioma de la app y, si no entiende nada, se prueba con los demás.
 */
object VoiceParser {
    private class Vocab(
        /** Números dichos con palabras; el orden importa (lo más largo primero). */
        val num: List<Pair<String, Int>>,
        val halfHour: Regex,
        val quarter: Regex,
        /** "(\d+) horas y media" con el número en el grupo 1. */
        val nHalf: Regex,
        /** "hora y media" (90 min). */
        val oneHalf: Regex,
        val hour: String,
        val minute: String,
        val stop: List<Regex>,
        val up: Regex,
        val down: Regex,
        val noLimit: Regex,
        val play: Regex,
        /** Palabras de cada sonido; el orden importa: lo más específico primero. */
        val sounds: List<Pair<String, String>>,
    )

    private fun rx(s: String) = Regex(s)

    private val ES = Vocab(
        num = listOf(
            "cuarenta y cinco" to 45, "veinticinco" to 25, "veinte" to 20, "treinta" to 30,
            "cuarenta" to 40, "cincuenta" to 50, "sesenta" to 60, "noventa" to 90, "cien" to 100,
            "quince" to 15, "once" to 11, "doce" to 12, "diez" to 10, "nueve" to 9, "ocho" to 8,
            "siete" to 7, "seis" to 6, "cinco" to 5, "cuatro" to 4, "tres" to 3, "dos" to 2,
            "una" to 1, "uno" to 1, "un" to 1,
        ),
        halfHour = rx("media hora"), quarter = rx("cuarto de hora"),
        nHalf = rx("(\\d+) horas? y media"), oneHalf = rx("hora y media"),
        hour = "horas?|h", minute = "minutos?|min",
        // "para" solo cuenta como orden de detener al inicio ("para", "para la lluvia"), no en "lluvia para dormir".
        stop = listOf(
            rx("\\b(parar|paralo|parala|deten|detener|detenla|apaga|apagar|apagala|stop|silencio|pausa|quita)\\b"),
            rx("^\\s*para(\\s+(la|el|ya|todo|lluvia|eso|sonido)\\b.*)?\\s*$"),
        ),
        up = rx("\\b(sube|subele|mas alto|aumenta)\\b"), down = rx("\\b(baja|bajale|mas bajo|disminuye)\\b"),
        noLimit = rx("sin (limite|temporizador)"), play = rx("lluvia|pon|reproduce|empieza|inicia|toca"),
        sounds = listOf(
            "porche.*trueno|trueno.*porche" to "porche_trueno",
            "tormenta real|tormenta grabada|grabacion de tormenta" to "tormenta_real",
            "tormenta|trueno|electrica" to "tormenta",
            "pajaro|aves|pajaritos" to "pajaros",
            "porche|terraza|veranda|balcon" to "porche",
            "carpa|tienda de campana|campamento|camping" to "carpa",
            "goteo|gotera|goteando" to "goteo",
            "lejana|lejos|distante" to "lejana",
            "contra la ventana|ventana real" to "ventana_real",
            "ventana|vidrio|cristal" to "ventana",
            "techo|tejado|lamina|zinc" to "techo",
            "bosque|selva|arboles" to "bosque",
            "ruido rosa" to "rosa", "ruido marron|ruido cafe" to "marron", "ruido blanco" to "blanco",
            "ventilador" to "ventilador", "\\bmar\\b|olas|playa" to "mar", "viento" to "viento",
            "fogata|fuego|chimenea|hoguera" to "fogata", "grillo" to "grillos",
            "fuerte|aguacero|intensa|torrencial" to "fuerte",
            "ligera" to "ligera",
            "tranquila|real|grabada|natural" to "lluvia_real",
            "suave|llovizna" to "suave",
        ),
    )

    private val EN = Vocab(
        num = listOf(
            "forty five" to 45, "forty-five" to 45, "twenty five" to 25, "twenty" to 20, "thirty" to 30,
            "forty" to 40, "fifty" to 50, "sixty" to 60, "ninety" to 90, "hundred" to 100,
            "fifteen" to 15, "eleven" to 11, "twelve" to 12, "ten" to 10, "nine" to 9, "eight" to 8,
            "seven" to 7, "six" to 6, "five" to 5, "four" to 4, "three" to 3, "two" to 2,
            "one" to 1, "an" to 1, "a" to 1,
        ),
        halfHour = rx("half an hour|half hour"), quarter = rx("quarter of an hour|quarter hour"),
        nHalf = rx("(\\d+) and (?:a|1) half hours?|(\\d+) hours? and (?:a|1) half"), oneHalf = rx("hour and a half"),
        hour = "hours?|hrs?|h", minute = "minutes?|mins?",
        stop = listOf(rx("\\b(stop|pause|silence|quiet|turn off|switch off|shut up|enough)\\b")),
        up = rx("\\b(louder|volume up|turn up|turn it up|increase)\\b"), down = rx("\\b(quieter|softer|volume down|turn down|turn it down|lower|decrease)\\b"),
        noLimit = rx("no (limit|timer)|without (a )?(limit|timer)|forever"), play = rx("rain|play|start|put on"),
        sounds = listOf(
            "porch.*thunder|thunder.*porch" to "porche_trueno",
            "real storm|recorded storm|storm recording" to "tormenta_real",
            "storm|thunder|lightning" to "tormenta",
            "bird" to "pajaros",
            "porch|terrace|veranda|balcony" to "porche",
            "tent|camping|campsite" to "carpa",
            "drip" to "goteo",
            "distant|far away|faraway" to "lejana",
            "against the window|real window" to "ventana_real",
            "window|glass" to "ventana",
            "roof|tin|metal" to "techo",
            "forest|woods|jungle|trees" to "bosque",
            "pink noise" to "rosa", "brown noise" to "marron", "white noise" to "blanco",
            "\\bfan\\b" to "ventilador", "\\bsea\\b|ocean|waves|beach" to "mar", "wind" to "viento",
            "fire|campfire|fireplace|bonfire" to "fogata", "cricket" to "grillos",
            "heavy|downpour|pouring|torrential|hard rain" to "fuerte",
            "light" to "ligera",
            "calm|real|recorded|natural" to "lluvia_real",
            "soft|drizzle|gentle" to "suave",
        ),
    )

    private val DE = Vocab(
        num = listOf(
            "funfundvierzig" to 45, "funfundzwanzig" to 25, "zwanzig" to 20, "dreissig" to 30,
            "vierzig" to 40, "funfzig" to 50, "sechzig" to 60, "neunzig" to 90, "hundert" to 100,
            "funfzehn" to 15, "elf" to 11, "zwolf" to 12, "zehn" to 10, "neun" to 9, "acht" to 8,
            "sieben" to 7, "sechs" to 6, "funf" to 5, "vier" to 4, "drei" to 3, "zwei" to 2,
            "eins" to 1, "einer" to 1, "eine" to 1, "ein" to 1,
        ),
        halfHour = rx("halbe stunde|halben stunde"), quarter = rx("viertelstunde|viertel stunde"),
        nHalf = rx("(\\d+) ?einhalb stunden?"), oneHalf = rx("anderthalb|eineinhalb"),
        hour = "stunden?|std|h", minute = "minuten?|min",
        stop = listOf(rx("\\b(stopp|stop|stoppe|halt|anhalten|mach aus|ausschalten|pause|ruhe|beenden)\\b")),
        up = rx("\\b(lauter|erhohe|aufdrehen|mehr volumen)\\b"), down = rx("\\b(leiser|runter|verringere)\\b"),
        noLimit = rx("ohne (limit|timer|zeit)|unbegrenzt"), play = rx("regen|spiel|starte|abspielen|mach"),
        sounds = listOf(
            "veranda.*donner|donner.*veranda" to "porche_trueno",
            "echtes gewitter|aufgenommenes gewitter" to "tormenta_real",
            "gewitter|donner|sturm|blitz" to "tormenta",
            "vogel" to "pajaros",
            "veranda|terrasse|balkon" to "porche",
            "zelt|camping" to "carpa",
            "tropf" to "goteo",
            "fern|entfernt" to "lejana",
            "gegen das fenster" to "ventana_real",
            "fenster|scheibe|glas" to "ventana",
            "dach|blech" to "techo",
            "wald|dschungel|baume" to "bosque",
            "rosa rauschen|rosarauschen" to "rosa", "braunes rauschen|braunrauschen" to "marron", "weisses rauschen|weissrauschen" to "blanco",
            "ventilator" to "ventilador", "\\bmeer\\b|wellen|strand|ozean" to "mar", "wind" to "viento",
            "feuer|lagerfeuer|kamin" to "fogata", "grille" to "grillos",
            "stark|starkregen|platzregen|wolkenbruch" to "fuerte",
            "leicht" to "ligera",
            "ruhig|echt|aufgenommen|naturlich" to "lluvia_real",
            "sanft|niesel|leise regen" to "suave",
        ),
    )

    private val IT = Vocab(
        num = listOf(
            "quarantacinque" to 45, "venticinque" to 25, "venti" to 20, "trenta" to 30,
            "quaranta" to 40, "cinquanta" to 50, "sessanta" to 60, "novanta" to 90, "cento" to 100,
            "quindici" to 15, "undici" to 11, "dodici" to 12, "dieci" to 10, "nove" to 9, "otto" to 8,
            "sette" to 7, "sei" to 6, "cinque" to 5, "quattro" to 4, "tre" to 3, "due" to 2,
            "una" to 1, "uno" to 1, "un" to 1,
        ),
        halfHour = rx("mezz ora|mezzora|mezza ora"), quarter = rx("quarto d ora"),
        nHalf = rx("(\\d+) or[ae] e mezz[ao]"), oneHalf = rx("ora e mezz[ao]"),
        hour = "or[ae]|h", minute = "minuti?|min",
        stop = listOf(rx("\\b(ferma|fermati|stop|basta|spegni|silenzio|pausa|smetti)\\b")),
        up = rx("\\b(alza|piu forte|aumenta)\\b"), down = rx("\\b(abbassa|piu piano|diminuisci)\\b"),
        noLimit = rx("senza (limite|timer)"), play = rx("pioggia|metti|riproduci|avvia|suona"),
        sounds = listOf(
            "portico.*tuon|tuon.*portico|veranda.*tuon" to "porche_trueno",
            "temporale vero|temporale registrato" to "tormenta_real",
            "temporale|tuon|tempesta|fulmin" to "tormenta",
            "uccell" to "pajaros",
            "portico|veranda|terrazza|balcone" to "porche",
            "tenda|campeggio" to "carpa",
            "gocciol|goccia" to "goteo",
            "lontan|distante" to "lejana",
            "contro la finestra" to "ventana_real",
            "finestra|vetro" to "ventana",
            "tetto|lamiera" to "techo",
            "bosco|foresta|giungla|alberi" to "bosque",
            "rumore rosa" to "rosa", "rumore marrone" to "marron", "rumore bianco" to "blanco",
            "ventilatore" to "ventilador", "\\bmare\\b|onde|spiaggia|oceano" to "mar", "vento" to "viento",
            "fuoco|falo|camino" to "fogata", "grill" to "grillos",
            "forte|acquazzone|intensa|torrenziale" to "fuerte",
            "leggera" to "ligera",
            "tranquilla|vera|registrata|naturale" to "lluvia_real",
            "dolce|pioggerella|leggerina" to "suave",
        ),
    )

    private val FR = Vocab(
        num = listOf(
            "quarante cinq" to 45, "quarante-cinq" to 45, "vingt cinq" to 25, "vingt" to 20, "trente" to 30,
            "quarante" to 40, "cinquante" to 50, "soixante" to 60, "quatre vingt dix" to 90, "cent" to 100,
            "quinze" to 15, "onze" to 11, "douze" to 12, "dix" to 10, "neuf" to 9, "huit" to 8,
            "sept" to 7, "six" to 6, "cinq" to 5, "quatre" to 4, "trois" to 3, "deux" to 2,
            "une" to 1, "un" to 1,
        ),
        halfHour = rx("demi heure|demie heure"), quarter = rx("quart d heure"),
        nHalf = rx("(\\d+) heures? et demie?"), oneHalf = rx("heure et demie?"),
        hour = "heures?|h", minute = "minutes?|min",
        stop = listOf(rx("\\b(arrete|arreter|stop|stoppe|eteins|eteindre|silence|pause|coupe|assez)\\b")),
        up = rx("\\b(monte|plus fort|augmente)\\b"), down = rx("\\b(baisse|moins fort|diminue)\\b"),
        noLimit = rx("sans (limite|minuteur)"), play = rx("pluie|mets|joue|lance|demarre"),
        sounds = listOf(
            "porche.*tonnerre|tonnerre.*porche|veranda.*tonnerre" to "porche_trueno",
            "vrai orage|orage enregistre" to "tormenta_real",
            "orage|tonnerre|tempete|eclair" to "tormenta",
            "oiseau" to "pajaros",
            "porche|veranda|terrasse|balcon" to "porche",
            "tente|camping" to "carpa",
            "goutte a goutte|gouttiere|egoutt" to "goteo",
            "lointain|au loin" to "lejana",
            "contre la fenetre" to "ventana_real",
            "fenetre|vitre|carreau" to "ventana",
            "toit|tole" to "techo",
            "foret|bois|jungle|arbres" to "bosque",
            "bruit rose" to "rosa", "bruit marron|bruit brun" to "marron", "bruit blanc" to "blanco",
            "ventilateur" to "ventilador", "\\bmer\\b|vagues|plage|ocean" to "mar", "vent" to "viento",
            "feu|feu de camp|cheminee" to "fogata", "grillon" to "grillos",
            "forte|averse|intense|torrentielle|battante" to "fuerte",
            "legere" to "ligera",
            "calme|vraie|enregistree|naturelle" to "lluvia_real",
            "douce|bruine|crachin" to "suave",
        ),
    )

    private val PT = Vocab(
        num = listOf(
            "quarenta e cinco" to 45, "vinte e cinco" to 25, "vinte" to 20, "trinta" to 30,
            "quarenta" to 40, "cinquenta" to 50, "sessenta" to 60, "noventa" to 90, "cem" to 100,
            "quinze" to 15, "onze" to 11, "doze" to 12, "dez" to 10, "nove" to 9, "oito" to 8,
            "sete" to 7, "seis" to 6, "cinco" to 5, "quatro" to 4, "tres" to 3, "duas" to 2, "dois" to 2,
            "uma" to 1, "um" to 1,
        ),
        halfHour = rx("meia hora"), quarter = rx("quarto de hora"),
        nHalf = rx("(\\d+) horas? e meia"), oneHalf = rx("hora e meia"),
        hour = "horas?|h", minute = "minutos?|min",
        stop = listOf(
            rx("\\b(parar|pare|desliga|desligar|stop|silencio|pausa|chega)\\b"),
            rx("^\\s*para(\\s+(a|o|ja|tudo|chuva|isso|som)\\b.*)?\\s*$"),
        ),
        up = rx("\\b(aumenta|aumentar|mais alto|sobe)\\b"), down = rx("\\b(abaixa|abaixar|mais baixo|diminui)\\b"),
        noLimit = rx("sem (limite|temporizador|timer)"), play = rx("chuva|coloca|toca|tocar|comeca|inicia"),
        sounds = listOf(
            "varanda.*trov|trov.*varanda|alpendre.*trov" to "porche_trueno",
            "tempestade real|tempestade gravada" to "tormenta_real",
            "tempestade|trovao|trovoes|trovoada|raio" to "tormenta",
            "passaro|aves" to "pajaros",
            "varanda|alpendre|terraco|sacada" to "porche",
            "barraca|tenda|acampamento|camping" to "carpa",
            "gotejando|goteira|pingo" to "goteo",
            "distante|longe" to "lejana",
            "contra a janela" to "ventana_real",
            "janela|vidro" to "ventana",
            "telhado|zinco|lata" to "techo",
            "floresta|mata|selva|arvores" to "bosque",
            "ruido rosa" to "rosa", "ruido marrom" to "marron", "ruido branco" to "blanco",
            "ventilador" to "ventilador", "\\bmar\\b|ondas|praia|oceano" to "mar", "vento" to "viento",
            "fogueira|fogo|lareira" to "fogata", "grilo" to "grillos",
            "forte|temporal|intensa|torrencial|pe d agua" to "fuerte",
            "leve" to "ligera",
            "tranquila|real|gravada|natural" to "lluvia_real",
            "suave|garoa|chuvisco" to "suave",
        ),
    )

    private val VOCABS = mapOf("es" to ES, "en" to EN, "de" to DE, "it" to IT, "fr" to FR, "pt" to PT)

    fun norm(s: String): String =
        Normalizer.normalize(s.lowercase().replace("ß", "ss"), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            .replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim()

    fun minutes(text: String, lang: String = "es"): Int? = minutes(norm(text), VOCABS[lang] ?: ES)

    private fun minutes(text: String, v: Vocab): Int? {
        var t = text
        // "hora y media" se mira antes de cambiar las palabras por números ("an hour and a half" -> "1 hour and 1 half").
        val oneHalf = v.oneHalf.containsMatchIn(t)
        if (v.halfHour.containsMatchIn(t) && !oneHalf) return 30
        if (v.quarter.containsMatchIn(t)) return 15
        for ((k, n) in v.num) t = t.replace(Regex("\\b$k\\b"), n.toString())
        v.nHalf.find(t)?.let { m -> m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.let { return it.toInt() * 60 + 30 } }
        if (oneHalf) return 90
        Regex("(\\d+)\\s*(${v.hour})\\b").find(t)?.let { return it.groupValues[1].toInt() * 60 }
        Regex("(\\d+)\\s*(${v.minute})\\b").find(t)?.let { return it.groupValues[1].toInt() }
        Regex("\\b(\\d+)\\b").find(t)?.let { return it.groupValues[1].toInt() }
        if (Regex("\\b(${v.hour})\\b").containsMatchIn(t)) return 60
        return null
    }

    /** Interpreta la frase en el idioma [lang]; si no la entiende, prueba con los demás idiomas. */
    fun parse(raw: String, lang: String = java.util.Locale.getDefault().language): Command? {
        val t = norm(raw)
        val first = VOCABS[lang] ?: EN
        parse(t, first)?.let { return it }
        for (v in VOCABS.values) if (v !== first) parse(t, v)?.let { return it }
        return null
    }

    private fun parse(t: String, v: Vocab): Command? {
        if (v.stop.any { it.containsMatchIn(t) }) return Command(stop = true)
        if (v.up.containsMatchIn(t)) return Command(volumeDelta = .15f)
        if (v.down.containsMatchIn(t)) return Command(volumeDelta = -.15f)
        val sound = v.sounds.firstOrNull { Regex(it.first).containsMatchIn(t) }?.second
        val min = if (v.noLimit.containsMatchIn(t)) 0 else minutes(t, v)
        // Solo un número sin sonido ni palabra de "poner" no basta en otro idioma: podría ser cualquier cosa.
        if (sound == null && min == null && !v.play.containsMatchIn(t)) return null
        if (sound == null && !v.play.containsMatchIn(t) && !Regex("\\b(${v.hour}|${v.minute})\\b").containsMatchIn(t) &&
            !v.halfHour.containsMatchIn(t) && !v.quarter.containsMatchIn(t) && !v.oneHalf.containsMatchIn(t)) {
            // "30" a secas: se acepta igual (como antes) solo si no hay más palabras.
            if (!Regex("^\\d+$").matches(t)) return null
        }
        return Command(sound = sound, minutes = min?.coerceIn(0, Rain.MAX_MINUTES), play = true)
    }

    fun describe(c: Command): String = when {
        c.stop -> t(R.string.stopped)
        c.volumeDelta != 0f -> t(R.string.volume_pct, (Rain.volume * 100).toInt())
        else -> listOfNotNull(
            c.sound?.let { Rain.name(it) } ?: Rain.name(Rain.sound),
            c.minutes?.let { if (it == 0) t(R.string.no_limit) else Rain.fmtMin(it) },
        ).joinToString(" · ")
    }
}

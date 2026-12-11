package com.lluvia.nocturna

/**
 * Grabaciones de Wikimedia Commons con licencia Creative Commons que piden mencionar al autor.
 * Se recortaron, se igualó su volumen y se recomprimieron (ver Ajustes > Créditos).
 */
object Extra {
    private const val BY3 = "CC BY 3.0"
    private const val BYSA3 = "CC BY-SA 3.0"
    private const val BYSA4 = "CC BY-SA 4.0"

    val SOUNDS = listOf(
        Sound("gotera_real", R.string.snd_gotera_real, R.string.h_gotera_real, 0, "gotera_real",
            "“Regen met druipwater”, Beeld en Geluid, $BYSA3"),
        Sound("carpa_real", R.string.snd_carpa_real, R.string.h_rec_carpa, 1, "carpa_real",
            "“Regen in de tent”, luc de bruijn, $BY3"),
        Sound("tejas", R.string.snd_tejas, R.string.h_rec_tejas, 1, "tejas",
            "“Regen op een pannendak”, Beeld en Geluid, $BYSA3"),
        Sound("calle", R.string.snd_calle, R.string.h_rec_calle, 1, "calle",
            "“Het kletteren van regen op straat”, Beeld en Geluid, $BYSA3"),
        Sound("lamina_real", R.string.snd_lamina_real, R.string.h_rec_lamina, 1, "lamina_real",
            "“Lluvia en techo de lamina”, Doggo19292, $BYSA4"),
        Sound("tormenta_ciudad", R.string.snd_tormenta_ciudad, R.string.h_rec_tormenta_ciudad, 2, "tormenta_ciudad",
            "“Distant storm in the city (5)”, Matucha, $BY3"),
    )

    /** Grabaciones de dominio público / CC0 (no lo exigen, pero se agradece). */
    val PUBLIC: List<String> get() = listOf(
        "${t(R.string.snd_ligera)}: “Light Rain Distant Thunder July 5th 2016”, kvgarlic, CC0",
        t(R.string.credit_ezwa, listOf(R.string.snd_lluvia_real, R.string.snd_tormenta_real, R.string.snd_porche,
            R.string.snd_porche_trueno, R.string.snd_pajaros).joinToString(", ") { t(it) }),
        t(R.string.credit_public, t(R.string.snd_ventana_real), "Rain against the window", "cori"),
    )

    val SOURCE: String get() = t(R.string.credits_source)
}

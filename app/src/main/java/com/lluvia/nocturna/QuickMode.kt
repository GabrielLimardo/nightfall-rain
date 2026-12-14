package com.lluvia.nocturna

/**
 * Los dos botones rápidos (widget y pantalla principal): Siesta = lluvia 20 min y luego suena la alarma;
 * Dormir = lluvia 30 min y se apaga sola, sin alarma.
 */
enum class QuickMode(val minutes: Int, val alarm: Boolean, val code: String) {
    NAP(20, true, "nap"),
    SLEEP(30, false, "sleep");

    /** Hora (ms) en que termina la lluvia. */
    fun endAt(now: Long) = now + minutes * 60_000L

    /** Hora (ms) en que suena la alarma de despertar, o null si este modo no lleva alarma. */
    fun alarmAt(now: Long): Long? = if (alarm) endAt(now) else null

    val title get() = t(if (this == NAP) R.string.preset_nap else R.string.preset_sleep)
    val subtitle get() = t(if (alarm) R.string.preset_sub_alarm else R.string.preset_sub_plain, minutes)

    companion object {
        const val EXTRA = "preset"
        /** Modo en curso (lo pone el servicio al arrancar desde un botón y lo borra al apagarse); null si no hay. */
        @Volatile var active: QuickMode? = null
        /** Minutos que faltan, redondeando hacia arriba (queda "1 min" hasta el último segundo); nunca negativo. */
        fun minutesLeft(endAt: Long, now: Long): Int = ((maxOf(0L, endAt - now) + 59_999) / 60_000).toInt()

        fun from(code: String?) = values().firstOrNull { it.code == code }
    }
}

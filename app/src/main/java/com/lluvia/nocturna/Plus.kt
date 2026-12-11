package com.lluvia.nocturna

import android.content.Context

/**
 * Nightfall Plus: pago único que solo suma extras (nada de lo gratis se quita).
 * - Versión de Google Play (sabor "play"): se compra con Google Play Billing (ver Store en src/play).
 * - Versión libre (sabor "foss", APK de GitHub y F-Droid): no hay pagos y Plus viene incluido.
 * El estado se guarda solo en el teléfono.
 */
object Plus {
    const val PLUS = "plus"
    /** Propinas (consumibles): no desbloquean nada, son un agradecimiento. */
    val TIPS = listOf("tip_small", "tip_medium", "tip_large")

    const val REPO_URL = "https://github.com/GabrielLimardo/nightfall-rain"
    const val ISSUES_URL = "$REPO_URL/issues"
    const val PRIVACY_URL = "https://gabriellimardo.github.io/nightfall-rain/privacy.html"
    /** Página de donaciones (GitHub Sponsors, Ko-fi...). Vacío = no se muestra. Solo en la versión libre: Play no permite links de pago externos. */
    const val DONATE_URL = ""

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("lluvia", Context.MODE_PRIVATE)

    /**
     * Interruptor remoto sin internet: mientras el producto "plus" NO esté activo en Play Console, Plus es gratis
     * para todos. Cuando Gabriel lo activa, la app lo ve (la consulta la hace la app de Play Store) y empieza a cobrarse.
     * Quien ya tenía la app instalada antes de ese momento conserva Plus gratis [GRACE_DAYS] días más.
     * Si Play no responde (sin conexión, sin Play Store), no se cambia nada: se queda como estaba.
     */
    const val GRACE_DAYS = 30
    private const val DAY = 86_400_000L

    enum class State { PURCHASED, FREE_FOR_ALL, GRACE, LOCKED }

    fun state(ctx: Context, now: Long = System.currentTimeMillis()): State {
        val p = prefs(ctx)
        return when {
            !Store.HAS_BILLING -> State.FREE_FOR_ALL
            p.getBoolean("plus", false) -> State.PURCHASED
            p.getLong("paywallSince", 0L) == 0L -> State.FREE_FOR_ALL
            now < p.getLong("graceUntil", 0L) -> State.GRACE
            else -> State.LOCKED
        }
    }

    fun active(ctx: Context): Boolean = state(ctx) != State.LOCKED

    /** Hasta cuándo dura el período de gracia (0 = sin gracia). */
    fun graceUntil(ctx: Context): Long = prefs(ctx).getLong("graceUntil", 0L)

    fun set(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("plus", on).apply()

    /** Resultado de [decide]: desde cuándo se cobra Plus (0 = gratis para todos) y hasta cuándo dura la gracia. */
    data class Paywall(val since: Long, val graceUntil: Long)

    /**
     * [available]: Google Play respondió y el producto "plus" está activo en Play Console.
     * Gracia para quien instaló la app más de un día antes de ver el cobro por primera vez (instalaciones nuevas: sin gracia).
     */
    fun decide(available: Boolean, installedAt: Long, now: Long, current: Paywall): Paywall = when {
        !available -> Paywall(0L, 0L)
        current.since != 0L -> current
        else -> Paywall(now, if (now - installedAt > DAY) now + GRACE_DAYS * DAY else 0L)
    }

    /** Lo llama la tienda cuando Google Play contestó la consulta de productos. */
    fun onCatalog(ctx: Context, available: Boolean) {
        val p = prefs(ctx)
        val installed = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).firstInstallTime } catch (e: Exception) { 0L }
        val cur = Paywall(p.getLong("paywallSince", 0L), p.getLong("graceUntil", 0L))
        val next = decide(available, installed, System.currentTimeMillis(), cur)
        if (next != cur) p.edit().putLong("paywallSince", next.since).putLong("graceUntil", next.graceUntil).apply()
    }
}

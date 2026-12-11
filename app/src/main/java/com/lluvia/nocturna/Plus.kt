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

    fun active(ctx: Context): Boolean = !Store.HAS_BILLING || prefs(ctx).getBoolean("plus", false)

    fun set(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("plus", on).apply()
}

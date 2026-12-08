package com.lluvia.nocturna

import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * Idioma de la app. Los textos viven en res/values-xx/strings.xml (inglés por defecto).
 * - Android 13+: el idioma elegido en la app se guarda en el sistema (LocaleManager), igual que en Ajustes > Idiomas de la app.
 * - Android 8 a 12: se guarda en las preferencias y se aplica a mano a cada pantalla y a los textos de los servicios.
 */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        app = this
        applyLegacy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        legacyRes = null
    }

    companion object {
        lateinit var app: App
        /** "" = el idioma del teléfono. */
        val LANGS = listOf("", "en", "es", "de", "it", "fr", "pt")
        /** Nombre de cada idioma en su propio idioma. */
        val LANG_NAMES = mapOf("en" to "English", "es" to "Español", "de" to "Deutsch", "it" to "Italiano", "fr" to "Français", "pt" to "Português")
        private var legacyRes: Resources? = null

        /** Recursos en el idioma de la app (también desde servicios, widgets y receptores). */
        val res: Resources get() {
            if (Build.VERSION.SDK_INT >= 33 || legacyLang().isEmpty()) return app.resources
            return legacyRes ?: wrap(app).resources.also { legacyRes = it }
        }

        /** Idioma elegido en la app ("" = el del teléfono). */
        fun lang(): String =
            if (Build.VERSION.SDK_INT >= 33) app.getSystemService(LocaleManager::class.java).applicationLocales.let {
                if (it.isEmpty) "" else it[0].language
            } else legacyLang()

        /** Idioma con el que se ven los textos ahora mismo (para el reconocimiento de voz). */
        fun locale(): Locale = res.configuration.locales[0]

        fun setLang(code: String) {
            if (Build.VERSION.SDK_INT >= 33) {
                app.getSystemService(LocaleManager::class.java).applicationLocales =
                    if (code.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(code)
            } else {
                prefs().edit().putString("lang", code).apply()
                legacyRes = null
                applyLegacy()
            }
        }

        /** Para Activity.attachBaseContext en Android 8 a 12. */
        fun wrap(base: Context): Context {
            if (Build.VERSION.SDK_INT >= 33) return base
            val code = legacyLang()
            if (code.isEmpty()) return base
            val conf = Configuration(base.resources.configuration)
            conf.setLocales(LocaleList(Locale.forLanguageTag(code)))
            return base.createConfigurationContext(conf)
        }

        private fun applyLegacy() {
            if (Build.VERSION.SDK_INT >= 33) return
            val code = legacyLang()
            if (code.isNotEmpty()) Locale.setDefault(Locale.forLanguageTag(code))
        }

        private fun prefs() = app.getSharedPreferences("lluvia", Context.MODE_PRIVATE)
        private fun legacyLang() = if (::app.isInitialized) prefs().getString("lang", "")!! else ""
    }
}

/** Texto traducido. */
fun t(id: Int, vararg args: Any): String = if (args.isEmpty()) App.res.getString(id) else App.res.getString(id, *args)

/** Texto traducido con plural; [n] elige la forma y también es el primer argumento. */
fun tp(id: Int, n: Int, vararg more: Any): String = App.res.getQuantityString(id, n, n, *more)

/** Número con un decimal según el idioma (5.5 en inglés, 5,5 en español). */
fun dec1(x: Double): String = String.format(App.locale(), "%.1f", x)

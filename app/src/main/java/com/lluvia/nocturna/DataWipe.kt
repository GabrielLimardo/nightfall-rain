package com.lluvia.nocturna

import android.content.Context
import java.io.File

/**
 * "Borrar todos mis datos": deja la app como recién instalada en este teléfono.
 * Se conserva solo el estado de Plus/compra (clave "plus" y relacionadas) para no romper compras ni la gracia.
 */
object DataWipe {
    /** Estado de compra que no se borra. */
    val KEEP = setOf("plus", "paywallSince", "graceUntil")

    /** Entradas de las preferencias que sobreviven al borrado. */
    fun kept(all: Map<String, *>): Map<String, Any> =
        all.filterKeys { it in KEEP }.mapNotNull { (k, v) -> v?.let { k to it } }.toMap()

    /** Borra archivos y preferencias. No toca alarmas ni sonido: eso lo hace quien llama. */
    fun wipe(ctx: Context) {
        val sp = ctx.getSharedPreferences("lluvia", Context.MODE_PRIVATE)
        val keep = kept(sp.all)
        val e = sp.edit().clear()
        for ((k, v) in keep) when (v) {
            is Boolean -> e.putBoolean(k, v); is Int -> e.putInt(k, v); is Long -> e.putLong(k, v)
            is Float -> e.putFloat(k, v); is String -> e.putString(k, v)
            is Set<*> -> e.putStringSet(k, v.map { it.toString() }.toSet())
        }
        e.commit()
        for (name in Backup.FILES) File(ctx.filesDir, name).delete()
    }
}

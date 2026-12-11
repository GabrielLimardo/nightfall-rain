package com.lluvia.nocturna

import android.app.Activity
import android.content.Context

/** Versión libre (APK de GitHub / F-Droid): sin Google Play Billing; Plus viene incluido. */
object Store {
    const val HAS_BILLING = false
    /** Se llama cuando cambia algo (precios, compras). */
    var listener: (() -> Unit)? = null
    /** Se llama al terminar una compra, con el id del producto. */
    var onPurchased: ((String) -> Unit)? = null

    fun init(ctx: Context) {}
    fun ready(): Boolean = false
    fun price(id: String): String? = null
    fun buy(activity: Activity, id: String): Boolean = false
}

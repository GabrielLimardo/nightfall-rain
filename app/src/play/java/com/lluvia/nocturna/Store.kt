package com.lluvia.nocturna

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams

/**
 * Versión de Google Play: Plus (pago único, no consumible) y propinas (consumibles) con Google Play Billing.
 * La app no tiene permiso de internet: habla con la app de Play Store, que guarda las compras y funciona sin conexión.
 * La app no recibe datos de pago: solo sabe si Plus está comprado.
 */
object Store {
    const val HAS_BILLING = true
    var listener: (() -> Unit)? = null
    var onPurchased: ((String) -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private var client: BillingClient? = null
    private val details = HashMap<String, ProductDetails>()
    @Volatile private var connected = false

    fun init(ctx: Context) {
        if (client != null) { if (connected) { refresh(ctx.applicationContext); queryProducts(ctx.applicationContext) }; return }
        val app = ctx.applicationContext
        val c = BillingClient.newBuilder(app)
            .setListener { result, purchases ->
                if (result.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) handle(app, purchases)
            }
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .build()
        client = c
        c.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                connected = result.responseCode == BillingClient.BillingResponseCode.OK
                if (connected) { refresh(app); queryProducts(app) }
                notifyChanged()
            }
            override fun onBillingServiceDisconnected() { connected = false; notifyChanged() }
        })
    }

    fun ready(): Boolean = connected && details.isNotEmpty()

    fun price(id: String): String? = details[id]?.oneTimePurchaseOfferDetailsList?.firstOrNull()?.formattedPrice

    /** Abre la compra de Google Play. false si todavía no se pudo leer el producto. */
    fun buy(activity: Activity, id: String): Boolean {
        val c = client ?: return false
        val pd = details[id] ?: return false
        val offer = pd.oneTimePurchaseOfferDetailsList?.firstOrNull()
        val params = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(pd)
            .apply { offer?.offerToken?.let { setOfferToken(it) } }.build()
        val r = c.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(params)).build())
        return r.responseCode == BillingClient.BillingResponseCode.OK
    }

    /** Lee las compras que guarda Play Store (sirve sin conexión) y actualiza Plus. */
    private fun refresh(ctx: Context) {
        val c = client ?: return
        c.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()) { r, list ->
            if (r.responseCode != BillingClient.BillingResponseCode.OK) return@queryPurchasesAsync
            Plus.set(ctx, list.any { Plus.PLUS in it.products && it.purchaseState == Purchase.PurchaseState.PURCHASED })
            handle(ctx, list, silent = true)
            notifyChanged()
        }
    }

    private fun queryProducts(ctx: Context) {
        val c = client ?: return
        val products = (listOf(Plus.PLUS) + Plus.TIPS).map {
            QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(BillingClient.ProductType.INAPP).build()
        }
        c.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(products).build()) { r, res ->
            if (r.responseCode == BillingClient.BillingResponseCode.OK) {
                synchronized(details) { details.clear(); res.productDetailsList.forEach { details[it.productId] = it } }
                // Interruptor remoto: el producto "plus" activo en Play Console = se empieza a cobrar Plus.
                Plus.onCatalog(ctx, details.containsKey(Plus.PLUS))
            }
            notifyChanged()
        }
    }

    /** Plus se reconoce (si no, Google lo reembolsa a los 3 días); las propinas se consumen para poder repetirlas. */
    private fun handle(ctx: Context, purchases: List<Purchase>, silent: Boolean = false) {
        val c = client ?: return
        for (p in purchases) {
            if (p.purchaseState != Purchase.PurchaseState.PURCHASED) continue
            if (Plus.PLUS in p.products) {
                Plus.set(ctx, true)
                if (!p.isAcknowledged) c.acknowledgePurchase(
                    AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) { }
                if (!silent) main.post { onPurchased?.invoke(Plus.PLUS) }
            } else if (p.products.any { it in Plus.TIPS }) {
                c.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) { r, _ ->
                    if (r.responseCode == BillingClient.BillingResponseCode.OK) main.post { onPurchased?.invoke(p.products.first()) }
                }
            }
        }
        notifyChanged()
    }

    private fun notifyChanged() { main.post { listener?.invoke() } }
}

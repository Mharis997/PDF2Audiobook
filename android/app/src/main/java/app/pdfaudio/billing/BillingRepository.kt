package app.pdfaudio.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

const val PRO_PRODUCT_ID = "pro_monthly"

data class PurchaseInfo(val token: String, val products: List<String>, val purchased: Boolean, val acknowledged: Boolean)

/** Pro only after the server verifies the token; acknowledge only then (Play refunds unacknowledged purchases after 3 days). */
suspend fun handlePurchases(
    purchases: List<PurchaseInfo>,
    verify: suspend (String) -> Boolean,
    acknowledge: suspend (String) -> Unit,
): Boolean {
    var pro = false
    for (p in purchases) {
        if (!p.purchased || PRO_PRODUCT_ID !in p.products) continue
        val ok = try {
            verify(p.token)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        if (!ok) continue
        if (!p.acknowledged) acknowledge(p.token)
        pro = true
    }
    return pro
}

class BillingRepository(context: Context, private val verify: suspend (String) -> Boolean) : PurchasesUpdatedListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _isPro = MutableStateFlow(false)
    val isPro: StateFlow<Boolean> = _isPro

    private val client = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    private suspend fun ready(): Boolean = client.isReady || suspendCancellableCoroutine { cont ->
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (cont.isActive) cont.resume(result.responseCode == BillingResponseCode.OK)
            }
            override fun onBillingServiceDisconnected() {}
        })
    }

    fun launchPurchase(activity: Activity) = scope.launch {
        if (!ready()) return@launch
        val product = QueryProductDetailsParams.Product.newBuilder().setProductId(PRO_PRODUCT_ID).setProductType(ProductType.SUBS).build()
        val details = client.queryProductDetails(QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build())
            .productDetailsList?.firstOrNull() ?: return@launch
        val offer = details.subscriptionOfferDetails?.firstOrNull()?.offerToken ?: return@launch
        val params = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).setOfferToken(offer).build()
        client.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(params)).build())
    }

    /** Re-checks existing subscriptions (app start, "Restore purchase"). */
    suspend fun restore() {
        if (!ready()) return
        val result = client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(ProductType.SUBS).build())
        _isPro.value = handle(result.purchasesList)
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        if (result.responseCode != BillingResponseCode.OK || purchases == null) return
        scope.launch { _isPro.value = handle(purchases) || _isPro.value }
    }

    private suspend fun handle(list: List<Purchase>) = handlePurchases(
        list.map { PurchaseInfo(it.purchaseToken, it.products, it.purchaseState == Purchase.PurchaseState.PURCHASED, it.isAcknowledged) },
        verify,
    ) { token -> client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(token).build()) }
}

package io.shortway.billingclientexperiments.billing

import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manager for the official Play Billing Library 8.0.0.
 * Handles all standard billing operations except purchase history.
 */
class BillingManager(
    private val context: Context,
    private val purchasesUpdatedListener: (billingResult: BillingResult, purchases: List<Purchase>?) -> Unit
) {
    private var billingClient: BillingClient? = null
    
    private val _connectionState = MutableStateFlow(BillingConnectionState.DISCONNECTED)
    val connectionState: StateFlow<BillingConnectionState> = _connectionState.asStateFlow()
    
    private val _purchases = MutableStateFlow<List<Purchase>>(emptyList())
    val purchases: StateFlow<List<Purchase>> = _purchases.asStateFlow()

    companion object {
        private const val TAG = "BillingManager"
    }

    enum class BillingConnectionState {
        DISCONNECTED,
        CONNECTING,
        CONNECTED,
        ERROR
    }

    /**
     * Initialize and connect to the billing client.
     */
    fun startConnection() {
        if (billingClient?.isReady == true) {
            Log.d(TAG, "Billing client already connected")
            _connectionState.value = BillingConnectionState.CONNECTED
            return
        }

        _connectionState.value = BillingConnectionState.CONNECTING
        Log.d(TAG, "Initializing billing client...")

        billingClient = BillingClient.newBuilder(context)
            .setListener { billingResult, purchases ->
                Log.d(TAG, "Purchase updated: ${billingResult.responseCode}")
                purchasesUpdatedListener(billingResult, purchases)
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
                    _purchases.value = purchases
                }
            }
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts()
                    .build()
            )
            .build()

        billingClient?.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    Log.d(TAG, "Billing client connected successfully")
                    _connectionState.value = BillingConnectionState.CONNECTED
                } else {
                    Log.e(TAG, "Billing setup failed: ${billingResult.debugMessage}")
                    _connectionState.value = BillingConnectionState.ERROR
                }
            }

            override fun onBillingServiceDisconnected() {
                Log.w(TAG, "Billing service disconnected")
                _connectionState.value = BillingConnectionState.DISCONNECTED
            }
        })
    }

    /**
     * Query current active purchases for one-time products.
     */
    suspend fun queryInAppPurchases(): List<Purchase> {
        if (billingClient?.isReady != true) {
            Log.e(TAG, "Cannot query purchases - billing client not ready")
            return emptyList()
        }

        return try {
            val params = QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.INAPP)
                .build()

            val result = billingClient!!.queryPurchasesAsync(params)
            
            if (result.billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                Log.d(TAG, "Query purchases successful: ${result.purchasesList.size} purchases")
                _purchases.value = result.purchasesList
                result.purchasesList
            } else {
                Log.e(TAG, "Query purchases failed: ${result.billingResult.debugMessage}")
                emptyList()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error querying purchases", e)
            emptyList()
        }
    }

    /**
     * Query current active subscriptions.
     */
    suspend fun querySubscriptions(): List<Purchase> {
        if (billingClient?.isReady != true) {
            Log.e(TAG, "Cannot query subscriptions - billing client not ready")
            return emptyList()
        }

        return try {
            val params = QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.SUBS)
                .build()

            val result = billingClient!!.queryPurchasesAsync(params)
            
            if (result.billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                Log.d(TAG, "Query subscriptions successful: ${result.purchasesList.size} subscriptions")
                result.purchasesList
            } else {
                Log.e(TAG, "Query subscriptions failed: ${result.billingResult.debugMessage}")
                emptyList()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error querying subscriptions", e)
            emptyList()
        }
    }

    /**
     * Query product details for the specified product IDs.
     */
    suspend fun queryProductDetails(productIds: List<String>): List<ProductDetails> {
        if (billingClient?.isReady != true) {
            Log.e(TAG, "Cannot query product details - billing client not ready")
            return emptyList()
        }

        return try {
            val products = productIds.map { productId ->
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(productId)
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build()
            }

            val params = QueryProductDetailsParams.newBuilder()
                .setProductList(products)
                .build()

            val result = billingClient!!.queryProductDetails(params)
            
            if (result.billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                Log.d(TAG, "Query product details successful: ${result.productDetailsList?.size ?: 0} products")
                result.productDetailsList ?: emptyList()
            } else {
                Log.e(TAG, "Query product details failed: ${result.billingResult.debugMessage}")
                emptyList()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error querying product details", e)
            emptyList()
        }
    }

    /**
     * Launch the purchase flow for a product.
     */
    fun launchBillingFlow(activity: Activity, productDetails: ProductDetails): BillingResult {
        if (billingClient?.isReady != true) {
            Log.e(TAG, "Cannot launch billing flow - billing client not ready")
            return BillingResult.newBuilder()
                .setResponseCode(BillingClient.BillingResponseCode.SERVICE_DISCONNECTED)
                .build()
        }

        val productDetailsParamsList = listOf(
            BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(productDetails)
                .build()
        )

        val billingFlowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(productDetailsParamsList)
            .build()

        return billingClient!!.launchBillingFlow(activity, billingFlowParams)
    }

    /**
     * Acknowledge a purchase.
     */
    suspend fun acknowledgePurchase(purchase: Purchase): BillingResult {
        if (billingClient?.isReady != true) {
            Log.e(TAG, "Cannot acknowledge purchase - billing client not ready")
            return BillingResult.newBuilder()
                .setResponseCode(BillingClient.BillingResponseCode.SERVICE_DISCONNECTED)
                .build()
        }

        if (purchase.isAcknowledged) {
            Log.d(TAG, "Purchase already acknowledged")
            return BillingResult.newBuilder()
                .setResponseCode(BillingClient.BillingResponseCode.OK)
                .build()
        }

        return try {
            val params = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()

            val result = billingClient!!.acknowledgePurchase(params)
            
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                Log.d(TAG, "Purchase acknowledged successfully")
            } else {
                Log.e(TAG, "Failed to acknowledge purchase: ${result.debugMessage}")
            }
            
            result
        } catch (e: Exception) {
            Log.e(TAG, "Error acknowledging purchase", e)
            BillingResult.newBuilder()
                .setResponseCode(BillingClient.BillingResponseCode.ERROR)
                .build()
        }
    }

    /**
     * Consume a purchase (for consumable products).
     */
    suspend fun consumePurchase(purchase: Purchase): BillingResult {
        if (billingClient?.isReady != true) {
            Log.e(TAG, "Cannot consume purchase - billing client not ready")
            return BillingResult.newBuilder()
                .setResponseCode(BillingClient.BillingResponseCode.SERVICE_DISCONNECTED)
                .build()
        }

        return try {
            val params = ConsumeParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()

            val result = billingClient!!.consumePurchase(params)
            
            if (result.billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                Log.d(TAG, "Purchase consumed successfully")
            } else {
                Log.e(TAG, "Failed to consume purchase: ${result.billingResult.debugMessage}")
            }
            
            result.billingResult
        } catch (e: Exception) {
            Log.e(TAG, "Error consuming purchase", e)
            BillingResult.newBuilder()
                .setResponseCode(BillingClient.BillingResponseCode.ERROR)
                .build()
        }
    }

    /**
     * Check if the billing client is ready.
     */
    fun isReady(): Boolean = billingClient?.isReady == true

    /**
     * End the connection to the billing service.
     */
    fun endConnection() {
        billingClient?.endConnection()
        _connectionState.value = BillingConnectionState.DISCONNECTED
        Log.d(TAG, "Billing client connection ended")
    }
}


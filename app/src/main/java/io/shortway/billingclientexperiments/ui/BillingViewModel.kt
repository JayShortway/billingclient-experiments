package io.shortway.billingclientexperiments.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.Purchase
import io.shortway.billingclientexperiments.billing.BillingManager
import io.shortway.billingclientexperiments.billing.PurchaseHistoryManager
import io.shortway.billingclientexperiments.billing.PurchaseHistoryRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * ViewModel that integrates both the Play Billing Library 8.0.0 (via BillingManager)
 * and the manual AIDL purchase history functionality (via PurchaseHistoryManager).
 */
class BillingViewModel(application: Application) : AndroidViewModel(application) {
    
    private val billingManager: BillingManager
    private val purchaseHistoryManager: PurchaseHistoryManager
    
    // State for current purchases (from Play Billing Library 8.0.0)
    private val _currentPurchases = MutableStateFlow<List<Purchase>>(emptyList())
    val currentPurchases: StateFlow<List<Purchase>> = _currentPurchases.asStateFlow()
    
    // State for purchase history (from AIDL)
    private val _purchaseHistory = MutableStateFlow<List<PurchaseHistoryRecord>>(emptyList())
    val purchaseHistory: StateFlow<List<PurchaseHistoryRecord>> = _purchaseHistory.asStateFlow()
    
    // Connection state
    private val _billingLibraryConnected = MutableStateFlow(false)
    val billingLibraryConnected: StateFlow<Boolean> = _billingLibraryConnected.asStateFlow()
    
    private val _purchaseHistoryConnected = MutableStateFlow(false)
    val purchaseHistoryConnected: StateFlow<Boolean> = _purchaseHistoryConnected.asStateFlow()
    
    // Loading states
    private val _isLoadingPurchases = MutableStateFlow(false)
    val isLoadingPurchases: StateFlow<Boolean> = _isLoadingPurchases.asStateFlow()
    
    private val _isLoadingHistory = MutableStateFlow(false)
    val isLoadingHistory: StateFlow<Boolean> = _isLoadingHistory.asStateFlow()
    
    // Error states
    private val _purchasesError = MutableStateFlow<String?>(null)
    val purchasesError: StateFlow<String?> = _purchasesError.asStateFlow()
    
    private val _historyError = MutableStateFlow<String?>(null)
    val historyError: StateFlow<String?> = _historyError.asStateFlow()
    
    // Status message
    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    companion object {
        private const val TAG = "BillingViewModel"
    }

    init {
        // Initialize BillingManager with purchase update listener
        billingManager = BillingManager(
            context = application.applicationContext,
            purchasesUpdatedListener = { billingResult, purchases ->
                handlePurchaseUpdates(billingResult, purchases)
            }
        )
        
        // Initialize PurchaseHistoryManager
        purchaseHistoryManager = PurchaseHistoryManager(application.applicationContext)
        
        // Observe connection state from BillingManager
        viewModelScope.launch {
            billingManager.connectionState.collect { state ->
                _billingLibraryConnected.value = state == BillingManager.BillingConnectionState.CONNECTED
                if (state == BillingManager.BillingConnectionState.CONNECTED) {
                    _statusMessage.value = "Play Billing Library connected"
                    // Automatically query purchases when connected
                    refreshCurrentPurchases()
                }
            }
        }
        
        // Start connection automatically
        connectToBillingServices()
    }

    /**
     * Connect to both billing services.
     */
    fun connectToBillingServices() {
        viewModelScope.launch {
            try {
                // Connect to Play Billing Library 8.0.0
                billingManager.startConnection()
                
                // Connect to AIDL service for purchase history
                val historyConnected = purchaseHistoryManager.connect()
                _purchaseHistoryConnected.value = historyConnected
                
                if (historyConnected) {
                    _statusMessage.value = "Both services connected"
                } else {
                    _statusMessage.value = "Play Billing connected, purchase history unavailable"
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error connecting to billing services", e)
                _statusMessage.value = "Connection error: ${e.message}"
            }
        }
    }

    /**
     * Refresh current purchases using Play Billing Library 8.0.0.
     */
    fun refreshCurrentPurchases() {
        viewModelScope.launch {
            _isLoadingPurchases.value = true
            _purchasesError.value = null
            
            try {
                val inAppPurchases = billingManager.queryInAppPurchases()
                val subscriptions = billingManager.querySubscriptions()
                
                val allPurchases = inAppPurchases + subscriptions
                _currentPurchases.value = allPurchases
                
                _statusMessage.value = "Found ${allPurchases.size} active purchase(s)"
                Log.d(TAG, "Refreshed current purchases: ${allPurchases.size} items")
            } catch (e: Exception) {
                Log.e(TAG, "Error refreshing purchases", e)
                _purchasesError.value = "Error loading purchases: ${e.message}"
            } finally {
                _isLoadingPurchases.value = false
            }
        }
    }

    /**
     * Refresh purchase history using manual AIDL.
     */
    fun refreshPurchaseHistory() {
        viewModelScope.launch {
            _isLoadingHistory.value = true
            _historyError.value = null
            
            try {
                if (!_purchaseHistoryConnected.value) {
                    val connected = purchaseHistoryManager.connect()
                    _purchaseHistoryConnected.value = connected
                    
                    if (!connected) {
                        _historyError.value = "Could not connect to purchase history service"
                        _isLoadingHistory.value = false
                        return@launch
                    }
                }
                
                // Query both in-app and subscription history
                val inAppHistory = purchaseHistoryManager.queryAllPurchaseHistory("inapp")
                val subsHistory = purchaseHistoryManager.queryAllPurchaseHistory("subs")
                
                val allHistory = (inAppHistory + subsHistory).sortedByDescending { 
                    it.purchaseData.purchaseTime 
                }
                
                _purchaseHistory.value = allHistory
                _statusMessage.value = "Found ${allHistory.size} purchase history record(s)"
                Log.d(TAG, "Refreshed purchase history: ${allHistory.size} items")
            } catch (e: Exception) {
                Log.e(TAG, "Error refreshing purchase history", e)
                _historyError.value = "Error loading purchase history: ${e.message}"
            } finally {
                _isLoadingHistory.value = false
            }
        }
    }

    /**
     * Handle purchase updates from the billing client.
     */
    private fun handlePurchaseUpdates(billingResult: BillingResult, purchases: List<Purchase>?) {
        viewModelScope.launch {
            if (billingResult.responseCode == com.android.billingclient.api.BillingClient.BillingResponseCode.OK && purchases != null) {
                Log.d(TAG, "Purchase update received: ${purchases.size} purchases")
                _statusMessage.value = "Purchase successful"
                
                // Process each purchase
                purchases.forEach { purchase ->
                    if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
                        if (!purchase.isAcknowledged) {
                            // Acknowledge the purchase
                            billingManager.acknowledgePurchase(purchase)
                        }
                    }
                }
                
                // Refresh the current purchases list
                refreshCurrentPurchases()
            } else {
                Log.w(TAG, "Purchase update with error: ${billingResult.debugMessage}")
                when (billingResult.responseCode) {
                    com.android.billingclient.api.BillingClient.BillingResponseCode.USER_CANCELED -> {
                        _statusMessage.value = "Purchase canceled"
                    }
                    else -> {
                        _statusMessage.value = "Purchase error: ${billingResult.debugMessage}"
                    }
                }
            }
        }
    }

    /**
     * Clear status message.
     */
    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    /**
     * Purchase a product by ID.
     */
    fun purchaseProduct(activity: android.app.Activity, productId: String) {
        viewModelScope.launch {
            try {
                _statusMessage.value = "Querying product details for $productId..."
                
                // Query product details first
                val productDetails = billingManager.queryProductDetails(listOf(productId))
                
                if (productDetails.isEmpty()) {
                    _statusMessage.value = "Product '$productId' not found"
                    Log.e(TAG, "Product details not found for: $productId")
                    return@launch
                }
                
                // Launch billing flow
                val result = billingManager.launchBillingFlow(activity, productDetails[0])
                
                if (result.responseCode == com.android.billingclient.api.BillingClient.BillingResponseCode.OK) {
                    _statusMessage.value = "Purchase flow launched for $productId"
                } else {
                    _statusMessage.value = "Failed to launch purchase: ${result.debugMessage}"
                    Log.e(TAG, "Failed to launch billing flow: ${result.debugMessage}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error purchasing product", e)
                _statusMessage.value = "Error: ${e.message}"
            }
        }
    }

    /**
     * Consume a purchase and refresh both lists.
     */
    fun consumePurchase(purchase: Purchase) {
        viewModelScope.launch {
            try {
                _statusMessage.value = "Consuming purchase..."
                
                val result = billingManager.consumePurchase(purchase)
                
                if (result.responseCode == com.android.billingclient.api.BillingClient.BillingResponseCode.OK) {
                    _statusMessage.value = "Purchase consumed successfully"
                    Log.d(TAG, "Purchase consumed: ${purchase.products.joinToString()}")
                    
                    // Refresh both current purchases and purchase history
                    refreshCurrentPurchases()
                    refreshPurchaseHistory()
                } else {
                    _statusMessage.value = "Failed to consume: ${result.debugMessage}"
                    Log.e(TAG, "Failed to consume purchase: ${result.debugMessage}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error consuming purchase", e)
                _statusMessage.value = "Error consuming: ${e.message}"
            }
        }
    }

    /**
     * Disconnect from billing services when ViewModel is cleared.
     */
    override fun onCleared() {
        super.onCleared()
        billingManager.endConnection()
        purchaseHistoryManager.disconnect()
        Log.d(TAG, "Billing services disconnected")
    }
}


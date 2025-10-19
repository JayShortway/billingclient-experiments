package io.shortway.billingclientexperiments.billing

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import com.android.vending.billing.IInAppBillingService
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Manager for querying purchase history using DIRECT IBinder.transact() calls.
 * This BACKUP implementation bypasses AIDL-generated stubs to avoid validation errors.
 * 
 * This provides access to the deprecated getPurchaseHistory() method that was
 * removed from Play Billing Library 8.0.0 but is still supported by Google Play.
 */
class PurchaseHistoryManagerDirect(private val context: Context) {
    private var billingService: IInAppBillingService? = null
    private var serviceConnected = false
    private var serviceConnection: ServiceConnection? = null

    companion object {
        private const val TAG = "PurchaseHistoryMgrDirect"
        private const val TRANSACTION_CODE_GET_PURCHASE_HISTORY = 11 // Method ID from decompiled code
        private const val INTERFACE_DESCRIPTOR = "com.android.vending.billing.IInAppBillingService"
    }
    
    /**
     * Manually call getPurchaseHistory using IBinder.transact to bypass AIDL validation.
     * This avoids the BadParcelableException caused by extra bytes in the response.
     */
    private fun callGetPurchaseHistoryDirect(
        apiVersion: Int,
        packageName: String,
        type: String,
        continuationToken: String?,
        extraParams: Bundle
    ): Bundle? {
        val binder = billingService?.asBinder() ?: return null
        
        val data = android.os.Parcel.obtain()
        val reply = android.os.Parcel.obtain()
        
        return try {
            // Write interface descriptor
            data.writeInterfaceToken(INTERFACE_DESCRIPTOR)
            
            // Write parameters in order
            data.writeInt(apiVersion)
            data.writeString(packageName)
            data.writeString(type)
            data.writeString(continuationToken)
            
            // Write Bundle (with type marker for Parcelable)
            data.writeInt(1) // Non-null marker
            extraParams.writeToParcel(data, 0)
            
            // Perform transaction
            val success = binder.transact(TRANSACTION_CODE_GET_PURCHASE_HISTORY, data, reply, 0)
            
            if (!success) {
                Log.e(TAG, "transact() returned false")
                return null
            }
            
            // Read the reply following AIDL protocol:
            // 1. First comes the exception status (standard AIDL protocol)
            //    We manually check for exception without calling readException() 
            //    to avoid the final validation that causes BadParcelableException
            val exceptionCode = reply.readInt()
            if (exceptionCode != 0) {
                // There's an exception, try to read it
                Log.e(TAG, "Remote exception code: $exceptionCode")
                reply.readException()  // This will throw the actual exception
                return null
            }
            
            // 2. Read the Bundle return value
            //    AIDL writes Parcelables with a non-null marker first
            val hasBundle = reply.readInt()  // Non-null marker (1 = has bundle, 0 = null)
            val responseBundle = if (hasBundle != 0) {
                // Use Bundle.CREATOR to read the Bundle from Parcel
                Bundle.CREATOR.createFromParcel(reply)
            } else {
                Log.e(TAG, "Received null Bundle response")
                null
            }
            
            // IMPORTANT: We intentionally don't validate if all data is consumed
            // because Google Play writes extra metadata (12 bytes) that we don't need
            val remaining = reply.dataAvail()
            if (remaining > 0) {
                Log.d(TAG, "Ignoring $remaining unconsumed bytes in reply (expected behavior)")
            }
            
            responseBundle
        } catch (e: Exception) {
            Log.e(TAG, "Error in direct transact call", e)
            null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    /**
     * Connect to the Google Play billing service.
     * This is a suspending function that waits for the connection to be established.
     *
     * @return true if connection was successful, false otherwise
     */
    suspend fun connect(): Boolean = suspendCancellableCoroutine { continuation ->
        if (serviceConnected) {
            continuation.resume(true)
            return@suspendCancellableCoroutine
        }

        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                Log.d(TAG, "Billing service connected")
                billingService = IInAppBillingService.Stub.asInterface(service)
                serviceConnected = true
                serviceConnection = this
                continuation.resume(true)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                Log.d(TAG, "Billing service disconnected")
                billingService = null
                serviceConnected = false
            }
        }

        try {
            val serviceIntent = Intent(BillingConstants.BILLING_SERVICE_ACTION).apply {
                setPackage(BillingConstants.VENDING_PACKAGE)
            }

            val bound = context.bindService(
                serviceIntent,
                connection,
                Context.BIND_AUTO_CREATE
            )

            if (!bound) {
                Log.e(TAG, "Failed to bind to billing service")
                continuation.resumeWithException(
                    Exception("Failed to bind to Google Play billing service")
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error binding to service", e)
            continuation.resumeWithException(e)
        }

        continuation.invokeOnCancellation {
            disconnect()
        }
    }

    /**
     * Query purchase history for the specified product type.
     *
     * @param type Product type ("inapp" or "subs")
     * @param continuationToken Token for pagination (null for first request)
     * @return PurchaseHistoryResult containing the response
     */
    fun queryPurchaseHistory(
        type: String = BillingConstants.ITEM_TYPE_INAPP,
        continuationToken: String? = null
    ): PurchaseHistoryResult {
        if (!serviceConnected || billingService == null) {
            return PurchaseHistoryResult(
                responseCode = BillingConstants.BILLING_RESPONSE_RESULT_SERVICE_UNAVAILABLE,
                records = emptyList(),
                continuationToken = null
            )
        }

        return try {
            // Create empty bundle for extra params
            val extraParams = Bundle()
            
            Log.d(TAG, "Calling getPurchaseHistory with API version ${BillingConstants.BILLING_API_VERSION}, type=$type, token=$continuationToken")
            
            // Use direct IBinder.transact to bypass AIDL validation that causes BadParcelableException
            val response = callGetPurchaseHistoryDirect(
                BillingConstants.BILLING_API_VERSION,
                context.packageName,
                type,
                continuationToken,
                extraParams
            )
            
            if (response != null) {
                Log.d(TAG, "Received response bundle with ${response.keySet().size} keys")
                parseResponse(response)
            } else {
                Log.e(TAG, "Received null response from getPurchaseHistory")
                PurchaseHistoryResult(
                    responseCode = BillingConstants.BILLING_RESPONSE_RESULT_ERROR,
                    records = emptyList(),
                    continuationToken = null
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error querying purchase history", e)
            PurchaseHistoryResult(
                responseCode = BillingConstants.BILLING_RESPONSE_RESULT_ERROR,
                records = emptyList(),
                continuationToken = null
            )
        }
    }

    /**
     * Query all purchase history, handling pagination automatically.
     *
     * @param type Product type ("inapp" or "subs")
     * @return List of all purchase history records
     */
    suspend fun queryAllPurchaseHistory(
        type: String = BillingConstants.ITEM_TYPE_INAPP
    ): List<PurchaseHistoryRecord> {
        val allRecords = mutableListOf<PurchaseHistoryRecord>()
        var continuationToken: String? = null

        do {
            val result = queryPurchaseHistory(type, continuationToken)
            
            if (!result.isSuccess()) {
                Log.e(TAG, "Error querying purchase history: ${result.getResponseCodeString()}")
                break
            }

            allRecords.addAll(result.records)
            continuationToken = result.continuationToken

            Log.d(TAG, "Retrieved ${result.records.size} records, continuation token: $continuationToken")
        } while (continuationToken != null)

        return allRecords
    }

    /**
     * Parse the bundle response from the billing service.
     */
    private fun parseResponse(response: Bundle): PurchaseHistoryResult {
        val responseCode = response.getInt(BillingConstants.RESPONSE_CODE, -1)
        
        if (responseCode != BillingConstants.BILLING_RESPONSE_RESULT_OK) {
            Log.w(TAG, "Purchase history query returned non-OK response: ${BillingConstants.getResponseCodeString(responseCode)}")
            return PurchaseHistoryResult(
                responseCode = responseCode,
                records = emptyList(),
                continuationToken = null
            )
        }

        val purchaseDataList = response.getStringArrayList(BillingConstants.INAPP_PURCHASE_DATA_LIST) ?: ArrayList()
        val signatureList = response.getStringArrayList(BillingConstants.INAPP_DATA_SIGNATURE_LIST) ?: ArrayList()
        val continuationToken = response.getString(BillingConstants.INAPP_CONTINUATION_TOKEN)

        val records = purchaseDataList.zip(signatureList).mapNotNull { (purchaseJson, signature) ->
            val purchaseData = PurchaseData.fromJson(purchaseJson)
            if (purchaseData != null) {
                PurchaseHistoryRecord(
                    purchaseData = purchaseData,
                    signature = signature,
                    rawJson = purchaseJson
                )
            } else {
                Log.w(TAG, "Failed to parse purchase data: $purchaseJson")
                null
            }
        }

        Log.d(TAG, "Parsed ${records.size} purchase history records")
        return PurchaseHistoryResult(
            responseCode = responseCode,
            records = records,
            continuationToken = continuationToken
        )
    }

    /**
     * Disconnect from the billing service.
     */
    fun disconnect() {
        if (serviceConnected) {
            serviceConnection?.let { connection ->
                try {
                    context.unbindService(connection)
                    Log.d(TAG, "Billing service disconnected")
                } catch (e: Exception) {
                    Log.e(TAG, "Error disconnecting from service", e)
                }
            }
            serviceConnected = false
            billingService = null
            serviceConnection = null
        }
    }
}


package io.shortway.billingclientexperiments.billing

import org.json.JSONObject

/**
 * Data class representing a purchase from the Play Store.
 * This is used to parse the JSON strings returned by both the Play Billing Library
 * and the manual AIDL getPurchaseHistory call.
 */
data class PurchaseData(
    val orderId: String,
    val packageName: String,
    val productId: String,
    val purchaseTime: Long,
    val purchaseState: Int,
    val purchaseToken: String,
    val quantity: Int = 1,
    val acknowledged: Boolean = false,
    val autoRenewing: Boolean = false
) {
    companion object {
        /**
         * Parse a purchase data JSON string into a PurchaseData object.
         */
        fun fromJson(json: String): PurchaseData? {
            return try {
                val jsonObject = JSONObject(json)
                PurchaseData(
                    orderId = jsonObject.optString("orderId", ""),
                    packageName = jsonObject.optString("packageName", ""),
                    productId = jsonObject.optString("productId", ""),
                    purchaseTime = jsonObject.optLong("purchaseTime", 0),
                    purchaseState = jsonObject.optInt("purchaseState", 0),
                    purchaseToken = jsonObject.optString("purchaseToken", ""),
                    quantity = jsonObject.optInt("quantity", 1),
                    acknowledged = jsonObject.optBoolean("acknowledged", false),
                    autoRenewing = jsonObject.optBoolean("autoRenewing", false)
                )
            } catch (e: Exception) {
                null
            }
        }
    }

    /**
     * Get a human-readable string for the purchase state.
     */
    fun getPurchaseStateString(): String {
        return when (purchaseState) {
            0 -> "Purchased"
            1 -> "Canceled"
            2 -> "Pending"
            else -> "Unknown ($purchaseState)"
        }
    }
}

/**
 * Data class representing a purchase history record.
 * This includes the purchase data and its cryptographic signature.
 */
data class PurchaseHistoryRecord(
    val purchaseData: PurchaseData,
    val signature: String,
    val rawJson: String
)

/**
 * Result of a purchase history query.
 */
data class PurchaseHistoryResult(
    val responseCode: Int,
    val records: List<PurchaseHistoryRecord>,
    val continuationToken: String?
) {
    fun isSuccess() = responseCode == BillingConstants.BILLING_RESPONSE_RESULT_OK
    
    fun getResponseCodeString() = BillingConstants.getResponseCodeString(responseCode)
}


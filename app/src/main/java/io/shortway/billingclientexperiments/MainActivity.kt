package io.shortway.billingclientexperiments

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.android.billingclient.api.Purchase
import io.shortway.billingclientexperiments.billing.PurchaseHistoryRecord
import io.shortway.billingclientexperiments.ui.BillingViewModel
import io.shortway.billingclientexperiments.ui.theme.BillingClientExperimentsTheme
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BillingClientExperimentsTheme {
                BillingScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillingScreen(
    viewModel: BillingViewModel = viewModel()
) {
    val activity = LocalContext.current as? ComponentActivity
    val billingLibraryConnected by viewModel.billingLibraryConnected.collectAsStateWithLifecycle()
    val purchaseHistoryConnected by viewModel.purchaseHistoryConnected.collectAsStateWithLifecycle()
    val currentPurchases by viewModel.currentPurchases.collectAsStateWithLifecycle()
    val purchaseHistory by viewModel.purchaseHistory.collectAsStateWithLifecycle()
    val isLoadingPurchases by viewModel.isLoadingPurchases.collectAsStateWithLifecycle()
    val isLoadingHistory by viewModel.isLoadingHistory.collectAsStateWithLifecycle()
    val purchasesError by viewModel.purchasesError.collectAsStateWithLifecycle()
    val historyError by viewModel.historyError.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Billing Experiments") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Connection Status Card
            ConnectionStatusCard(
                billingLibraryConnected = billingLibraryConnected,
                purchaseHistoryConnected = purchaseHistoryConnected,
                onReconnect = { viewModel.connectToBillingServices() },
                onPurchase = { 
                    activity?.let { viewModel.purchaseProduct(it, "consumable") }
                }
            )

            // Status Message
            statusMessage?.let { message ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .padding(16.dp)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { viewModel.clearStatusMessage() }) {
                            Text("✕", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }

            // Tab Row
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Active Purchases (8.0.0)") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Purchase History (AIDL)") }
                )
            }

            // Tab Content
            when (selectedTab) {
                0 -> ActivePurchasesTab(
                    purchases = currentPurchases,
                    isLoading = isLoadingPurchases,
                    error = purchasesError,
                    onRefresh = { viewModel.refreshCurrentPurchases() },
                    onConsume = { purchase -> viewModel.consumePurchase(purchase) }
                )
                1 -> PurchaseHistoryTab(
                    history = purchaseHistory,
                    isLoading = isLoadingHistory,
                    error = historyError,
                    onRefresh = { viewModel.refreshPurchaseHistory() }
                )
            }
        }
    }
}

@Composable
fun ConnectionStatusCard(
    billingLibraryConnected: Boolean,
    purchaseHistoryConnected: Boolean,
    onReconnect: () -> Unit,
    onPurchase: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = "Connection Status",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        StatusRow(
                            label = "Play Billing Library 8.0.0:",
                            isConnected = billingLibraryConnected
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        StatusRow(
                            label = "Purchase History (AIDL):",
                            isConnected = purchaseHistoryConnected
                        )
                    }
                    
                    Button(
                        onClick = onReconnect,
                        modifier = Modifier.padding(start = 8.dp)
                    ) {
                        Text("Reconnect")
                    }
                }
                
                Spacer(modifier = Modifier.height(12.dp))
                
                // Purchase button
                Button(
                    onClick = onPurchase,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = billingLibraryConnected
                ) {
                    Text("Buy Consumable Product")
                }
            }
        }
    }
}

@Composable
fun StatusRow(label: String, isConnected: Boolean) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(end = 8.dp)
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .background(
                        color = if (isConnected) MaterialTheme.colorScheme.tertiary
                        else MaterialTheme.colorScheme.error,
                        shape = MaterialTheme.shapes.small
                    )
            )
            Text(
                text = if (isConnected) " Connected" else " Disconnected",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
fun ActivePurchasesTab(
    purchases: List<Purchase>,
    isLoading: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onConsume: (Purchase) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        // Refresh Button
        Button(
            onClick = onRefresh,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            enabled = !isLoading
        ) {
            Text(if (isLoading) "Loading..." else "Refresh Active Purchases")
        }

        when {
            error != null -> {
                ErrorMessage(error)
            }
            isLoading -> {
                LoadingIndicator()
            }
            purchases.isEmpty() -> {
                EmptyMessage("No active purchases found")
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(purchases) { purchase ->
                        PurchaseCard(
                            purchase = purchase,
                            onConsume = onConsume
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PurchaseHistoryTab(
    history: List<PurchaseHistoryRecord>,
    isLoading: Boolean,
    error: String?,
    onRefresh: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        // Refresh Button
        Button(
            onClick = onRefresh,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            enabled = !isLoading
        ) {
            Text(if (isLoading) "Loading..." else "Refresh Purchase History")
        }

        when {
            error != null -> {
                ErrorMessage(error)
            }
            isLoading -> {
                LoadingIndicator()
            }
            history.isEmpty() -> {
                EmptyMessage("No purchase history found")
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(history) { record ->
                        PurchaseHistoryCard(record)
                    }
                }
            }
        }
    }
}

@Composable
fun PurchaseCard(
    purchase: Purchase,
    onConsume: (Purchase) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = purchase.products.joinToString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                
                // Show Consume button only for non-auto-renewing purchases (in-app products)
                if (!purchase.isAutoRenewing && purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
                    Button(
                        onClick = { onConsume(purchase) },
                        modifier = Modifier.padding(start = 8.dp)
                    ) {
                        Text("Consume")
                    }
                }
            }
            
            Spacer(modifier = Modifier.height(8.dp))
            
            InfoRow("Order ID:", purchase.orderId ?: "null")
            InfoRow("Purchase Time:", formatTimestamp(purchase.purchaseTime))
            InfoRow("State:", getPurchaseStateString(purchase.purchaseState))
            InfoRow("Acknowledged:", if (purchase.isAcknowledged) "Yes" else "No")
            
            if (purchase.isAutoRenewing) {
                InfoRow("Auto-Renewing:", "Yes")
            }
        }
    }
}

@Composable
fun PurchaseHistoryCard(record: PurchaseHistoryRecord) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = record.purchaseData.productId,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            
            InfoRow("Order ID:", record.purchaseData.orderId)
            InfoRow("Purchase Time:", formatTimestamp(record.purchaseData.purchaseTime))
            InfoRow("State:", record.purchaseData.getPurchaseStateString())
            InfoRow("Quantity:", record.purchaseData.quantity.toString())
            
            if (record.signature.isNotEmpty()) {
                InfoRow("Signature:", "${record.signature.take(20)}...")
            }
        }
    }
}

@Composable
fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(120.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun LoadingIndicator() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator()
    }
}

@Composable
fun ErrorMessage(message: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer
            )
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(16.dp)
            )
        }
    }
}

@Composable
fun EmptyMessage(message: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

fun formatTimestamp(timestamp: Long): String {
    val date = Date(timestamp)
    val format = SimpleDateFormat("MMM dd, yyyy HH:mm:ss", Locale.getDefault())
    return format.format(date)
}

fun getPurchaseStateString(state: Int): String {
    return when (state) {
        Purchase.PurchaseState.PURCHASED -> "Purchased"
        Purchase.PurchaseState.PENDING -> "Pending"
        else -> "Unknown ($state)"
    }
}

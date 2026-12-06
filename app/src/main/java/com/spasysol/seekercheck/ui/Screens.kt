package com.spasysol.seekercheck.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.spasysol.seekercheck.data.AlertCondition
import com.spasysol.seekercheck.data.TokenCheckResult
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Example tokens to try — real, well-known Solana mints. */
const val EXAMPLE_USDC = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
const val EXAMPLE_BONK = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"

@Composable
fun CheckScreen(vm: CheckViewModel, onOpenWatchlist: () -> Unit) {
    val address by vm.address.collectAsState()
    val state by vm.checkState.collectAsState()
    val walletAddress by vm.walletAddress.collectAsState()
    val walletMessage by vm.walletMessage.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            WalletCard(
                walletAddress = walletAddress,
                message = walletMessage,
                onConnect = { activity -> vm.connectWallet(activity) },
                onDisconnect = { activity -> vm.disconnectWallet(activity) },
            )
        }
        item {
            Text("Paste a Solana token address", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = address,
                onValueChange = { vm.setAddress(it) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("e.g. $EXAMPLE_USDC") },
                singleLine = true,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.setAddress(EXAMPLE_USDC) }) { Text("Try USDC") }
                OutlinedButton(onClick = { vm.setAddress(EXAMPLE_BONK) }) { Text("Try BONK") }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { vm.check() },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Ember),
            ) { Text("CHECK TOKEN") }
        }
        when (val s = state) {
            is CheckState.Loading -> item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(color = Ember)
                }
            }
            is CheckState.Error -> item {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF3A1512))) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Check failed", color = DangerRed, fontWeight = FontWeight.Bold)
                        Text(s.message)
                        Text("No numbers were guessed — try again when you are online.", color = Muted)
                    }
                }
            }
            is CheckState.Success -> {
                item { ResultCard(result = s.result) }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { vm.saveCurrentToWatchlist() },
                            colors = ButtonDefaults.buttonColors(containerColor = Ember),
                        ) { Text("+ Watchlist") }
                        OutlinedButton(onClick = onOpenWatchlist) { Text("Open watchlist") }
                    }
                }
                item { AlertForm(result = s.result, onAdd = { cond, threshold ->
                    vm.addAlert(s.result.address, s.result.symbol, cond, threshold)
                }) }
            }
            is CheckState.Idle -> item {
                Text(
                    "No check yet. Data comes live from the CoinGecko API — " +
                        "liquidity, pool age, top pools, holder concentration and 24h change. " +
                        "Missing data is shown as “missing”, never made up.",
                    color = Muted,
                )
            }
        }
        item {
            Spacer(Modifier.height(8.dp))
            Text("Data: CoinGecko API  •  Not financial advice. DYOR.", color = Muted)
        }
    }
}

@Composable
private fun ResultCard(result: TokenCheckResult) {
    Card(colors = CardDefaults.cardColors(containerColor = SurfaceLight)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "${result.name ?: "Unknown token"} (${result.symbol ?: "?"})",
                fontWeight = FontWeight.Bold,
            )
            Text(shortAddress(result.address), color = Muted)
            Card(colors = CardDefaults.cardColors(containerColor = result.verdict.color())) {
                Text(
                    result.verdict.label(),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    color = Color.Black,
                    fontWeight = FontWeight.Bold,
                )
            }
            result.reasons.forEach { reason -> Text("• $reason") }
            Spacer(Modifier.height(4.dp))
            FactRow("Price (USD)", fmtUsd(result.priceUsd))
            FactRow("24h change", fmtPct(result.change24h))
            FactRow("1h change", fmtPct(result.change1h))
            FactRow("Top-pool liquidity", fmtUsd(result.topPool?.liquidityUsd))
            FactRow("Total liquidity (${result.poolCount} pools)", fmtUsd(result.totalLiquidityUsd))
            FactRow("Top pool", result.topPool?.let { "${it.name} · ${it.dex ?: "dex missing"}" } ?: "missing")
            FactRow("Pool age", result.topPool?.ageDays?.let { "$it day(s)" } ?: "missing")
            FactRow("FDV", fmtUsd(result.fdvUsd))
            FactRow("Market cap", fmtUsd(result.marketCapUsd))
            FactRow("24h volume", fmtUsd(result.volume24hUsd))
            if (result.holdersAvailable) {
                Text("Top holders:", fontWeight = FontWeight.Bold)
                if (result.topHolders.isEmpty()) Text("missing", color = Muted)
                result.topHolders.forEach { h ->
                    FactRow(shortAddress(h.address), h.percentage?.let { "%.1f%%".format(it) } ?: "missing")
                }
            } else {
                FactRow("Top holders", "missing (not on this API plan)")
            }
            if (result.websites.isNotEmpty()) {
                FactRow("Website", result.websites.first())
            }
        }
    }
}

@Composable
private fun FactRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Muted)
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun AlertForm(result: TokenCheckResult, onAdd: (AlertCondition, Double) -> Unit) {
    var threshold by remember { mutableStateOf("") }
    var condition by remember { mutableStateOf(AlertCondition.ABOVE) }
    var added by remember { mutableStateOf(false) }
    Card(colors = CardDefaults.cardColors(containerColor = SurfaceLight)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Price alert", fontWeight = FontWeight.Bold)
            Text("Get flagged on refresh when ${result.symbol ?: "this token"} crosses a price.", color = Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { condition = AlertCondition.ABOVE },
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (condition == AlertCondition.ABOVE) Ember else Color.Transparent,
                    ),
                ) { Text("Above") }
                OutlinedButton(
                    onClick = { condition = AlertCondition.BELOW },
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (condition == AlertCondition.BELOW) Ember else Color.Transparent,
                    ),
                ) { Text("Below") }
            }
            OutlinedTextField(
                value = threshold,
                onValueChange = { threshold = it; added = false },
                label = { Text("Threshold in USD (e.g. 0.00005)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Button(
                onClick = {
                    threshold.toDoubleOrNull()?.let {
                        onAdd(condition, it)
                        added = true
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Ember),
            ) { Text("Add alert") }
            if (added) Text("Alert saved — it is checked on refresh.", color = SafeGreen)
        }
    }
}

@Composable
fun WatchlistScreen(vm: CheckViewModel, onSelect: (String) -> Unit) {
    val items by vm.watchlist.collectAsState(initial = emptyList())
    val refreshing by vm.refreshing.collectAsState()
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Watchlist (${items.size})", fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = { vm.refreshAll() }, enabled = !refreshing) {
                    Text(if (refreshing) "Refreshing…" else "Refresh prices")
                }
            }
            Text("Saved on this device. Prices refresh from CoinGecko on demand.", color = Muted)
        }
        if (items.isEmpty()) {
            item { Text("Empty — check a token and tap “+ Watchlist”.", color = Muted) }
        }
        items(items, key = { it.address }) { item ->
            Card(colors = CardDefaults.cardColors(containerColor = SurfaceLight)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${item.name ?: "Unknown"} (${item.symbol ?: "?"})", fontWeight = FontWeight.Bold)
                    Text(shortAddress(item.address), color = Muted)
                    FactRow("Saved at", fmtUsd(item.priceUsdAtSave))
                    FactRow("Last price", fmtUsd(item.lastPriceUsd))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { onSelect(item.address) }) { Text("Re-check", color = Ember) }
                        TextButton(onClick = { vm.removeFromWatchlist(item.address) }) {
                            Text("Remove", color = DangerRed)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AlertsScreen(vm: CheckViewModel) {
    val alerts by vm.alerts.collectAsState(initial = emptyList())
    val refreshing by vm.refreshing.collectAsState()
    var address by remember { mutableStateOf("") }
    var threshold by remember { mutableStateOf("") }
    var condition by remember { mutableStateOf(AlertCondition.ABOVE) }
    val fmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Price alerts (${alerts.size})", fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = { vm.refreshAll() }, enabled = !refreshing) {
                    Text(if (refreshing) "Checking…" else "Check now")
                }
            }
            Text("Alerts are stored locally and evaluated against live CoinGecko prices on refresh.", color = Muted)
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = SurfaceLight)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("New alert", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text("Token address") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = threshold,
                        onValueChange = { threshold = it },
                        label = { Text("Threshold USD") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { condition = AlertCondition.ABOVE }) {
                            Text(if (condition == AlertCondition.ABOVE) "● Above" else "Above")
                        }
                        OutlinedButton(onClick = { condition = AlertCondition.BELOW }) {
                            Text(if (condition == AlertCondition.BELOW) "● Below" else "Below")
                        }
                    }
                    Button(
                        onClick = {
                            val t = threshold.toDoubleOrNull()
                            if (address.isNotBlank() && t != null) {
                                vm.addAlert(address.trim(), null, condition, t)
                                address = ""
                                threshold = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Ember),
                    ) { Text("Add alert") }
                }
            }
        }
        if (alerts.isEmpty()) {
            item { Text("No alerts yet.", color = Muted) }
        }
        items(alerts, key = { it.id }) { alert ->
            val triggered = alert.triggeredAtEpochMs != null
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (triggered) Color(0xFF3A2A10) else SurfaceLight,
                )
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "${alert.symbol ?: shortAddress(alert.address)} — " +
                            if (alert.condition == AlertCondition.ABOVE) "above" else "below",
                        fontWeight = FontWeight.Bold,
                    )
                    Text(shortAddress(alert.address), color = Muted)
                    FactRow("Threshold", fmtUsd(alert.thresholdUsd))
                    FactRow("Last price", fmtUsd(alert.lastPriceUsd))
                    if (triggered) {
                        Text(
                            "TRIGGERED ${fmt.format(Date(alert.triggeredAtEpochMs!!))}",
                            color = CautionAmber,
                            fontWeight = FontWeight.Bold,
                        )
                    } else {
                        Text("Not triggered yet", color = Muted)
                    }
                    TextButton(onClick = { vm.removeAlert(alert.id) }) {
                        Text("Remove", color = DangerRed)
                    }
                }
            }
        }
    }
}

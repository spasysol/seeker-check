package com.spasysol.seekercheck.ui

import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spasysol.seekercheck.data.AlertCondition
import com.spasysol.seekercheck.data.LocalStore
import com.spasysol.seekercheck.data.PriceAlert
import com.spasysol.seekercheck.data.TokenCheckRepository
import com.spasysol.seekercheck.data.TokenCheckResult
import com.spasysol.seekercheck.data.WatchlistItem
import com.spasysol.seekercheck.wallet.MwaWalletConnector
import com.spasysol.seekercheck.wallet.WalletConnectResult
import com.spasysol.seekercheck.wallet.WalletConnector
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed class CheckState {
    data object Idle : CheckState()
    data object Loading : CheckState()
    data class Success(val result: TokenCheckResult) : CheckState()
    data class Error(val message: String) : CheckState()
}

class CheckViewModel(
    private val repository: TokenCheckRepository = TokenCheckRepository(),
    private val store: LocalStore,
    private val wallet: WalletConnector = MwaWalletConnector(),
) : ViewModel() {

    val watchlist = store.watchlist
    val alerts = store.alerts

    private val _address = MutableStateFlow("")
    val address: StateFlow<String> = _address.asStateFlow()

    private val _checkState = MutableStateFlow<CheckState>(CheckState.Idle)
    val checkState: StateFlow<CheckState> = _checkState.asStateFlow()

    private val _walletAddress = MutableStateFlow<String?>(null)
    val walletAddress: StateFlow<String?> = _walletAddress.asStateFlow()

    private val _walletMessage = MutableStateFlow<String?>(null)
    val walletMessage: StateFlow<String?> = _walletMessage.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    fun setAddress(value: String) { _address.value = value }

    fun check(address: String = _address.value) {
        val trimmed = address.trim()
        _address.value = trimmed
        viewModelScope.launch {
            _checkState.value = CheckState.Loading
            repository.checkToken(trimmed)
                .onSuccess { _checkState.value = CheckState.Success(it) }
                .onFailure { _checkState.value = CheckState.Error(it.message ?: "Check failed.") }
        }
    }

    fun saveCurrentToWatchlist() {
        val result = (_checkState.value as? CheckState.Success)?.result ?: return
        viewModelScope.launch {
            store.addToWatchlist(
                WatchlistItem(
                    address = result.address,
                    symbol = result.symbol,
                    name = result.name,
                    priceUsdAtSave = result.priceUsd,
                    lastPriceUsd = result.priceUsd,
                )
            )
        }
    }

    fun removeFromWatchlist(address: String) {
        viewModelScope.launch { store.removeFromWatchlist(address) }
    }

    fun addAlert(address: String, symbol: String?, condition: AlertCondition, thresholdUsd: Double) {
        viewModelScope.launch {
            store.addAlert(
                PriceAlert(
                    id = UUID.randomUUID().toString(),
                    address = address,
                    symbol = symbol,
                    condition = condition,
                    thresholdUsd = thresholdUsd,
                )
            )
        }
    }

    fun removeAlert(id: String) {
        viewModelScope.launch { store.removeAlert(id) }
    }

    /** Refreshes watchlist prices + re-evaluates alerts against live prices. */
    fun refreshAll() {
        viewModelScope.launch {
            _refreshing.value = true
            try {
                val addresses = (store.watchlist.first().map { it.address } +
                    store.alerts.first().map { it.address }).distinct()
                val prices = mutableMapOf<String, Double?>()
                for (address in addresses) {
                    prices[address] = repository.checkToken(address)
                        .getOrNull()?.priceUsd
                }
                store.updateWatchlistPrices(prices)
                store.evaluateAlerts(prices)
            } finally {
                _refreshing.value = false
            }
        }
    }

    fun connectWallet(activity: ComponentActivity) {
        viewModelScope.launch {
            _walletMessage.value = "Opening wallet…"
            when (val result = wallet.connect(activity)) {
                is WalletConnectResult.Connected -> {
                    _walletAddress.value = result.address
                    _walletMessage.value = null
                }
                is WalletConnectResult.NoWalletFound -> {
                    _walletMessage.value =
                        "No Mobile Wallet Adapter wallet found on this device. " +
                            "Install a Solana wallet (e.g. Phantom / Solflare) on your Seeker to connect."
                }
                is WalletConnectResult.Failed -> {
                    _walletMessage.value = "Wallet connect failed: ${result.message}"
                }
            }
        }
    }

    fun disconnectWallet(activity: ComponentActivity) {
        viewModelScope.launch {
            if (wallet.disconnect(activity)) {
                _walletAddress.value = null
                _walletMessage.value = null
            } else {
                _walletMessage.value = "Disconnect failed — try again."
            }
        }
    }
}

package com.spasysol.seekercheck.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("seeker_check")

data class WatchlistItem(
    val address: String,
    val symbol: String?,
    val name: String?,
    val priceUsdAtSave: Double?,
    val lastPriceUsd: Double? = null,
    val savedAtEpochMs: Long = System.currentTimeMillis(),
)

enum class AlertCondition { ABOVE, BELOW }

data class PriceAlert(
    val id: String,
    val address: String,
    val symbol: String?,
    val condition: AlertCondition,
    val thresholdUsd: Double,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    /** Epoch ms of the last crossing, null while never triggered. */
    val triggeredAtEpochMs: Long? = null,
    val lastPriceUsd: Double? = null,
)

/** Watchlist + price alerts, stored locally on the device (DataStore). No account, no server. */
class LocalStore(context: Context) {
    private val store = context.applicationContext.dataStore
    private val gson = Gson()

    private val watchlistKey = stringPreferencesKey("watchlist_json")
    private val alertsKey = stringPreferencesKey("alerts_json")

    private val watchlistType = object : TypeToken<List<WatchlistItem>>() {}.type
    private val alertsType = object : TypeToken<List<PriceAlert>>() {}.type

    val watchlist: Flow<List<WatchlistItem>> = store.data.map { prefs ->
        prefs[watchlistKey]?.let { runCatching { gson.fromJson<List<WatchlistItem>>(it, watchlistType) }.getOrNull() }.orEmpty()
    }

    val alerts: Flow<List<PriceAlert>> = store.data.map { prefs ->
        prefs[alertsKey]?.let { runCatching { gson.fromJson<List<PriceAlert>>(it, alertsType) }.getOrNull() }.orEmpty()
    }

    suspend fun addToWatchlist(item: WatchlistItem) {
        val current = watchlist.first().filterNot { it.address == item.address }
        store.edit { it[watchlistKey] = gson.toJson(current + item) }
    }

    suspend fun removeFromWatchlist(address: String) {
        val current = watchlist.first().filterNot { it.address == address }
        store.edit { prefs -> prefs[watchlistKey] = gson.toJson(current) }
    }

    suspend fun updateWatchlistPrices(prices: Map<String, Double?>) {
        val current = watchlist.first().map { item ->
            if (prices.containsKey(item.address)) item.copy(lastPriceUsd = prices[item.address]) else item
        }
        store.edit { it[watchlistKey] = gson.toJson(current) }
    }

    suspend fun addAlert(alert: PriceAlert) {
        val current = alerts.first()
        store.edit { it[alertsKey] = gson.toJson(current + alert) }
    }

    suspend fun removeAlert(id: String) {
        val current = alerts.first().filterNot { it.id == id }
        store.edit { prefs -> prefs[alertsKey] = gson.toJson(current) }
    }

    /** Re-evaluates every alert against fresh prices; marks crossings with a timestamp. */
    suspend fun evaluateAlerts(prices: Map<String, Double?>): List<PriceAlert> {
        val now = System.currentTimeMillis()
        val updated = alerts.first().map { alert ->
            val price = prices[alert.address] ?: return@map alert.copy(lastPriceUsd = null)
            val crossed = when (alert.condition) {
                AlertCondition.ABOVE -> price >= alert.thresholdUsd
                AlertCondition.BELOW -> price <= alert.thresholdUsd
            }
            alert.copy(
                lastPriceUsd = price,
                triggeredAtEpochMs = if (crossed) alert.triggeredAtEpochMs ?: now else alert.triggeredAtEpochMs,
            )
        }
        store.edit { it[alertsKey] = gson.toJson(updated) }
        return updated
    }
}

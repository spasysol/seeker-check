package com.spasysol.seekercheck.data

import com.google.gson.JsonObject
import com.google.gson.annotations.SerializedName
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * CoinGecko API (Onchain / GeckoTerminal) — the app's core data source.
 *
 * Public base URL needs no key: https://api.coingecko.com/api/v3
 * Pro base URL (when COINGECKO_API_KEY is set): https://pro-api.coingecko.com/api/v3
 * with header `x-cg-pro-api-key`. The app works without a key; the Pro key
 * only raises rate limits and unlocks deeper endpoints.
 *
 * All DTO fields are nullable / String-typed on purpose: CoinGecko returns
 * numbers as strings in several onchain attributes, and some endpoints
 * (e.g. top_holders) may be unavailable on the public plan. Anything the
 * API does not return is reported as "missing" in the UI — never invented.
 */
interface CoinGeckoApi {

    @GET("onchain/networks/solana/tokens/{address}")
    suspend fun getToken(
        @Path("address") address: String,
        @Header("x-cg-pro-api-key") apiKey: String? = null,
    ): TokenResponse

    @GET("onchain/networks/solana/tokens/{address}/pools")
    suspend fun getTokenPools(
        @Path("address") address: String,
        @Header("x-cg-pro-api-key") apiKey: String? = null,
    ): PoolsResponse

    @GET("onchain/networks/solana/tokens/{address}/info")
    suspend fun getTokenInfo(
        @Path("address") address: String,
        @Header("x-cg-pro-api-key") apiKey: String? = null,
    ): JsonObject

    @GET("onchain/networks/solana/tokens/{address}/top_holders")
    suspend fun getTopHolders(
        @Path("address") address: String,
        @Header("x-cg-pro-api-key") apiKey: String? = null,
    ): TopHoldersResponse

    @GET("onchain/simple/networks/solana/token_price")
    suspend fun getTokenPrice(
        @Query("token_addresses") addresses: String,
        @Query("vs_currencies") vsCurrencies: String = "usd",
        @Header("x-cg-pro-api-key") apiKey: String? = null,
    ): SimplePriceResponse
}

// ---- Token ----

data class TokenResponse(val data: TokenData?)

data class TokenData(
    val id: String?,
    val attributes: TokenAttributes?,
)

data class TokenAttributes(
    val address: String?,
    val name: String?,
    val symbol: String?,
    val decimals: Int?,
    @SerializedName("total_supply") val totalSupply: String?,
    @SerializedName("coingecko_coin_id") val coingeckoCoinId: String?,
    @SerializedName("image_url") val imageUrl: String?,
)

// ---- Pools ----

data class PoolsResponse(val data: List<PoolItem>?)

data class PoolItem(
    val id: String?,
    val attributes: PoolAttributes?,
    val relationships: PoolRelationships?,
)

data class PoolAttributes(
    val address: String?,
    val name: String?,
    @SerializedName("base_token_price_usd") val baseTokenPriceUsd: String?,
    @SerializedName("quote_token_price_usd") val quoteTokenPriceUsd: String?,
    @SerializedName("pool_created_at") val poolCreatedAt: String?,
    @SerializedName("reserve_in_usd") val reserveInUsd: String?,
    @SerializedName("fdv_usd") val fdvUsd: String?,
    @SerializedName("market_cap_usd") val marketCapUsd: String?,
    @SerializedName("price_change_percentage") val priceChangePercentage: PriceChange?,
    @SerializedName("volume_usd") val volumeUsd: Volume?,
)

data class PriceChange(
    val m5: String?,
    val h1: String?,
    val h6: String?,
    val h24: String?,
)

data class Volume(val h24: String?)

data class PoolRelationships(
    @SerializedName("base_token") val baseToken: Relationship?,
    @SerializedName("quote_token") val quoteToken: Relationship?,
    val dex: Relationship?,
)

data class Relationship(val data: RelationshipData?)
data class RelationshipData(val id: String?, val type: String?)

// ---- Top holders ----

data class TopHoldersResponse(val data: List<TopHolderItem>?)

data class TopHolderItem(val attributes: TopHolderAttributes?)

data class TopHolderAttributes(
    val address: String?,
    val amount: String?,
    val percentage: String?,
)

// ---- Simple price ----

data class SimplePriceResponse(val data: SimplePriceData?)
data class SimplePriceData(val attributes: SimplePriceAttributes?)
data class SimplePriceAttributes(
    @SerializedName("token_prices") val tokenPrices: Map<String, String>?,
)

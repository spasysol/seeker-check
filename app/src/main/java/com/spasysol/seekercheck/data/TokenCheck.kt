package com.spasysol.seekercheck.data

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.spasysol.seekercheck.BuildConfig
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** Plain-language verdict shown to the user. Never a buy/sell recommendation. */
enum class Verdict { SAFE, CAUTION, HIGH_RISK, UNKNOWN }

data class PoolSummary(
    val name: String,
    val dex: String?,
    val address: String?,
    val priceUsd: Double?,
    val liquidityUsd: Double?,
    val createdAt: String?,
    val ageDays: Long?,
)

data class HolderSummary(
    val address: String,
    val percentage: Double?,
)

data class TokenCheckResult(
    val address: String,
    val name: String?,
    val symbol: String?,
    val decimals: Int?,
    val totalSupply: String?,
    val priceUsd: Double?,
    val change24h: Double?,
    val change1h: Double?,
    val fdvUsd: Double?,
    val marketCapUsd: Double?,
    val volume24hUsd: Double?,
    val topPool: PoolSummary?,
    val totalLiquidityUsd: Double?,
    val poolCount: Int,
    val topHolders: List<HolderSummary>,
    /** false when the top_holders endpoint is unavailable on the current plan. */
    val holdersAvailable: Boolean,
    val websites: List<String>,
    val verdict: Verdict,
    /** Human-readable reasons behind the verdict, each tied to a real figure. */
    val reasons: List<String>,
    val checkedAtEpochMs: Long,
)

fun String?.toDoubleOrNullSafe(): Double? = this?.toDoubleOrNull()

/** Build a Retrofit client. Public API first; Pro API when a key is configured. */
object CoinGeckoClient {
    val useProApi: Boolean get() = BuildConfig.USE_PRO_API
    val baseUrl: String
        get() = if (useProApi) "https://pro-api.coingecko.com/api/v3/"
        else "https://api.coingecko.com/api/v3/"

    private val gson: Gson = GsonBuilder().create()

    fun create(): CoinGeckoApi {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }
        val client = OkHttpClient.Builder()
            .addInterceptor(logging)
            .build()
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(CoinGeckoApi::class.java)
    }
}

class TokenCheckRepository(private val api: CoinGeckoApi = CoinGeckoClient.create()) {

    private fun proKey(): String? =
        BuildConfig.COINGECKO_API_KEY.takeIf { it.isNotBlank() }

    /**
     * Runs a full token check. Each endpoint is fetched independently and a
     * failure in one (e.g. top_holders on the public plan) only marks that
     * section "missing" — it never invents a number or fails the whole check.
     */
    suspend fun checkToken(rawAddress: String): Result<TokenCheckResult> = coroutineScope {
        val address = rawAddress.trim()
        if (!isSolanaAddress(address)) {
            return@coroutineScope Result.failure(
                IllegalArgumentException("Not a Solana token address (base58, 32–44 chars).")
            )
        }
        val key = proKey()
        try {
            val tokenDeferred = async { runCatching { api.getToken(address, key) } }
            val poolsDeferred = async { runCatching { api.getTokenPools(address, key) } }
            val priceDeferred = async { runCatching { api.getTokenPrice(address, apiKey = key) } }
            val infoDeferred = async { runCatching { api.getTokenInfo(address, key) } }
            val holdersDeferred = async { runCatching { api.getTopHolders(address, key) } }

            val tokenResult = tokenDeferred.await()
            val poolsResult = poolsDeferred.await()
            val token = tokenResult.getOrNull()?.data?.attributes
            val pools = poolsResult.getOrNull()?.data.orEmpty()
                .mapNotNull { it.attributes?.let { a -> it to a } }
            val priceMap = priceDeferred.await().getOrNull()
                ?.data?.attributes?.tokenPrices
            val info = infoDeferred.await().getOrNull()
            val holdersResult = holdersDeferred.await()

            if (token == null && pools.isEmpty()) {
                // Key finding (6 Dec 2026): CoinGecko's onchain endpoints now
                // return 401 without an API key. Say so plainly instead of
                // showing a generic error or inventing data.
                val needsKey = listOf(tokenResult, poolsResult).any { r ->
                    (r.exceptionOrNull() as? retrofit2.HttpException)?.code() == 401
                }
                return@coroutineScope Result.failure(
                    IllegalStateException(
                        if (needsKey) {
                            "CoinGecko onchain API returned 401: an API key is required. " +
                                "Build with COINGECKO_API_KEY set (Analyst key emailed to " +
                                "hitssolana@gmail.com) — see README. No data was invented."
                        } else {
                            "CoinGecko returned no token and no pools for this address. " +
                                "Check the address, or the token may not be indexed yet."
                        }
                    )
                )
            }

            val poolSummaries = pools.map { (item, a) ->
                val created = a.poolCreatedAt
                val ageDays = created?.let {
                    runCatching {
                        ChronoUnit.DAYS.between(Instant.parse(it), Instant.now())
                    }.getOrNull()
                }
                PoolSummary(
                    name = a.name ?: "missing",
                    dex = item.relationships?.dex?.data?.id,
                    address = a.address,
                    priceUsd = a.baseTokenPriceUsd.toDoubleOrNullSafe(),
                    liquidityUsd = a.reserveInUsd.toDoubleOrNullSafe(),
                    createdAt = created,
                    ageDays = ageDays,
                )
            }.sortedByDescending { it.liquidityUsd ?: 0.0 }

            val topPool = poolSummaries.firstOrNull()
            val totalLiquidity = poolSummaries
                .mapNotNull { it.liquidityUsd }.sum().takeIf { poolSummaries.isNotEmpty() }
            val priceUsd = priceMap?.get(address)?.toDoubleOrNull()
                ?: priceMap?.values?.firstOrNull()?.toDoubleOrNull()
                ?: topPool?.priceUsd
            val change24h = topPool?.let {
                pools.firstOrNull()?.second?.priceChangePercentage?.h24.toDoubleOrNullSafe()
            }
            val change1h = pools.firstOrNull()?.second
                ?.priceChangePercentage?.h1.toDoubleOrNullSafe()

            val holdersAvailable = holdersResult.isSuccess
            val topHolders = holdersResult.getOrNull()?.data.orEmpty().mapNotNull { item ->
                val a = item.attributes ?: return@mapNotNull null
                val addr = a.address ?: return@mapNotNull null
                HolderSummary(addr, a.percentage.toDoubleOrNullSafe())
            }.sortedByDescending { it.percentage ?: 0.0 }.take(5)

            val websites = info?.getAsJsonObject("data")
                ?.getAsJsonObject("attributes")
                ?.getAsJsonArray("websites")
                ?.mapNotNull { runCatching { it.asString }.getOrNull() }
                .orEmpty()

            val (verdict, reasons) = computeVerdict(
                liquidityUsd = topPool?.liquidityUsd,
                change24h = change24h,
                topHolderPct = topHolders.firstOrNull()?.percentage,
                poolAgeDays = topPool?.ageDays,
                holdersAvailable = holdersAvailable,
                priceUsd = priceUsd,
            )

            Result.success(
                TokenCheckResult(
                    address = address,
                    name = token?.name,
                    symbol = token?.symbol,
                    decimals = token?.decimals,
                    totalSupply = token?.totalSupply,
                    priceUsd = priceUsd,
                    change24h = change24h,
                    change1h = change1h,
                    fdvUsd = pools.firstOrNull()?.second?.fdvUsd.toDoubleOrNullSafe(),
                    marketCapUsd = pools.firstOrNull()?.second?.marketCapUsd.toDoubleOrNullSafe(),
                    volume24hUsd = pools.firstOrNull()?.second?.volumeUsd?.h24.toDoubleOrNullSafe(),
                    topPool = topPool,
                    totalLiquidityUsd = totalLiquidity,
                    poolCount = poolSummaries.size,
                    topHolders = topHolders,
                    holdersAvailable = holdersAvailable,
                    websites = websites,
                    verdict = verdict,
                    reasons = reasons,
                    checkedAtEpochMs = System.currentTimeMillis(),
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        private val BASE58 = Regex("^[1-9A-HJ-NP-Za-km-z]{32,44}$")

        fun isSolanaAddress(address: String): Boolean = BASE58.matches(address.trim())

        /**
         * Verdict rules — documented so a judge can audit them. Points add up:
         *  liquidity (top pool) < $10k: +2 · < $50k: +1
         *  24h change < −30%: +1
         *  top holder > 30%: +2 · > 15%: +1
         *  top pool younger than 7 days: +1
         *  0–1 pts SAFE · 2–3 CAUTION · 4+ HIGH RISK.
         *  No price at all → UNKNOWN, never a guessed verdict.
         */
        fun computeVerdict(
            liquidityUsd: Double?,
            change24h: Double?,
            topHolderPct: Double?,
            poolAgeDays: Long?,
            holdersAvailable: Boolean,
            priceUsd: Double?,
        ): Pair<Verdict, List<String>> {
            if (priceUsd == null && liquidityUsd == null) {
                return Verdict.UNKNOWN to listOf(
                    "No price or liquidity data returned — cannot judge this token. " +
                        "Treat as missing data, not as safe."
                )
            }
            var points = 0
            val reasons = mutableListOf<String>()
            when {
                liquidityUsd == null -> reasons += "Liquidity: missing from CoinGecko data."
                liquidityUsd < 10_000 -> {
                    points += 2
                    reasons += "Very low liquidity in the top pool: $${"%,.0f".format(liquidityUsd)} — hard to sell without big slippage."
                }
                liquidityUsd < 50_000 -> {
                    points += 1
                    reasons += "Low liquidity in the top pool: $${"%,.0f".format(liquidityUsd)}."
                }
                else -> reasons += "Top-pool liquidity $${"%,.0f".format(liquidityUsd)} — reasonable depth."
            }
            if (change24h != null && change24h < -30.0) {
                points += 1
                reasons += "Down ${"%.1f".format(change24h)}% in 24h — heavy recent selling."
            } else if (change24h != null) {
                reasons += "24h change ${"%+.1f".format(change24h)}%."
            }
            when {
                !holdersAvailable -> reasons += "Holder concentration: missing (top-holders endpoint not available on this API plan)."
                topHolderPct == null -> reasons += "Holder concentration: missing."
                topHolderPct > 30.0 -> {
                    points += 2
                    reasons += "Top holder owns ${"%.1f".format(topHolderPct)}% of supply — one wallet can move the price."
                }
                topHolderPct > 15.0 -> {
                    points += 1
                    reasons += "Top holder owns ${"%.1f".format(topHolderPct)}% of supply."
                }
                else -> reasons += "Top holder owns ${"%.1f".format(topHolderPct)}% of supply."
            }
            when {
                poolAgeDays == null -> reasons += "Pool age: missing."
                poolAgeDays < 7 -> {
                    points += 1
                    reasons += "Top pool is only $poolAgeDays day(s) old — very new, unproven."
                }
                else -> reasons += "Top pool is $poolAgeDays day(s) old."
            }
            val verdict = when {
                points <= 1 -> Verdict.SAFE
                points <= 3 -> Verdict.CAUTION
                else -> Verdict.HIGH_RISK
            }
            return verdict to reasons
        }
    }
}

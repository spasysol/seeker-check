# Seeker Check — native Android token checker for Solana dApp Store

**Long Tail hackathon (CoinGecko API × Superteam) — Seeker Mobile Apps track.**
Built fresh 6 Dec 2026, during the hackathon window (1–15 Dec 2026).
Submit deadline: 15 Dec 2026 23:59 UTC (16 Dec 06:59 WIB). Results: 22 Dec 2026.

> **Native Android, not a wrapped web app.** Kotlin + Jetpack Compose, Gradle project.
> Built for the Solana dApp Store on Seeker.

**Installable APK: [seeker-check.apk](seeker-check.apk)** — 8,883,629 bytes (~8.5 MB), package `com.spasysol.seekercheck`, minSdk 26 / targetSdk 34, apksigner v2+v3 OK. Install: `adb install -r seeker-check.apk`.

## What it does

Paste a Solana token address and get a plain-language check before you ape:

- **Token check** — price (USD), 24h / 1h change, top-pool liquidity, total
  liquidity across pools, pool age, FDV, market cap, 24h volume, top holders.
- **Verdict: SAFE / CAUTION / HIGH RISK** — from documented rules (see below),
  with the reasons listed next to the real figures. Never a buy/sell
  recommendation. Missing data is shown as **"missing"** — never invented.
- **Watchlist** — save checked tokens on the device, refresh their prices.
- **Price alerts** — set an above/below USD threshold per token; alerts are
  stored locally and evaluated against live prices on refresh, with a
  "TRIGGERED" timestamp when the price crosses.
- **Wallet connect (read-only)** — Mobile Wallet Adapter 2.0: shows the
  connected wallet address. No signing, no transactions. If no MWA wallet is
  installed, the app says so plainly.

## Verdict rules (auditable)

Points add up from live CoinGecko figures:

| Signal | Rule |
|---|---|
| Top-pool liquidity < $10k | +2 pts |
| Top-pool liquidity < $50k | +1 pt |
| 24h change < −30% | +1 pt |
| Top holder > 30% of supply | +2 pts |
| Top holder > 15% of supply | +1 pt |
| Top pool younger than 7 days | +1 pt |

0–1 pts → **SAFE** · 2–3 → **CAUTION** · 4+ → **HIGH RISK**.
No price and no liquidity at all → **UNKNOWN — MISSING DATA**.

## How CoinGecko API is used

Every figure on the Check screen comes from the CoinGecko API
(Onchain / GeckoTerminal endpoints). Attribution is shown in the app
("Data: CoinGecko API").

| Endpoint | Used for |
|---|---|
| `GET /onchain/networks/solana/tokens/{address}` | Token name, symbol, decimals, total supply |
| `GET /onchain/networks/solana/tokens/{address}/pools` | Top pools: price, liquidity, pool age, FDV, volume, 24h change |
| `GET /onchain/networks/solana/tokens/{address}/info` | Project websites |
| `GET /onchain/networks/solana/tokens/{address}/top_holders` | Holder concentration (top 5) |
| `GET /onchain/simple/networks/solana/token_price` | Live USD price (watchlist + alerts refresh) |

- **Public API first (no key needed to start):** `https://api.coingecko.com/api/v3`
- **Pro API when a key is set:** `https://pro-api.coingecko.com/api/v3` with
  header `x-cg-pro-api-key`, via `BuildConfig.COINGECKO_API_KEY`.
- **Key finding, 6 Dec 2026:** CoinGecko's onchain endpoints now return **401
  without an API key**. The app detects that and tells the user plainly
  ("an API key is required — build with COINGECKO_API_KEY set") instead of
  showing a generic error or inventing data. The Analyst key (free for
  registered hackathon builders until 31 Dec 2026) was claimed 6 Dec 2026 and
  emailed to hitssolana@gmail.com.
- **Never put the key in the repo.** Pass it at build time only:
  `./gradlew assembleDebug -PcoingeckoApiKey=<key>` or env `COINGECKO_API_KEY=<key>`.

Each endpoint is fetched independently; if one fails (e.g. `top_holders` is
not on the public plan), only that section shows "missing".

## How Solana Mobile is used

- **Mobile Wallet Adapter 2.0** (`com.solanamobile:mobile-wallet-adapter-clientlib-ktx:2.0.0`,
  read-only `connect()`): the wallet card opens the MWA association flow and
  displays the authorised address (Base58). No transaction is built or signed.
- **dApp Store intent:** native Android app, min SDK 26, target SDK 34 —
  installable on Seeker / Saga and any Android phone with an MWA wallet
  (Phantom, Solflare, …). Token checks work without a wallet connected.
- All market data is Solana onchain data served by CoinGecko (pools, prices,
  holders on the Solana network).

## Screenshots

> **Honest note:** there was no Android phone or emulator on the build
> machine, so these are NOT screenshots from a device. Images 1–2 are UI
> mockups recreated from the real Compose source (`ui/Screens.kt`,
> `ui/WalletCard.kt`, `ui/Theme.kt` — dark ember theme, same texts and
> layout), with sample data clearly labelled in the image itself. Image 3
> is a frame from the demo video showing the verified APK facts. Install
> the APK to see the real UI.

![Check screen — UI mockup recreated from source, sample BONK data](screenshots/01-check-screen-mockup.png)
![Wallet card, connected — UI mockup recreated from source, sample address](screenshots/02-wallet-mockup.png)
![Built APK — verified facts (frame from the demo video)](screenshots/03-apk-verified.png)

## How to build

Requirements: **JDK 17**, **Android SDK** (platform 34, build-tools 34.0.0).

```bash
# 1. Point the project at your SDK: create local.properties with:
#    sdk.dir=/path/to/your/Android/sdk

# 2. Build the debug APK:
./gradlew assembleDebug

# 3. APK lands at:
#    app/build/outputs/apk/debug/app-debug.apk
```

### Build status (6 Dec 2026, verified)

**A debug APK was built and verified on the build VM:**
`seeker-check.apk` (repo root — a copy of `build-manual/app-debug.apk`) — **8,883,629 bytes (~8.5 MB)**, package
`com.spasysol.seekercheck`, minSdk 26 / targetSdk 34, launchable
`MainActivity`, two dex files. `apksigner verify`: **v2 + v3 signatures OK**.

It was produced by the manual pipeline `tools/build_manual.sh`
(aapt2 → kotlinc → R8 8.5.35 dex → zipalign → apksigner), because the
Gradle daemon cannot run in this sandbox: Java TCP is blocked
(`other_tcp` = Deny in Muse settings → Permissions → Direct network
protocols). On a normal machine, flip that setting to Ask and
`./gradlew assembleDebug` should work. Two quirks the manual pipeline
had to work around (documented in the script): build-tools 34.0.0's d8
(8.2.2-dev) NPEs on `lifecycle-livedata-core`'s `LiveData$1.class`
(fixed by using standalone R8 8.5.35), and KMP libraries ship duplicate
classes in legacy `-ktx` and newer `-jvm` jars (the script dedupes by
class, preferring `-jvm`).

With a CoinGecko Analyst/Pro key (recommended — onchain endpoints 401 without one):

```bash
COINGECKO_API_KEY=<key> ./gradlew assembleDebug
# or: ./gradlew assembleDebug -PcoingeckoApiKey=<key>
# (see .env.example for the variable; never commit a real key)
```

> ⚠️ **Warning — key handling vs the track rules.** A key passed at build
> time is compiled into `BuildConfig.COINGECKO_API_KEY` and therefore **ships
> inside the APK**, where anyone can extract it. The Seeker track explicitly
> forbids this ("Keep your API key out of the APK... Call Coingecko through
> a small proxy or backend you control"). The correct setup is a proxy /
> backend — **not implemented in this project yet**. The APK shipped in this
> repo was built **keyless** (`BuildConfig.COINGECKO_API_KEY` is empty), so
> it contains no key — but without a key the onchain endpoints return 401
> and the token check cannot run (see Known limits).

Install on a device / emulator:

```bash
adb install -r seeker-check.apk   # the APK in this repo (root)
# (or, after a Gradle build:) app/build/outputs/apk/debug/app-debug.apk
```

## Try it

(With a key set — the shipped keyless APK will show the 401 notice instead; see Known limits.)

Example tokens (tap "Try USDC" / "Try BONK" in the app):

- **USDC** — `EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v` (stablecoin, should read SAFE)
- **BONK** — `DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263` (volatile memecoin)

Then: save to Watchlist, add a price alert (e.g. BONK above $0.00005), and
hit "Refresh prices" / "Check now" to see alerts evaluate.

## Project layout

```
app/src/main/java/com/spasysol/seekercheck/
  MainActivity.kt            — Scaffold, bottom nav (Check / Watchlist / Alerts)
  data/CoinGeckoApi.kt       — Retrofit interface + DTOs (all fields nullable by design)
  data/TokenCheck.kt         — repository: parallel endpoint calls, verdict rules
  data/LocalStore.kt         — watchlist + alerts in DataStore (on-device only)
  wallet/WalletConnector.kt  — real MWA 2.0 connector (read-only connect/disconnect)
  wallet/Base58.kt           — Base58 encoder for wallet addresses
  ui/CheckViewModel.kt       — check / watchlist / alerts / wallet state
  ui/Screens.kt              — Check, Watchlist, Alerts screens
  ui/WalletCard.kt           — wallet connect card
  ui/Theme.kt                — dark ember theme (no purple), formatters
```

## Known limits (honest)

- Price alerts are evaluated **on refresh** (manual "Refresh prices" /
  "Check now"), not in the background — no WorkManager scheduler yet.
- Wallet connect needs a real device with an MWA wallet installed; on an
  emulator with no wallet it reports "No MWA wallet found" (correct behaviour).
- Without a CoinGecko API key, onchain endpoints return 401 and the check
  cannot run — build with the key (see above). **The APK shipped in this
  repo is keyless, so a judge installing it will hit this 401 on every
  check** — the app says so plainly instead of inventing data, but the
  core feature does not work until a key (or a proxy) is in place.
- **Not built from the official template.** The Seeker track requires
  starting from `npx solana-mobile@latest create`; this app was written
  from scratch in Kotlin + Jetpack Compose. The wallet code uses the real
  Mobile Wallet Adapter 2.0 client library, but the scaffold is not the
  official template — that cannot be fixed without a rewrite.
- **No sign flow (yet).** The track asks for a wallet flow that connects
  *and signs*. This app only connects (read-only `authorize`); it never
  signs a message or transaction. The wallet card is honest about that,
  but a judge running "the connect and sign flow" will find no sign step.
- **Demo video shows no wallet flow on a device.** The 3-minute video is a
  source + APK demo (no Android phone or emulator on the build machine);
  the track asks for the wallet flow on a Seeker, an Android device or an
  emulator with the Fake Wallet. Re-record on a real device if possible.

## Identity

- Builder: Spasysol — Superteam Earn [@spasysol](https://superteam.fun/earn/t/spasysol),
  GitHub [SpasySol](https://github.com/SpasySol), X [@Spacy_Sol](https://x.com/Spacy_Sol),
  email hitssolana@gmail.com.
- Data: CoinGecko API. Not financial advice — DYOR.

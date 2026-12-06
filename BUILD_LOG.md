# Seeker Check — build log

## Result (6 Dec 2026, ~15:40 WIB)

**Debug APK built and verified.**

- Path: `build-manual/app-debug.apk`
- Size: **8,883,629 bytes (~8.5 MB)**
- Package: `com.spasysol.seekercheck`, versionCode 1 / versionName 1.0
- minSdk 26 / targetSdk 34 / compileSdk 34
- Launchable activity: `com.spasysol.seekercheck.MainActivity`
- Dex: 2 files (`classes.dex` 16.3 MB, `classes2.dex` 7.9 MB uncompressed)
- `apksigner verify`: **v2 + v3 signatures OK** (v1 false — expected for this
  signer setup; v2/v3 are what Android 7+ checks)
- Clean rebuild of `tools/build_manual.sh` exits **0** and prints `BUILD OK`.

## Pipeline

`tools/build_manual.sh` (aapt2 compile → aapt2 link → kotlinc → R8 dex →
zip APK → zipalign → apksigner), with deps resolved by
`tools/resolve_deps.py` into `~/android/seeker-deps/` (128 artifacts:
79 AAR, 49 JAR; Compose BOM 2024.09.00).

Environment on this VM (all under `~/android/`): JDK Temurin 17.0.21.1+2,
Android SDK (platform android-34, build-tools 34.0.0), Gradle 8.7,
kotlinc 2.0.21, standalone R8 8.5.35.

## Why not `./gradlew assembleDebug`?

The Gradle daemon cannot run in this sandbox: **Java TCP is blocked**
(`other_tcp` = Deny in Muse settings → Permissions → Direct network
protocols). The daemon starts and listens, but the client receives the
sandbox stub's first byte ('m') instead of a Gradle message
("Unexpected type tag 109 found"). On a normal machine, flip that
setting to Ask and `./gradlew assembleDebug` should work — the Gradle
project itself is complete and standard (AGP 8.5.2, Kotlin 2.0.21).

## Two d8 blockers found and fixed in the manual pipeline

1. **build-tools 34.0.0's d8 (8.2.2-dev) NPEs** on
   `lifecycle-livedata-core`'s `LiveData$1.class`
   (`NullPointerException: Cannot invoke "String.length()"`), reproduced
   on the single jar in isolation. Fix: dex with standalone
   **R8 8.5.35** (the version AGP 8.5 uses), downloaded from Google Maven
   to `~/android/r8-8.5.35.jar`; the script downloads it if missing.
2. **Duplicate classes from KMP libraries**: the same class ships in both
   the legacy `-ktx` jar and the newer `-jvm` jar
   (e.g. `ArrayMapKt` in `collection-ktx:1.2.0` and
   `collection-jvm:1.4.0`); d8 fails on duplicates. Fix: the script builds
   filtered jars in `build-manual/dex-jars/`, keeping each class once,
   preferring `-jvm` variants, then newer versions. It also drops
   metadata-only jars (no `.class` files) and test-only frameworks
   (androidx.test, junit, mockito, byte-buddy, hamcrest, …).

Other notes: aapt2 link succeeds; kotlinc compiles clean. d8 prints
harmless warnings about invalid locals info in
`kotlinx-coroutines-core-jvm-1.8.1` (FlowKt builders compiled with an
older toolchain) — no effect on the build.

## Live API verification (6 Dec 2026, keyed path)

Via `~/workspace/custom-connectors/custom.coingecko/bin/coingecko.py`
(never prints the key):

- `/api/v3/ping` → `"(V3) To the Moon!"`
- SOL `So11111111111111111111111111111111111111112` → **$58.4573,
  +2.195% 24h**
- BONK pools live with the correct mint
  `DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263` (ends 263, not PB6),
  top pool "Bonk / SOL" $0.0000017674, FDV/market cap $155.5M, 24h +0.41%.
- USDC `EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v` → $1.0016, +0.156% 24h.

The app uses the same onchain endpoints and detects a 401 (no key)
with a plain message instead of inventing data. No key is stored in
the repo, files, or code — only via `BuildConfig.COINGECKO_API_KEY`
at build time.

## How to run

```bash
adb install -r build-manual/app-debug.apk
```

Then paste a Solana token address (try USDC or BONK — buttons in the
app). Wallet connect needs a real device with an MWA wallet installed;
without one it reports "No MWA wallet found".

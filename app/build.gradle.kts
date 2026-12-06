plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.spasysol.seekercheck"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.spasysol.seekercheck"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
        // CoinGecko API key (optional). Public api.coingecko.com needs no key.
        // When a Pro key is supplied (BuildConfig field below / env var),
        // the app switches to pro-api.coingecko.com with header x-cg-pro-api-key.
        // Never commit a real key: pass it via -PcoingeckoApiKey=... or env.
        val proKey: String = providers.gradleProperty("coingeckoApiKey")
            .orElse(providers.environmentVariable("COINGECKO_API_KEY"))
            .getOrElse("")
        buildConfigField("String", "COINGECKO_API_KEY", "\"$proKey\"")
        buildConfigField("boolean", "USE_PRO_API", "${proKey.isNotEmpty()}")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.7.8"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.5")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // CoinGecko API — Retrofit + OkHttp (public api.coingecko.com first).
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

    // Solana Mobile — Mobile Wallet Adapter 2.0 (read-only wallet connect).
    // Pinned to 2.0.0: compatible with Kotlin 1.9.x + AGP 8.5.x toolchain.
    implementation("com.solanamobile:mobile-wallet-adapter-clientlib-ktx:2.0.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}

package com.spasysol.seekercheck.wallet

import androidx.activity.ComponentActivity
import android.net.Uri
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import com.solana.mobilewalletadapter.clientlib.ConnectionIdentity
import com.solana.mobilewalletadapter.clientlib.MobileWalletAdapter
import com.solana.mobilewalletadapter.clientlib.TransactionResult

/** Result of a wallet-connect attempt. A failure is always reported as a
 *  failure — the app never shows a faked "connected" state. */
sealed class WalletConnectResult {
    data class Connected(val address: String) : WalletConnectResult()
    data object NoWalletFound : WalletConnectResult()
    data class Failed(val message: String) : WalletConnectResult()
}

interface WalletConnector {
    suspend fun connect(activity: ComponentActivity): WalletConnectResult
    suspend fun disconnect(activity: ComponentActivity): Boolean
}

/**
 * Real Mobile Wallet Adapter 2.0 connector (read-only: connect only, no
 * signing, no transactions). Uses `com.solanamobile:mobile-wallet-adapter-clientlib-ktx:2.0.0`.
 * On a device with no MWA wallet installed, connect() returns NoWalletFound
 * and the UI says so plainly. Requires a real Seeker / Android device with
 * an MWA wallet app — it cannot connect on an emulator with no wallet.
 */
class MwaWalletConnector : WalletConnector {
    private val walletAdapter = MobileWalletAdapter(
        connectionIdentity = ConnectionIdentity(
            identityUri = Uri.parse("https://seeker-check.spasysol.dev"),
            iconUri = Uri.parse("favicon.ico"),
            identityName = "Seeker Check",
        )
    )

    override suspend fun connect(activity: ComponentActivity): WalletConnectResult {
        return try {
            val sender = ActivityResultSender(activity)
            when (val result = walletAdapter.connect(sender)) {
                is TransactionResult.Success -> {
                    val account = result.authResult.accounts.firstOrNull()
                    val pubkey = account?.publicKey
                    if (pubkey == null || pubkey.isEmpty()) {
                        WalletConnectResult.Failed("Wallet connected but returned no address.")
                    } else {
                        WalletConnectResult.Connected(Base58.encode(pubkey))
                    }
                }
                is TransactionResult.NoWalletFound ->
                    WalletConnectResult.NoWalletFound
                is TransactionResult.Failure ->
                    WalletConnectResult.Failed(
                        result.e.message ?: "Wallet connection failed."
                    )
            }
        } catch (e: Exception) {
            WalletConnectResult.Failed(e.message ?: "Wallet connection failed.")
        }
    }

    override suspend fun disconnect(activity: ComponentActivity): Boolean {
        return try {
            val sender = ActivityResultSender(activity)
            when (walletAdapter.disconnect(sender)) {
                is TransactionResult.Success -> true
                else -> false
            }
        } catch (e: Exception) {
            false
        }
    }
}

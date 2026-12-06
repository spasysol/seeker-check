package com.spasysol.seekercheck.ui

import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Read-only wallet card. Connect uses Solana Mobile Wallet Adapter (MWA);
 *  no signing, no transactions. If no MWA wallet is installed, the app
 *  says so — it never pretends to be connected. */
@Composable
fun WalletCard(
    walletAddress: String?,
    message: String?,
    onConnect: (ComponentActivity) -> Unit,
    onDisconnect: (ComponentActivity) -> Unit,
) {
    val activity = LocalContext.current as? ComponentActivity
    Card(colors = CardDefaults.cardColors(containerColor = SurfaceLight)) {
        Column(Modifier.padding(16.dp)) {
            Text("Solana wallet (Mobile Wallet Adapter)", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            if (walletAddress != null) {
                Text("Connected: ${shortAddress(walletAddress)}", color = SafeGreen, fontWeight = FontWeight.Bold)
                Text(walletAddress, color = Muted)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { activity?.let(onDisconnect) },
                    enabled = activity != null,
                ) { Text("Disconnect") }
            } else {
                Text("Not connected. Token checks work without a wallet.", color = Muted)
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { activity?.let(onConnect) },
                    enabled = activity != null,
                    colors = ButtonDefaults.buttonColors(containerColor = Ember),
                ) { Text("Connect wallet") }
            }
            if (message != null) {
                Spacer(Modifier.height(8.dp))
                Text(message, color = CautionAmber)
            }
        }
    }
}

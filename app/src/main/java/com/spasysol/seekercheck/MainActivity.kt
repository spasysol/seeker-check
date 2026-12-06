package com.spasysol.seekercheck

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.lifecycle.viewmodel.compose.viewModel
import com.spasysol.seekercheck.data.LocalStore
import com.spasysol.seekercheck.ui.AlertsScreen
import com.spasysol.seekercheck.ui.CheckScreen
import com.spasysol.seekercheck.ui.CheckViewModel
import com.spasysol.seekercheck.ui.Ember
import com.spasysol.seekercheck.ui.SeekerCheckTheme
import com.spasysol.seekercheck.ui.WatchlistScreen

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = LocalStore(this)
        setContent {
            SeekerCheckTheme {
                val vm: CheckViewModel = viewModel(factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                        return CheckViewModel(store = store) as T
                    }
                })
                var tab by remember { mutableIntStateOf(0) }
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text("Seeker Check") },
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = Ember),
                        )
                    },
                    bottomBar = {
                        NavigationBar(containerColor = com.spasysol.seekercheck.ui.SurfaceDark) {
                            val items = listOf(
                                Triple("Check", Icons.Filled.Search, 0),
                                Triple("Watchlist", Icons.Filled.Star, 1),
                                Triple("Alerts", Icons.Filled.Notifications, 2),
                            )
                            items.forEach { (label, icon, index) ->
                                NavigationBarItem(
                                    selected = tab == index,
                                    onClick = { tab = index },
                                    icon = { Icon(icon as ImageVector, contentDescription = label) },
                                    label = { Text(label) },
                                    colors = NavigationBarItemDefaults.colors(selectedIconColor = Ember),
                                )
                            }
                        }
                    },
                ) { padding ->
                    val modifier = Modifier.padding(padding)
                    androidx.compose.foundation.layout.Box(modifier) {
                        when (tab) {
                            0 -> CheckScreen(vm = vm, onOpenWatchlist = { tab = 1 })
                            1 -> WatchlistScreen(vm = vm, onSelect = { address ->
                                vm.setAddress(address)
                                vm.check(address)
                                tab = 0
                            })
                            2 -> AlertsScreen(vm = vm)
                        }
                    }
                }
            }
        }
    }
}

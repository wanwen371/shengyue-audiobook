package com.shengyue.audiobook.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.shengyue.audiobook.AudiobookApp
import com.shengyue.audiobook.playback.PlayerUiState
import com.shengyue.audiobook.ui.library.LibraryScreen
import com.shengyue.audiobook.ui.library.LibraryViewModel
import com.shengyue.audiobook.ui.player.PlayerScreen
import com.shengyue.audiobook.ui.player.PlayerViewModel
import com.shengyue.audiobook.ui.settings.SettingsScreen
import com.shengyue.audiobook.ui.settings.SettingsViewModel
import com.shengyue.audiobook.ui.theme.ShengYueTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val container get() = (application as AudiobookApp).container
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        lifecycleScope.launch { runCatching { container.player.connect() } }

        setContent {
            val theme by container.settings.theme.collectAsStateWithLifecycle(initialValue = "system")
            val dynamic by container.settings.dynamicColor.collectAsStateWithLifecycle(initialValue = false)
            ShengYueTheme(theme = theme, dynamicColor = dynamic) {
                val nav = rememberNavController()
                val playerState: PlayerUiState by container.player.state.collectAsStateWithLifecycle()
                NavHost(navController = nav, startDestination = "library") {
                    composable("library") {
                        val vm: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory(container))
                        val state by vm.state.collectAsStateWithLifecycle()
                        LibraryScreen(
                            state = state,
                            playerState = playerState,
                            onOpenBook = { book -> nav.navigate("player/${book.id}") },
                            onOpenPlayer = { if (playerState.bookId != 0L) nav.navigate("player/${playerState.bookId}") },
                            onPlayPause = { container.player.playPause() },
                            onSettings = { nav.navigate("settings") },
                            onImportRoot = vm::importRoot,
                            onScan = vm::scan,
                            onQuery = vm::setQuery,
                            onTab = vm::setTab,
                            onMarkState = vm::markState,
                            onDeleteBook = vm::deleteBook,
                        )
                    }
                    composable("settings") {
                        val vm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory(container))
                        SettingsScreen(viewModel = vm, onBack = { nav.popBackStack() })
                    }
                    composable(
                        route = "player/{bookId}",
                        arguments = listOf(navArgument("bookId") { type = NavType.LongType }),
                    ) { entry ->
                        val bookId = entry.arguments?.getLong("bookId") ?: 0L
                        val vm: PlayerViewModel = viewModel(
                            key = "player-$bookId",
                            factory = PlayerViewModel.Factory(container, bookId),
                        )
                        val state by vm.state.collectAsStateWithLifecycle()
                        PlayerScreen(
                            viewModel = vm,
                            state = state,
                            playerState = playerState,
                            player = container.player,
                            onBack = { nav.popBackStack() },
                            onOpenSettings = { nav.navigate("settings") },
                        )
                    }
                }
            }
        }
    }
}


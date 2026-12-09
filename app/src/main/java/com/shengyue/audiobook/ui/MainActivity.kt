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
                // 导航去重：快速双击书卡会连续 navigate 出两个 player/{bookId} 目的地，
                // 每个目的地各建一个 PlayerViewModel 并触发 playBook，导致两次起播/从头重启。
                // 注意 NavDestination.route 是“路由模板”（player/{bookId}）而非已填充路径，
                // 且 NavDestination.arguments 只是参数声明；实参在 NavBackStackEntry.arguments 上，
                // 所以必须同时比对模板与栈顶条目的 bookId 实参。
                val openPlayerRoute: (Long) -> Unit = { id ->
                    val entry = nav.currentBackStackEntry
                    val alreadyThere = entry?.destination?.route == "player/{bookId}" &&
                        entry.arguments?.getLong("bookId") == id
                    if (!alreadyThere) nav.navigate("player/$id") { launchSingleTop = true }
                }
                NavHost(navController = nav, startDestination = "library") {
                    composable("library") {
                        val vm: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory(container))
                        val state by vm.state.collectAsStateWithLifecycle()
                        LibraryScreen(
                            state = state,
                            importStateFlow = vm.importState,
                            playerState = playerState,
                            // 双击书卡：同一个 bookId 已在栈顶时直接忽略，其余情况仍加 launchSingleTop 兜底。
                            onOpenBook = { book -> openPlayerRoute(book.id) },
                            onOpenPlayer = { if (playerState.bookId != 0L) openPlayerRoute(playerState.bookId) },
                            onPlayPause = { container.player.playPause() },
                            // 连点设置同样会叠栈，产生多个 Settings 目的地。
                            onSettings = { nav.navigate("settings") { launchSingleTop = true } },
                            onImportRoot = vm::importRoot,
                            onRemoveRoot = vm::removeRoot,
                            onOpenImport = vm::openImport,
                            onCloseImport = vm::closeImport,
                            onScan = vm::scan,
                            onCancelImport = vm::cancelImport,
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
                            // 连点设置同样会叠栈，产生多个 Settings 目的地。
                            onOpenSettings = { nav.navigate("settings") { launchSingleTop = true } },
                        )
                    }
                }
            }
        }
    }
}


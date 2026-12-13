package com.shengyue.audiobook.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.shengyue.audiobook.AudiobookApp
import com.shengyue.audiobook.data.db.BookState
import com.shengyue.audiobook.playback.PlayerUiState
import com.shengyue.audiobook.ui.library.LibraryScreen
import com.shengyue.audiobook.ui.library.LibraryViewModel
import com.shengyue.audiobook.ui.player.PlayerScreen
import com.shengyue.audiobook.ui.player.PlayerViewModel
import com.shengyue.audiobook.ui.settings.SettingsScreen
import com.shengyue.audiobook.ui.settings.SettingsViewModel
import com.shengyue.audiobook.ui.stats.StatsScreen
import com.shengyue.audiobook.ui.stats.StatsViewModel
import com.shengyue.audiobook.ui.theme.ShengYueTheme
import com.shengyue.audiobook.widget.PlayerWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class TopTab { LIBRARY, PLAYER, STATS, SETTINGS }

class MainActivity : ComponentActivity() {
    private val container get() = (application as AudiobookApp).container
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private var notificationPermissionRequested = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        notificationPermissionRequested = savedInstanceState?.getBoolean(KEY_NOTIFICATION_ASKED) ?: false
        enableEdgeToEdge()
        lifecycleScope.launch { connectPlayerWithRetry() }

        setContent {
            val theme by container.settings.theme.collectAsStateWithLifecycle(initialValue = "system")
            val dynamic by container.settings.dynamicColor.collectAsStateWithLifecycle(initialValue = false)

            val darkTheme = when (theme) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            }
            LaunchedEffect(darkTheme) {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }

            ShengYueTheme(theme = theme, dynamicColor = dynamic) {
                val nav = rememberNavController()
                val playerState: PlayerUiState by container.player.state.collectAsStateWithLifecycle()
                val allBooks by container.library.books.collectAsStateWithLifecycle(initialValue = emptyList())
                val fallbackBookId = remember(allBooks) {
                    (allBooks.firstOrNull { it.state == BookState.STARTED } ?: allBooks.firstOrNull())?.id ?: 0L
                }

                LaunchedEffect(playerState.playing) {
                    if (playerState.playing) requestNotificationPermissionIfNeeded()
                }

                LaunchedEffect(playerState.playing, playerState.title, playerState.bookTitle) {
                    PlayerWidgetProvider.refresh(this@MainActivity)
                }

                val keepScreenOn by container.settings.keepScreenOn.collectAsStateWithLifecycle(initialValue = false)
                LaunchedEffect(keepScreenOn, playerState.playing) {
                    if (keepScreenOn && playerState.playing) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                val backStackEntry by nav.currentBackStackEntryAsState()
                val currentRoute = backStackEntry?.destination?.route
                val currentTab = when {
                    currentRoute == "library" -> TopTab.LIBRARY
                    currentRoute == "stats" -> TopTab.STATS
                    currentRoute == "settings" -> TopTab.SETTINGS
                    currentRoute == "player/{bookId}" || currentRoute == "player_empty" -> TopTab.PLAYER
                    else -> TopTab.LIBRARY
                }

                val openPlayerRoute: (Long) -> Unit = remember(nav, backStackEntry) {
                    { id: Long ->
                        val entry = backStackEntry
                        val alreadyThere = entry?.destination?.route == "player/{bookId}" &&
                            entry.arguments?.getLong("bookId") == id
                        if (!alreadyThere) nav.navigate("player/$id") { launchSingleTop = true }
                    }
                }

                val navigateTab: (TopTab) -> Unit = remember(nav, playerState.bookId, fallbackBookId, currentRoute) {
                    { tab ->
                        when (tab) {
                            TopTab.LIBRARY -> {
                                if (currentRoute != "library") {
                                    nav.navigate("library") {
                                        popUpTo("library") { inclusive = false }
                                        launchSingleTop = true
                                    }
                                }
                            }
                            TopTab.PLAYER -> {
                                val targetId = if (playerState.bookId != 0L) playerState.bookId else fallbackBookId
                                if (targetId != 0L) {
                                    openPlayerRoute(targetId)
                                } else if (currentRoute != "player_empty") {
                                    nav.navigate("player_empty") { launchSingleTop = true }
                                }
                            }
                            TopTab.STATS -> {
                                if (currentRoute != "stats") {
                                    nav.navigate("stats") { launchSingleTop = true }
                                }
                            }
                            TopTab.SETTINGS -> {
                                if (currentRoute != "settings") {
                                    nav.navigate("settings") { launchSingleTop = true }
                                }
                            }
                        }
                    }
                }

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    bottomBar = {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            ShengYueBottomCapsule(
                                current = currentTab,
                                onSelect = navigateTab,
                            )
                        }
                    },
                ) { innerPadding ->
                    NavHost(
                        navController = nav,
                        startDestination = "library",
                        modifier = Modifier.padding(innerPadding),
                    ) {
                        composable("library") {
                            val vm: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory(container))
                            val state by vm.state.collectAsStateWithLifecycle()
                            LibraryScreen(
                                state = state,
                                importStateFlow = vm.importState,
                                playerState = playerState,
                                onOpenBook = { book -> openPlayerRoute(book.id) },
                                onOpenPlayer = {
                                    val targetId = if (playerState.bookId != 0L) playerState.bookId else fallbackBookId
                                    if (targetId != 0L) openPlayerRoute(targetId)
                                },
                                onPlayPause = { container.player.playPause() },
                                onSettings = { navigateTab(TopTab.SETTINGS) },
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
                        composable("stats") {
                            val vm: StatsViewModel = viewModel(factory = StatsViewModel.Factory(container))
                            val statsState by vm.state.collectAsStateWithLifecycle()
                            StatsScreen(
                                state = statsState,
                                onClearStats = vm::clearStats,
                            )
                        }
                        composable("settings") {
                            val vm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory(container))
                            SettingsScreen(viewModel = vm, onBack = { nav.popBackStack() })
                        }
                        composable("player_empty") {
                            EmptyPlayerScreen(onGoLibrary = { navigateTab(TopTab.LIBRARY) })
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
                                onOpenSettings = { navigateTab(TopTab.SETTINGS) },
                            )
                        }
                    }

                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_NOTIFICATION_ASKED, notificationPermissionRequested)
    }

    private suspend fun connectPlayerWithRetry() {
        val backoff = longArrayOf(500, 1_000, 2_000)
        var attempt = 0
        while (true) {
            val ok = try {
                container.player.connect()
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("MainActivity", "MediaController 连接失败（第 ${attempt + 1} 次）", error)
                false
            }
            if (ok) return
            if (attempt >= backoff.size) {
                Log.w("MainActivity", "MediaController 重试次数用尽，播放控制暂不可用")
                return
            }
            delay(backoff[attempt])
            attempt++
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        if (notificationPermissionRequested) return
        notificationPermissionRequested = true
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private companion object {
        const val KEY_NOTIFICATION_ASKED = "notification_permission_requested"
    }
}

/**
 * Floating frosted-glass bottom capsule navigation (书库 / 在听 / 统计 / 设置).
 */
@Composable
private fun ShengYueBottomCapsule(
    current: TopTab,
    onSelect: (TopTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val glassColor = if (dark) {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
    } else {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
    }
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = glassColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = if (dark) 0.dp else 8.dp,
        modifier = modifier.widthIn(max = 460.dp).fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CapsuleNavItem(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.GridView,
                label = "书库",
                selected = current == TopTab.LIBRARY,
                onClick = { onSelect(TopTab.LIBRARY) },
            )
            CapsuleNavItem(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.MusicNote,
                label = "在听",
                selected = current == TopTab.PLAYER,
                onClick = { onSelect(TopTab.PLAYER) },
            )
            CapsuleNavItem(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.BarChart,
                label = "统计",
                selected = current == TopTab.STATS,
                onClick = { onSelect(TopTab.STATS) },
            )
            CapsuleNavItem(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Tune,
                label = "设置",
                selected = current == TopTab.SETTINGS,
                onClick = { onSelect(TopTab.SETTINGS) },
            )
        }
    }
}

@Composable
private fun CapsuleNavItem(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0f)
    val fg = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = fg, maxLines = 1)
    }
}

@Composable
private fun EmptyPlayerScreen(onGoLibrary: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("暂无正在收听的书", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                "从书库选择一本书或导入本地有声书文件夹，即可开始收听。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = onGoLibrary) {
                Text("前往书库")
            }
        }
    }
}

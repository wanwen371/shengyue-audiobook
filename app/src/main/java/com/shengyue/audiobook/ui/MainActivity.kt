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
import com.shengyue.audiobook.ui.theme.OnyxTokens
import com.shengyue.audiobook.ui.theme.OnyxCapsuleButton
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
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
                    containerColor = OnyxTokens.Page,
                ) { innerPadding ->
                    Box(Modifier.fillMaxSize()) {
                    NavHost(
                        navController = nav,
                        startDestination = "library",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = innerPadding.calculateTopPadding()),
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

                        // 144dp fade from transparent to pure black behind the floating Tab Capsule
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(OnyxTokens.BottomFadeHeight)
                                .background(
                                    Brush.verticalGradient(
                                        0.0f to Color.Transparent,
                                        0.5f to OnyxTokens.Page,
                                        1.0f to OnyxTokens.Page,
                                    ),
                                ),
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            ShengYueBottomCapsule(
                                current = currentTab,
                                onSelect = navigateTab,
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
 * Onyx Chapters floating **Tab Capsule** (`#17171A`, 6dp padding, 1dp white-8% edge).
 * Selected slot uses `#3D3C41` capsule fill + white glyph. Zero shadow, zero blur.
 */
@Composable
private fun ShengYueBottomCapsule(
    current: TopTab,
    onSelect: (TopTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = OnyxTokens.Sheet,
        border = BorderStroke(1.dp, OnyxTokens.CapsuleEdge),
        shadowElevation = 0.dp,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CapsuleNavItem(
                icon = Icons.Rounded.GridView,
                label = "书库",
                selected = current == TopTab.LIBRARY,
                onClick = { onSelect(TopTab.LIBRARY) },
            )
            CapsuleNavItem(
                icon = Icons.Rounded.MusicNote,
                label = "在听",
                selected = current == TopTab.PLAYER,
                onClick = { onSelect(TopTab.PLAYER) },
            )
            CapsuleNavItem(
                icon = Icons.Rounded.BarChart,
                label = "统计",
                selected = current == TopTab.STATS,
                onClick = { onSelect(TopTab.STATS) },
            )
            CapsuleNavItem(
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
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (selected) OnyxTokens.Lift else Color.Transparent
    val fg = if (selected) OnyxTokens.Ink else OnyxTokens.Ink3
    Column(
        modifier = Modifier
            .widthIn(min = 58.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(18.dp))
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            color = fg,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    }
}

@Composable
private fun EmptyPlayerScreen(onGoLibrary: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OnyxTokens.Page)
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("暂无正在收听的书", style = MaterialTheme.typography.titleLarge, color = OnyxTokens.Ink)
            Spacer(Modifier.height(8.dp))
            Text(
                "从书库选择一本书或导入本地有声书文件夹，即可开始收听。",
                style = MaterialTheme.typography.bodySmall,
                color = OnyxTokens.Ink3,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(22.dp))
            OnyxCapsuleButton(text = "前往书库", onClick = onGoLibrary)
        }
    }
}

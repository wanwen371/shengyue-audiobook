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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import com.shengyue.audiobook.playback.PlayerUiState
import com.shengyue.audiobook.ui.library.LibraryScreen
import com.shengyue.audiobook.ui.library.LibraryViewModel
import com.shengyue.audiobook.ui.player.PlayerScreen
import com.shengyue.audiobook.ui.player.PlayerViewModel
import com.shengyue.audiobook.ui.settings.SettingsScreen
import com.shengyue.audiobook.ui.settings.SettingsViewModel
import com.shengyue.audiobook.ui.theme.ShengYueTheme
import com.shengyue.audiobook.widget.PlayerWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val container get() = (application as AudiobookApp).container
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    /** 只请求一次：用户拒绝后再反复弹窗会被系统直接静默，还平白打扰人。 */
    private var notificationPermissionRequested = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 横竖屏切换 / 分屏会重建 Activity。这个标志位原先只是个普通字段，
        // 重建后归 false，正在播放时会在旋转后再次弹一次通知权限请求——
        // 而弹窗说明里的「只请求一次」正是要避免这个。
        notificationPermissionRequested = savedInstanceState?.getBoolean(KEY_NOTIFICATION_ASKED) ?: false
        enableEdgeToEdge()
        lifecycleScope.launch { connectPlayerWithRetry() }

        setContent {
            val theme by container.settings.theme.collectAsStateWithLifecycle(initialValue = "system")
            val dynamic by container.settings.dynamicColor.collectAsStateWithLifecycle(initialValue = false)

            // 系统栏图标的明暗必须跟随「用户选择的主题」，而不是资源限定符（即系统深浅模式）。
            // 无参 enableEdgeToEdge() 只能按 uiMode 决定图标明暗：用户在浅色系统里选「深色」时，
            // 状态栏的时钟与电量会是深色、压在深色背景上，等同于不可见；反向同理。
            // （缺陷台账 B-11；themes.xml 的 windowLightStatusBar 是资源限定符，改不了这一点。）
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

                // Android 13+ 的通知权限不再在 onCreate 里无条件弹：
                // 用户刚装好 App、还没导入任何书就被要「通知」权限，拒掉之后通知栏/锁屏/蓝牙
                // 的播放控制全不可用，而用户完全不知道那个弹窗和播放有关。
                // 改成「首次真正开始播放时」请求，此时上下文清楚，授予率也高得多。
                LaunchedEffect(playerState.playing) {
                    if (playerState.playing) requestNotificationPermissionIfNeeded()
                }

                // 把播放状态同步给桌面小组件。
                // PlayerWidgetProvider.refresh 之前完全没有调用点，小组件永远停在初始布局：
                // 标题恒为「声阅有声书」、图标恒为「播放」，暂停后也不会变。
                // 只在真正变化的字段上触发，避免每 400ms 的位置更新也去刷一次 RemoteViews。
                LaunchedEffect(playerState.playing, playerState.title, playerState.bookTitle) {
                    PlayerWidgetProvider.refresh(this@MainActivity)
                }

                // 「保持屏幕常亮」设置真正落地的地方。
                // 之前 SettingsRepository 里有 keepScreenOn 字段、设置页却没有对应开关，
                // 因为没有任何代码消费它——摆出来就是一个点了没反应的死开关。
                // 放在 Activity 的 window 上而不是播放页里：播放页在分栏/返回时会被重建，
                // 而 window flag 属于 Activity，生命周期与「正在播放」对齐更稳。
                val keepScreenOn by container.settings.keepScreenOn.collectAsStateWithLifecycle(initialValue = false)
                LaunchedEffect(keepScreenOn, playerState.playing) {
                    if (keepScreenOn && playerState.playing) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                // 导航去重：快速双击书卡会连续 navigate 出两个 player/{bookId} 目的地，
                // 每个目的地各建一个 PlayerViewModel 并触发 playBook，听感就是「从头又播一遍」。
                //
                // 这里用 currentBackStackEntryAsState 而不是 nav.currentBackStackEntry：
                // 后者在 NavHost 首次组合之前是 null（点击回调可能早于首帧），拿到 null 时
                // 去重直接失效，一次双击仍会压两个目的地。组合内的 state 与 NavHost 的
                // back stack 同源，且首帧就有值。
                val backStackEntry by nav.currentBackStackEntryAsState()
                val openPlayerRoute: (Long) -> Unit = remember(nav, backStackEntry) {
                    { id: Long ->
                        // NavDestination.route 返回的是「路由模板」player/{bookId}，不是填充后的
                        // player/5；参数声明在 destination.arguments 上，实参在
                        // NavBackStackEntry.arguments 上。两者都要比，少比一个去重就恒不生效。
                        val entry = backStackEntry
                        val alreadyThere = entry?.destination?.route == "player/{bookId}" &&
                            entry.arguments?.getLong("bookId") == id
                        if (!alreadyThere) nav.navigate("player/$id") { launchSingleTop = true }
                    }
                }

                NavHost(navController = nav, startDestination = "library") {
                    composable("library") {
                        val vm: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory(container))
                        val state by vm.state.collectAsStateWithLifecycle()
                        LibraryScreen(
                            state = state,
                            importStateFlow = vm.importState,
                            playerState = playerState,
                            onOpenBook = { book -> openPlayerRoute(book.id) },
                            onOpenPlayer = { if (playerState.bookId != 0L) openPlayerRoute(playerState.bookId) },
                            onPlayPause = { container.player.playPause() },
                            // 连点设置同样会叠栈，产生多个 Settings 目的地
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
                        // 每本书一个 ViewModel：切书时自动起播的「一次性门闩」才不会互相污染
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
                            onOpenSettings = { nav.navigate("settings") { launchSingleTop = true } },
                        )
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_NOTIFICATION_ASKED, notificationPermissionRequested)
    }

    /**
     * 连接 MediaController，失败时退避重试。
     *
     * 原来写的是 `runCatching { connect() }`：服务尚未就绪、绑定超时都会被静默吞掉，
     * UI 永远停在「未连接」，点播放毫无反应，也没有任何提示。
     * 现在失败会记日志并按 0.5s / 1s / 2s 退避重试。
     *
     * 注意不能用 runCatching 包住 suspend 调用：它会把 CancellationException 一起吞掉，
     * Activity 销毁后协程还会继续跑（踩坑记录「runCatching 吞取消信号」）。
     */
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

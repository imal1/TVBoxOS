package com.github.tvbox.osc.ui.compose

import android.app.ActivityManager
import android.content.Intent
import androidx.compose.runtime.remember
import com.github.tvbox.osc.data.StartupState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.data.RoomAccess
import com.github.tvbox.osc.ui.compose.components.TvErrorStateView
import com.github.tvbox.osc.ui.compose.components.TvLoadingStateView
import android.os.Bundle
import android.view.WindowInsets
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.doOnAttach
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.event.ServerEvent
import com.github.tvbox.osc.server.ControlManager
import com.github.tvbox.osc.ui.compose.category.CategoryScreen
import com.github.tvbox.osc.ui.compose.detail.DetailMetadata
import com.github.tvbox.osc.ui.compose.detail.DetailScreen
import com.github.tvbox.osc.ui.compose.focus.FocusAnchorCoordinator
import com.github.tvbox.osc.ui.compose.home.HomeScreen
import com.github.tvbox.osc.ui.compose.nav.LegacyBridgeNavigator
import com.github.tvbox.osc.ui.compose.nav.TvInternalCommandBus
import com.github.tvbox.osc.ui.compose.nav.TvPersonalTab
import com.github.tvbox.osc.ui.compose.nav.TvRoutes
import com.github.tvbox.osc.ui.compose.personal.PersonalScreen
import com.github.tvbox.osc.ui.compose.personal.PersonalTab
import com.github.tvbox.osc.ui.compose.search.SearchScreen
import com.github.tvbox.osc.ui.compose.settings.SettingsRestores
import com.github.tvbox.osc.ui.compose.settings.SettingsScreen
import com.github.tvbox.osc.ui.compose.theme.HawkTvMaterialPreferenceStore
import com.github.tvbox.osc.ui.compose.theme.TvDeviceMaterialCapabilities
import com.github.tvbox.osc.ui.compose.theme.TvMaterialBinding
import com.github.tvbox.osc.ui.compose.theme.TvMaterialController
import com.github.tvbox.osc.ui.compose.theme.TvMaterialMode
import com.github.tvbox.osc.ui.compose.theme.TvMaterialState
import com.github.tvbox.osc.ui.compose.theme.TvTheme
import com.github.tvbox.osc.util.AppManager
import com.lzy.okgo.OkGo
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode

/**
 * Sole MAIN/LAUNCHER & LEANBACK_LAUNCHER Activity for TVBoxOS_O Compose for TV.
 * Hosts all 8 TV navigation screens and launches standalone PlayActivity / LivePlayActivity.
 * Rejects untrusted external Intent extras for internal commands; internal LAN search, push,
 * and config drafts travel strictly via the in-process TvInternalCommandBus.
 */
class TvMainActivity : ComponentActivity() {

    private val focusCoordinator = FocusAnchorCoordinator()
    private lateinit var materialController: TvMaterialController
    private var materialState by mutableStateOf<TvMaterialState?>(null)
    private var resumeSignal by mutableIntStateOf(0)
    private var configReloadSignal by mutableIntStateOf(0)
    private var useCacheConfig by mutableStateOf(false)
    private var currentRouteKey: String = TvRoutes.HOME
    private var lastExitBackPressMs: Long = 0L
    private var isResumedInForeground: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getStringArrayList(KEY_SAVED_FOCUS_ANCHORS)?.let { saved ->
            focusCoordinator.importSavedState(saved)
        }
        if (awaitStartup(this)) return
        AppManager.getInstance().addActivity(this)
        EventBus.getDefault().register(this)
        ControlManager.get().startServer()

        SingletonImageLoader.setSafe { context ->
            val imageClient = OkGo.getInstance().okHttpClient.newBuilder()
                .addNetworkInterceptor { chain ->
                    val request = chain.request()
                    if (!request.url.host.endsWith(".doubanio.com")) {
                        return@addNetworkInterceptor chain.proceed(request)
                    }
                    val posterRequest = request.newBuilder()
                    if (request.header("Referer") == null) {
                        posterRequest.header("Referer", "https://movie.douban.com/")
                    }
                    if (request.header("User-Agent")?.startsWith("okhttp/") == true) {
                        posterRequest.header("User-Agent", "TVBoxOS (Android TV)")
                    }
                    chain.proceed(posterRequest.build())
                }
                .build()
            ImageLoader.Builder(context)
                .components {
                    add(OkHttpNetworkFetcherFactory(callFactory = { imageClient }))
                }
                .build()
        }

        val initialCapabilities = readDeviceCapabilities(windowHardwareAccelerated = window.decorView.isHardwareAccelerated)
        materialController = TvMaterialController(HawkTvMaterialPreferenceStore, initialCapabilities)
        materialState = materialController.currentState()

        window.decorView.doOnAttach { view ->
            view.windowInsetsController?.hide(WindowInsets.Type.systemBars())
            val attachedCaps = readDeviceCapabilities(windowHardwareAccelerated = view.isHardwareAccelerated)
            materialState = materialController.reload(attachedCaps)
        }

        setContent {
            val pending by RoomAccess.recoveryPending.collectAsState()
            val startup by App.getInstance().startup.state.collectAsState()
            if (pending || startup != StartupState.Ready) {
                RecoveryScreen(startup)
                return@setContent
            }
            val restoreGeneration by SettingsRestores.shared.generation.collectAsState()
            LaunchedEffect(restoreGeneration) {
                if (restoreGeneration > 0) {
                    val caps = readDeviceCapabilities(windowHardwareAccelerated = window.decorView.isHardwareAccelerated)
                    materialState = materialController.reload(caps)
                }
            }
            val activeMaterialState = materialState ?: materialController.currentState()
            val binding = TvMaterialBinding(
                state = activeMaterialState,
                onSelectMode = { mode: TvMaterialMode ->
                    materialState = materialController.select(mode)
                },
            )

            TvTheme(materialBinding = binding) {
                val navController = rememberNavController()

                // Observe in-process LAN push_agent URL commands (already scheme/length validated)
                val pushCmd by TvInternalCommandBus.pushUrl.collectAsState()
                LaunchedEffect(pushCmd?.seq) {
                    val cmd = pushCmd ?: return@LaunchedEffect
                    val url = TvInternalCommandBus.consumePushUrl(cmd.seq) ?: return@LaunchedEffect
                    if (ApiConfig.get().getSource("push_agent") != null) {
                        navController.navigate(TvRoutes.detail("push_agent", url))
                    } else {
                        Toast.makeText(
                            this@TvMainActivity,
                            "当前配置未包含 push_agent 推送源，无法解析推送链接",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }

                // Observe in-process LAN remote search commands (from non-exported SearchReceiver)
                val searchCmd by TvInternalCommandBus.remoteSearch.collectAsState()
                LaunchedEffect(searchCmd?.seq) {
                    val cmd = searchCmd ?: return@LaunchedEffect
                    val keyword = TvInternalCommandBus.consumeRemoteSearch(cmd.seq) ?: return@LaunchedEffect
                    if (navController.currentDestination?.route == TvRoutes.SEARCH_PATTERN) {
                        EventBus.getDefault().post(ServerEvent(ServerEvent.SERVER_SEARCH, keyword))
                    } else {
                        navController.navigate(TvRoutes.search(keyword))
                    }
                }

                // Observe in-process LAN config URL draft commands: route to Settings ConfigUrl modal
                // for explicit user confirmation instead of silently overwriting Hawk.
                val configDraftCmd by TvInternalCommandBus.configDraft.collectAsState()
                LaunchedEffect(configDraftCmd?.seq) {
                    val cmd = configDraftCmd ?: return@LaunchedEffect
                    TvInternalCommandBus.consumeConfigDraftEvent(cmd.seq) ?: return@LaunchedEffect
                    if (navController.currentDestination?.route != TvRoutes.SETTINGS) {
                        navController.navigate(TvRoutes.SETTINGS)
                    } else {
                        resumeSignal++
                    }
                }

                fun openCardDetail(card: DetailMetadata) {
                    navController.navigate(TvRoutes.detail(card.sourceKey, card.vodId))
                    navController.currentBackStackEntry?.savedStateHandle?.set(TvRoutes.CARD_METADATA, card)
                }

                fun popBackWithFocusRestore() {
                    val previousId = navController.previousBackStackEntry?.id
                    if (previousId != null) {
                        focusCoordinator.beginRestore(previousId)
                    }
                    navController.popBackStack()
                }

                fun returnHomeAndReloadConfig() {
                    useCacheConfig = false
                    configReloadSignal++
                    val homeEntry = runCatching { navController.getBackStackEntry(TvRoutes.HOME) }.getOrNull()
                    if (homeEntry != null) {
                        focusCoordinator.beginRestore(homeEntry.id)
                    }
                    val popped = navController.popBackStack(TvRoutes.HOME, inclusive = false)
                    if (!popped) {
                        navController.navigate(TvRoutes.HOME) {
                            launchSingleTop = true
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = TvRoutes.HOME,
                ) {
                    composable(TvRoutes.HOME) { entry ->
                        BindBackStackFocusCleanup(entry, focusCoordinator)
                        val entryKey = entry.id
                        currentRouteKey = entryKey

                        BackHandler {
                            val now = System.currentTimeMillis()
                            if (now - lastExitBackPressMs < 2_000L) {
                                finish()
                            } else {
                                lastExitBackPressMs = now
                                Toast.makeText(this@TvMainActivity, "再按一次返回键退出应用", Toast.LENGTH_SHORT).show()
                            }
                        }

                        HomeScreen(
                            routeKey = entryKey,
                            useCacheConfig = useCacheConfig,
                            configReloadSignal = configReloadSignal + restoreGeneration,
                            resumeSignal = resumeSignal,
                            focusCoordinator = focusCoordinator,
                            onOpenCategory = { typeId, typeName ->
                                navController.navigate(TvRoutes.category(typeId, typeName))
                            },
                            onOpenDetail = ::openCardDetail,
                            onOpenSearch = { query ->
                                navController.navigate(TvRoutes.search(query.orEmpty()))
                            },
                            onOpenLive = {
                                LegacyBridgeNavigator.openLivePlayer(this@TvMainActivity)
                            },
                            onOpenHistory = {
                                navController.navigate(TvRoutes.personal(TvPersonalTab.History))
                            },
                            onOpenCollect = {
                                navController.navigate(TvRoutes.personal(TvPersonalTab.Collect))
                            },
                            onOpenPush = {
                                navController.navigate(TvRoutes.personal(TvPersonalTab.Push))
                            },
                            onOpenSettings = {
                                navController.navigate(TvRoutes.SETTINGS)
                            },
                        )
                    }

                    composable(
                        route = TvRoutes.CATEGORY_PATTERN,
                        arguments = listOf(
                            navArgument(TvRoutes.ARG_TYPE_ID) { type = NavType.StringType },
                            navArgument(TvRoutes.ARG_TYPE_NAME) { type = NavType.StringType },
                        ),
                    ) { entry ->
                        BindBackStackFocusCleanup(entry, focusCoordinator)
                        val entryKey = entry.id
                        currentRouteKey = entryKey
                        val rawTypeId = entry.arguments?.getString(TvRoutes.ARG_TYPE_ID)
                        val rawTypeName = entry.arguments?.getString(TvRoutes.ARG_TYPE_NAME)
                        val typeId = TvRoutes.decodePathSegment(rawTypeId).orEmpty()
                        val typeName = TvRoutes.decodePathSegment(rawTypeName).orEmpty().ifBlank { typeId }

                        BackHandler {
                            popBackWithFocusRestore()
                        }

                        CategoryScreen(
                            routeKey = entryKey,
                            typeId = typeId,
                            typeName = typeName,
                            resumeSignal = resumeSignal,
                            focusCoordinator = focusCoordinator,
                            onNavigateHome = { popBackWithFocusRestore() },
                            onSelectCategory = { nextId, nextName ->
                                navController.navigate(TvRoutes.category(nextId, nextName)) {
                                    popUpTo(TvRoutes.HOME) { inclusive = false }
                                }
                            },
                            onOpenDetail = { sourceKey, vodId ->
                                navController.navigate(TvRoutes.detail(sourceKey, vodId))
                            },
                            onOpenSearch = { navController.navigate(TvRoutes.search()) },
                            onOpenLive = { LegacyBridgeNavigator.openLivePlayer(this@TvMainActivity) },
                            onOpenHistory = { navController.navigate(TvRoutes.personal(TvPersonalTab.History)) },
                            onOpenCollect = { navController.navigate(TvRoutes.personal(TvPersonalTab.Collect)) },
                            onOpenPush = { navController.navigate(TvRoutes.personal(TvPersonalTab.Push)) },
                            onOpenSettings = { navController.navigate(TvRoutes.SETTINGS) },
                        )
                    }

                    composable(
                        route = TvRoutes.DETAIL_PATTERN,
                        arguments = listOf(
                            navArgument(TvRoutes.ARG_SOURCE_KEY) { type = NavType.StringType },
                            navArgument(TvRoutes.ARG_VOD_ID) { type = NavType.StringType },
                        ),
                    ) { entry ->
                        BindBackStackFocusCleanup(entry, focusCoordinator)
                        val entryKey = entry.id
                        currentRouteKey = entryKey
                        val rawSource = entry.arguments?.getString(TvRoutes.ARG_SOURCE_KEY)
                        val rawVodId = entry.arguments?.getString(TvRoutes.ARG_VOD_ID)
                        val sourceKey = TvRoutes.decodeDetailSource(rawSource).orEmpty()
                        val vodId = TvRoutes.decodePathSegment(rawVodId).orEmpty()

                        BackHandler {
                            popBackWithFocusRestore()
                        }

                        DetailScreen(
                            routeKey = entryKey,
                            initialSourceKey = sourceKey,
                            initialVodId = vodId,
                            card = entry.savedStateHandle[TvRoutes.CARD_METADATA],
                            resumeSignal = resumeSignal,
                            focusCoordinator = focusCoordinator,
                            onNavigateBack = { popBackWithFocusRestore() },
                            onLaunchPlay = { vodInfo, targetSourceKey ->
                                LegacyBridgeNavigator.openVodPlayer(this@TvMainActivity, vodInfo, targetSourceKey)
                            },
                        )
                    }

                    composable(
                        route = TvRoutes.SEARCH_PATTERN,
                        arguments = listOf(
                            navArgument(TvRoutes.ARG_QUERY) {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                        ),
                    ) { entry ->
                        BindBackStackFocusCleanup(entry, focusCoordinator)
                        val entryKey = entry.id
                        currentRouteKey = entryKey
                        val query = TvRoutes.decodeSearchQuery(entry.arguments?.getString(TvRoutes.ARG_QUERY))

                        BackHandler {
                            popBackWithFocusRestore()
                        }

                        SearchScreen(
                            routeKey = entryKey,
                            initialQuery = query.takeIf { it.isNotBlank() },
                            resumeSignal = resumeSignal,
                            focusCoordinator = focusCoordinator,
                            onNavigateBack = { popBackWithFocusRestore() },
                            onOpenDetail = { sourceKey, vodId ->
                                navController.navigate(TvRoutes.detail(sourceKey, vodId))
                            },
                        )
                    }

                    composable(
                        route = TvRoutes.PERSONAL_PATTERN,
                        arguments = listOf(
                            navArgument(TvRoutes.ARG_TAB) { type = NavType.StringType },
                        ),
                    ) { entry ->
                        BindBackStackFocusCleanup(entry, focusCoordinator)
                        val entryKey = entry.id
                        currentRouteKey = entryKey
                        val tabArg = entry.arguments?.getString(TvRoutes.ARG_TAB)
                        val initialTab = PersonalTab.fromId(tabArg)

                        BackHandler {
                            popBackWithFocusRestore()
                        }

                        PersonalScreen(
                            routeKey = entryKey,
                            initialTab = initialTab,
                            resumeSignal = resumeSignal,
                            focusCoordinator = focusCoordinator,
                            onNavigateBack = { popBackWithFocusRestore() },
                            onOpenDetail = ::openCardDetail,
                            onOpenPushDetail = { url -> navController.navigate(TvRoutes.detail("push_agent", url)) },
                            onOpenSettingsWithConfigDraft = { draftUrl ->
                                if (TvInternalCommandBus.enqueueConfigDraft(draftUrl)) {
                                    navController.navigate(TvRoutes.SETTINGS)
                                }
                            },
                        )
                    }

                    composable(TvRoutes.SETTINGS) { entry ->
                        BindBackStackFocusCleanup(entry, focusCoordinator)
                        val entryKey = entry.id
                        currentRouteKey = entryKey

                        SettingsScreen(
                            routeKey = entryKey,
                            resumeSignal = resumeSignal,
                            focusCoordinator = focusCoordinator,
                            onReloadMaterialState = {
                                val caps = readDeviceCapabilities(windowHardwareAccelerated = window.decorView.isHardwareAccelerated)
                                val reloaded = materialController.reload(caps)
                                materialState = reloaded
                                reloaded
                            },
                            onNavigateBack = { needsHomeReload ->
                                if (needsHomeReload) {
                                    returnHomeAndReloadConfig()
                                } else {
                                    popBackWithFocusRestore()
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Untrusted external intents are never read for internal search/push/config extras.
    }

    override fun onResume() {
        super.onResume()
        if (!::materialController.isInitialized) return
        isResumedInForeground = true
        val caps = readDeviceCapabilities(windowHardwareAccelerated = window.decorView.isHardwareAccelerated)
        materialState = materialController.reload(caps)
        focusCoordinator.beginRestore(currentRouteKey)
        resumeSignal++
    }

    override fun onPause() {
        isResumedInForeground = false
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(
            KEY_SAVED_FOCUS_ANCHORS,
            ArrayList(focusCoordinator.exportSavedState()),
        )
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun onRefreshEvent(event: RefreshEvent) {
        when (event.type) {
            RefreshEvent.TYPE_PUSH_URL -> {
                val pushedUrl = event.obj as? String ?: return
                if (!TvInternalCommandBus.enqueuePushUrl(pushedUrl)) return
                if (!isResumedInForeground) {
                    val bringFront = Intent(this, TvMainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    startActivity(bringFront)
                }
            }

            RefreshEvent.TYPE_API_URL_CHANGE -> {
                val url = event.obj as? String ?: return
                if (!TvInternalCommandBus.enqueueConfigDraft(url)) return
                if (!isResumedInForeground) {
                    val bringFront = Intent(this, TvMainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    startActivity(bringFront)
                }
            }
        }
    }

    override fun onDestroy() {
        if (::materialController.isInitialized) {
            EventBus.getDefault().unregister(this)
            AppManager.getInstance().finishActivity(this)
            if (isFinishing && !AppManager.getInstance().isActivity()) ControlManager.get().stopServer()
        }
        super.onDestroy()
    }

    private fun readDeviceCapabilities(windowHardwareAccelerated: Boolean): TvDeviceMaterialCapabilities {
        val activityManager = getSystemService(ActivityManager::class.java)
        val isLowRam = activityManager?.isLowRamDevice == true
        return TvDeviceMaterialCapabilities(
            hardwareAccelerated = windowHardwareAccelerated,
            isLowRamDevice = isLowRam,
        )
    }

    companion object {
        @JvmStatic
        fun awaitStartup(activity: ComponentActivity): Boolean {
            val startup = App.getInstance().startup
            if (startup.state.value == StartupState.Ready && !RoomAccess.isRecoveryPending()) return false
            activity.setContent {
                val status by startup.state.collectAsState()
                val pending by RoomAccess.recoveryPending.collectAsState()
                if (status == StartupState.Ready && !pending) {
                    LaunchedEffect(Unit) { activity.recreate() }
                } else {
                    RecoveryScreen(status)
                }
            }
            return true
        }

        private const val KEY_SAVED_FOCUS_ANCHORS = "tv_focus_anchors"
    }
}

@Composable
private fun RecoveryScreen(status: StartupState) {
    if (status == StartupState.Checking) {
        TvLoadingStateView("正在准备应用数据", hazeState = null)
        return
    }
    val retryFocus = remember { FocusRequester() }
    TvErrorStateView(
        title = "等待恢复原数据",
        subtitle = (status as? StartupState.Failed)?.message ?: "上次还原未完成。恢复原数据后即可继续。",
        retryLabel = "重试恢复",
        retryModifier = Modifier.focusRequester(retryFocus),
        onRetry = { App.getInstance().startup.start() },
    )
    LaunchedEffect(Unit) { retryFocus.requestFocus() }
}

/**
 * Automatically clears focus anchors for any NavBackStackEntry when it is permanently destroyed
 * (covers both normal popBackStack and Category popUpTo replacement).
 */
@Composable
private fun BindBackStackFocusCleanup(
    entry: NavBackStackEntry,
    focusCoordinator: FocusAnchorCoordinator,
) {
    DisposableEffect(entry) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_DESTROY) {
                focusCoordinator.clearRoute(entry.id)
            }
        }
        entry.lifecycle.addObserver(observer)
        onDispose {
            entry.lifecycle.removeObserver(observer)
        }
    }
}

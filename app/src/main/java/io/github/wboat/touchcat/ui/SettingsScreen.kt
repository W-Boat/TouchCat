package io.github.wboat.touchcat.ui

import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.FollowMode
import io.github.wboat.touchcat.MATCH_DISPLAY
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.frameRateOptions
import io.github.wboat.touchcat.access.AccessModel
import io.github.wboat.touchcat.access.SystemPage
import io.github.wboat.touchcat.engine.Animation
import top.yukonga.miuix.kmp.anim.DecelerateEasing
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.NavigationRail
import top.yukonga.miuix.kmp.basic.NavigationRailDefaults
import top.yukonga.miuix.kmp.basic.NavigationRailItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Close
import top.yukonga.miuix.kmp.icon.extended.Home
import top.yukonga.miuix.kmp.icon.extended.Play
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.icon.extended.Theme
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.window.WindowDialog

private enum class Page { HOME, SETUP, PERMISSIONS, LICENSES, PLAY, APPS, ABOUT, CROP, STUDIO, EDITOR, FRIEND }

private enum class Tab(val label: Int, val icon: ImageVector) {
    HOME(R.string.nav_home, MiuixIcons.Home),
    LOOKS(R.string.settings_appearance, MiuixIcons.Theme),
    PLAY(R.string.settings_play, MiuixIcons.Play),
    SETTINGS(R.string.nav_settings, MiuixIcons.Settings),
}

@Composable
private fun SettingsRail(selectedTab: Tab, selectTab: (Tab) -> Unit) {
    NavigationRail(showDivider = false) {
        val colors = MiuixTheme.colorScheme
        val inactive = lerp(colors.surface, colors.onSurfaceContainer, .66f)
        val active = lerp(colors.primary, colors.onSurfaceContainer, .28f)
        for (item in Tab.entries) {
            val selected = selectedTab == item
            val emphasis by animateFloatAsState(if (selected) 1f else 0f,
                tween(180, easing = FastOutSlowInEasing), label = "Navigation selection")
            // Miuix uses the same content color for the icon and its adjacent label.
            MiuixTheme(colors = colors.copy(
                onSurfaceContainer = lerp(inactive, active, emphasis),
                surfaceContainerHigh = lerp(colors.surface, colors.primary, .15f * emphasis),
            )) {
                NavigationRailItem(selected = selected, onClick = { selectTab(item) },
                    icon = item.icon, label = stringResource(item.label))
            }
        }
    }
}

@Composable
internal fun SettingsScreen(
    settings: CatSettings,
    overlayEnabled: Boolean,
    onOverlayChange: (Boolean) -> Unit,
    onSettingsChange: (CatSettings) -> Unit,
    access: AccessModel,
    managePermission: (SystemPage) -> Unit,
    scrollConnected: Boolean,
    openAccessibility: () -> Unit,
    applyWallpaper: () -> Unit,
    testing: Boolean,
    testEvents: (Boolean) -> Unit,
    preview: @Composable (Modifier, ((Animation?) -> Unit)?) -> Unit,
) {
    val theme = remember { ThemeController(ColorSchemeMode.System) }
    var page by rememberSaveable { mutableStateOf(Page.HOME) }
    val grants by access.state.collectAsStateWithLifecycle()
    var disclose by rememberSaveable { mutableStateOf(false) }
    val requestAccessibility: () -> Unit = { if (scrollConnected) openAccessibility() else disclose = true }
    var friendIndex by rememberSaveable { mutableStateOf(0) }
    var visibleCoat by rememberSaveable { mutableStateOf<Int?>(null) }
    val context = LocalContext.current
    var draft by rememberSaveable { mutableStateOf<String?>(null) }
    var draftScene by rememberSaveable { mutableStateOf(-1) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            // The document grant is temporary until the user approves the crop.
            draft = uri.toString()
            draftScene = -1
            page = Page.CROP
        }
    }
    fun selectMedia() {
        runCatching { picker.launch(arrayOf("image/*", "video/*")) }.onFailure {
            Toast.makeText(context, R.string.wallpaper_media_error, Toast.LENGTH_LONG).show()
        }
    }
    fun closeCrop() {
        draft = null
        draftScene = -1
        page = Page.HOME
    }
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    val lists = Tab.entries.map { rememberLazyListState() }
    BackHandler(page == Page.HOME && tab != Tab.HOME) { tab = Tab.HOME }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    MiuixTheme(controller = theme) {
        if (disclose) {
            WindowDialog(
                show = true,
                title = stringResource(R.string.scroll_service),
                summary = stringResource(R.string.scroll_disclosure),
                onDismissRequest = { disclose = false },
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    IconAction(MiuixIcons.Basic.Close, R.string.settings_close) { disclose = false }
                    IconAction(MiuixIcons.Settings, R.string.scroll_open, primary = true) {
                        disclose = false
                        openAccessibility()
                    }
                }
            }
        }
        AnimatedContent(
            targetState = page,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                val back = targetState == Page.HOME
                val duration = if (back) 265 else 320
                val enter = slideInHorizontally(tween(duration, easing = FastOutSlowInEasing)) {
                    direction * if (back) -it / 4 else it
                }
                val exit = slideOutHorizontally(tween(duration, easing = FastOutSlowInEasing)) {
                    direction * if (back) it else -it / 4
                }
                (enter togetherWith exit).apply { targetContentZIndex = if (back) -1f else 1f }
            },
            label = "Settings navigation",
        ) { destination ->
            when (destination) {
                Page.PERMISSIONS, Page.SETUP -> PermissionScreen(access, managePermission,
                    setup = destination == Page.SETUP, scroll = settings.follow == FollowMode.SCROLL,
                    connected = scrollConnected, accessibility = requestAccessibility,
                    hidden = settings.hideFromRecents, showInRecents = { onSettingsChange(settings.copy(hideFromRecents = !it)) },
                    active = overlayEnabled, start = { onOverlayChange(true); page = Page.HOME },
                    onClose = { page = Page.HOME })
                Page.LICENSES -> LicenseReader { page = Page.ABOUT }
                Page.ABOUT -> About({ page = Page.LICENSES }) { page = Page.HOME }
                Page.APPS -> AppList(settings.apps, { onSettingsChange(settings.copy(apps = it)) }) { page = Page.HOME }
                Page.CROP -> {
                    // Keep the outgoing preview stable during the back animation.
                    val source = remember { draft }
                    val scene = remember { draftScene }
                    WallpaperCrop(settings, source, scene, { onSettingsChange(it); closeCrop() }, ::closeCrop)
                }
                Page.STUDIO -> CatStudio(settings, onSettingsChange) { page = Page.HOME }
                Page.EDITOR -> PetEditorPage(settings, onSettingsChange, { preview(it, null) }) { page = Page.HOME }
                Page.FRIEND -> FriendEditor(settings, friendIndex, visibleCoat, onSettingsChange) { page = Page.HOME }
                Page.PLAY -> {
                    BackHandler { page = Page.HOME }
                    // The immersive scene lays out its own insets. Miuix renders the
                    // coat and action dropdowns in the enclosing Scaffold's popup host.
                    Scaffold { _ -> PlayScene(settings, onSettingsChange) { page = Page.HOME } }
                }
                Page.HOME -> SettingsHome(settings, overlayEnabled, { enabled ->
                    if (enabled) access.refresh()
                    if (enabled && (access.needsSetup() || (settings.follow == FollowMode.SCROLL && !scrollConnected))) {
                        page = Page.SETUP
                    } else onOverlayChange(enabled)
                }, onSettingsChange, grants.setupSummary(settings.follow == FollowMode.SCROLL, scrollConnected),
                    scrollConnected, requestAccessibility, applyWallpaper, ::selectMedia, {
                        draftScene = settings.wallpaperScene.takeIf { it >= 0 } ?: settings.scene
                        page = Page.CROP
                    }, testing, testEvents, tab, { tab = it }, lists, { index, coat ->
                        friendIndex = index
                        visibleCoat = coat
                        page = Page.FRIEND
                    }, { next ->
                        if (next == Page.PERMISSIONS || next == Page.SETUP) access.refresh()
                        page = next
                    }, preview)
            }
        }
    }
}

@Composable
private fun SettingsHome(
    settings: CatSettings,
    overlayEnabled: Boolean,
    onOverlayChange: (Boolean) -> Unit,
    onSettingsChange: (CatSettings) -> Unit,
    setupSummary: Int?,
    scrollConnected: Boolean,
    openAccessibility: () -> Unit,
    applyWallpaper: () -> Unit,
    selectMedia: () -> Unit,
    selectWorld: () -> Unit,
    testing: Boolean,
    testEvents: (Boolean) -> Unit,
    selectedTab: Tab,
    selectTab: (Tab) -> Unit,
    lists: List<LazyListState>,
    editFriend: (Int, Int?) -> Unit,
    navigate: (Page) -> Unit,
    preview: @Composable (Modifier, ((Animation?) -> Unit)?) -> Unit,
) {
    val scroll = settings.follow == FollowMode.SCROLL
    val scrollSupported = Build.VERSION.SDK_INT >= 28
    val onModeChange: (Int) -> Unit = { index ->
        val mode = FollowMode.entries[index]
        onSettingsChange(settings.copy(follow = mode))
        when (mode) {
            FollowMode.FULLSCREEN -> navigate(Page.PLAY)
            FollowMode.SCROLL -> if (scrollSupported && !scrollConnected) openAccessibility()
            else -> Unit
        }
    }
    val showWindow = settings.follow == FollowMode.WINDOW || scroll
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewportHeight = maxHeight
        val rail = maxWidth >= 660.dp || maxWidth > maxHeight && maxHeight < 480.dp
        val canSplit = maxWidth >= 660.dp
        val direction = if (!rail && LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
        val title = stringResource(if (selectedTab == Tab.HOME) R.string.app_name else selectedTab.label)
        val travel = with(LocalDensity.current) { 32.dp.roundToPx() }
        // The popup host must cover the rail too, including outside taps on a dropdown.
        Scaffold(
            topBar = {
                Crossfade(title, modifier = if (rail) Modifier.padding(start = NavigationRailDefaults.MinWidth) else Modifier,
                    animationSpec = tween(170), label = "Section title") {
                    SmallTopAppBar(title = it)
                }
            },
            bottomBar = {
                if (!rail) NavigationBar(showDivider = false) {
                    for (item in Tab.entries) NavigationBarItem(selected = selectedTab == item, onClick = { selectTab(item) },
                        icon = item.icon, label = stringResource(item.label))
                }
            },
        ) { insets ->
            Row(Modifier.fillMaxSize()) {
                if (rail) SettingsRail(selectedTab, selectTab)
                val available = viewportHeight - insets.calculateTopPadding() - insets.calculateBottomPadding()
                AnimatedContent(
                    targetState = selectedTab,
                    modifier = Modifier.weight(1f).fillMaxSize().padding(insets).consumeWindowInsets(insets).clipToBounds(),
                    contentAlignment = Alignment.TopCenter,
                    transitionSpec = {
                        val sign = if (targetState.ordinal > initialState.ordinal) direction else -direction
                        val enter = if (rail) {
                            slideInVertically(folmeSpring(.93f, .34f)) { sign * minOf(it / 5, travel) }
                        } else {
                            slideInHorizontally(folmeSpring(.93f, .34f)) { sign * it / 5 }
                        }
                        val exit = if (rail) {
                            slideOutVertically(tween(145)) { -sign * minOf(it / 9, travel / 2) }
                        } else {
                            slideOutHorizontally(tween(145)) { -sign * it / 9 }
                        }
                        (enter + fadeIn(tween(190, 32, DecelerateEasing()))) togetherWith
                            (exit + fadeOut(tween(125)))
                    },
                    label = "Section navigation",
                ) { tab ->
                    // Both pages exist during the transition. Each keeps its own scroll owner.
                    val listState = lists[tab.ordinal]
                    var visitors by remember { mutableStateOf<Animation?>(null) }
                    val showPreview = tab != Tab.SETTINGS && !(scroll && overlayEnabled)
                    val split = canSplit && showPreview
                    val previewHeight = if (split) (available - 112.dp).coerceIn(144.dp, 320.dp)
                        else (available * .33f).coerceIn(144.dp, 216.dp)
                    val playground: @Composable () -> Unit = {
                        Playground(settings, onSettingsChange, shortcuts = tab == Tab.HOME, controls = tab != Tab.LOOKS) { onVisitorsChanged ->
                            preview(Modifier.fillMaxWidth().height(previewHeight)) {
                                visitors = it
                                onVisitorsChanged(it)
                            }
                        }
                    }
                    val semantics = if (tab == selectedTab) Modifier else Modifier.clearAndSetSemantics { }
                    Row(Modifier.wrapContentWidth().widthIn(max = if (split) 1080.dp else 620.dp).fillMaxSize().then(semantics)) {
                        if (split) {
                            Column(
                                modifier = Modifier.weight(0.44f)
                                    .verticalScroll(rememberScrollState())
                                    .padding(start = 12.dp, top = 4.dp),
                            ) {
                                playground()
                            }
                        }

                        LazyColumn(
                            modifier = Modifier.weight(0.56f),
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 28.dp),
                        ) {
                            if (!split && showPreview) {
                                item(key = "preview") { playground() }
                            }
                            if (tab == Tab.HOME) item(key = "overlay") {
                                Card {
                                    OverlayDropdownPreference(
                                        title = stringResource(R.string.follow_mode),
                                        items = stringArrayResource(R.array.follow_modes).asList(),
                                        selectedIndex = settings.follow.ordinal,
                                        onSelectedIndexChange = onModeChange,
                                    )
                                    if (showWindow) {
                                        if (scroll) ArrowPreference(
                                            title = stringResource(R.string.scroll_service),
                                            summary = stringResource(when {
                                                !scrollSupported -> R.string.scroll_version
                                                scrollConnected -> R.string.scroll_hint
                                                else -> R.string.scroll_disabled
                                            }),
                                            enabled = scrollSupported,
                                            onClick = openAccessibility,
                                        )
                                        SwitchPreference(
                                            title = stringResource(R.string.settings_overlay),
                                            checked = overlayEnabled,
                                            onCheckedChange = onOverlayChange,
                                            enabled = !scroll || scrollSupported,
                                        )
                                        ArrowPreference(title = stringResource(R.string.setup_title),
                                            summary = setupSummary?.let { stringResource(it) },
                                            onClick = { navigate(Page.SETUP) })
                                        if (scroll) ArrowPreference(title = stringResource(R.string.apps_title),
                                            summary = settings.apps?.let { stringResource(R.string.target_count, it.size) }
                                                ?: stringResource(R.string.all_apps), onClick = { navigate(Page.APPS) })
                                        if (scroll && overlayEnabled) SwitchPreference(
                                            title = stringResource(R.string.follow_test),
                                            summary = stringResource(if (testing) R.string.test_events else R.string.test_touch),
                                            checked = testing,
                                            onCheckedChange = testEvents,
                                        )
                                    } else if (settings.follow == FollowMode.WALLPAPER) {
                                        val worlds = stringArrayResource(R.array.play_worlds)
                                        val mode = stringResource(if (settings.wallpaperScroll) R.string.crop_scroll else R.string.crop_fixed)
                                        ArrowPreference(
                                            title = stringResource(R.string.wallpaper_worlds),
                                            summary = worlds.getOrNull(settings.wallpaperScene)?.let { "$it · $mode" },
                                            onClick = selectWorld,
                                        )
                                        ArrowPreference(
                                            title = stringResource(R.string.wallpaper_media),
                                            summary = if (settings.wallpaperScene >= 0) null else stringResource(when {
                                                settings.wallpaperUri.isEmpty() -> R.string.wallpaper_default
                                                settings.wallpaperVideo -> R.string.wallpaper_video
                                                else -> R.string.wallpaper_image
                                            }),
                                            onClick = selectMedia,
                                        )
                                        if (settings.wallpaperUri.isNotEmpty()) ArrowPreference(
                                            title = stringResource(R.string.crop_title),
                                            summary = mode,
                                            onClick = { navigate(Page.CROP) },
                                        )
                                        if (settings.wallpaperUri.isNotEmpty() || settings.wallpaperScene >= 0) ArrowPreference(
                                            title = stringResource(R.string.wallpaper_reset),
                                            onClick = { onSettingsChange(settings.copy(wallpaperUri = "", wallpaperVideo = false,
                                                wallpaperScene = -1, wallpaperScroll = false, cropX = .5f, cropY = .5f, cropZoom = 1f)) },
                                        )
                                        ArrowPreference(
                                            title = stringResource(R.string.desktop_open),
                                            summary = stringResource(R.string.desktop_description),
                                            onClick = applyWallpaper,
                                        )
                                        SwitchPreference(
                                            title = stringResource(R.string.wallpaper_keep_drawing),
                                            summary = stringResource(R.string.wallpaper_drawing_power),
                                            checked = settings.drawWhenCovered,
                                            onCheckedChange = { onSettingsChange(settings.copy(drawWhenCovered = it)) },
                                        )
                                    } else {
                                        ArrowPreference(title = stringResource(R.string.enter_play),
                                            onClick = { navigate(Page.PLAY) })
                                    }
                                }
                            }
                            if (tab == Tab.SETTINGS) item(key = "system") {
                                Card {
                                    ArrowPreference(
                                        title = stringResource(R.string.access_title),
                                        onClick = { navigate(Page.PERMISSIONS) },
                                    )
                                    if (showWindow) RuntimePanel { navigate(Page.SETUP) }
                                    SwitchPreference(
                                        title = stringResource(R.string.hide_from_recents),
                                        checked = settings.hideFromRecents,
                                        onCheckedChange = { onSettingsChange(settings.copy(hideFromRecents = it)) },
                                    )
                                }
                            }
                            if (tab == Tab.SETTINGS) item(key = "pointer") {
                                Card {
                                    SwitchPreference(
                                        title = stringResource(R.string.show_cursor),
                                        checked = settings.showCursor,
                                        onCheckedChange = { onSettingsChange(settings.copy(showCursor = it)) },
                                    )
                                    if (settings.showCursor) SystemTouchPreference()
                                    if (scroll) SwitchPreference(
                                        title = stringResource(R.string.blank_tap),
                                        summary = stringResource(R.string.blank_tap_detail),
                                        checked = settings.blankTap,
                                        onCheckedChange = { onSettingsChange(settings.copy(blankTap = it)) },
                                    )
                                    if (scroll) SwitchPreference(
                                        title = stringResource(R.string.follow_debug),
                                        summary = stringResource(R.string.debug_hint),
                                        checked = settings.followDebug,
                                        onCheckedChange = { onSettingsChange(settings.copy(followDebug = it)) },
                                    )
                                }
                            }
                            if (tab == Tab.SETTINGS) item(key = "about") {
                                Card {
                                    ArrowPreference(title = stringResource(R.string.about_title), onClick = { navigate(Page.ABOUT) })
                                }
                            }
                            if (tab == Tab.LOOKS) item(key = "appearance") {
                                Card {
                                    CoatPreference(settings, onSettingsChange)
                                    ArrowPreference(title = stringResource(R.string.pet_editor), onClick = { navigate(Page.EDITOR) })
                                    ArrowPreference(title = stringResource(R.string.cat_studio), onClick = { navigate(Page.STUDIO) })
                                }
                            }
                            if (tab == Tab.LOOKS) item(key = "proportions") {
                                Card {
                                    SizePreference(settings, onSettingsChange)
                                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                                        Text(stringResource(R.string.pet_opacity, settings.opacity),
                                            style = MiuixTheme.textStyles.body1)
                                        OpacitySlider(settings, onSettingsChange, Modifier.fillMaxWidth().padding(top = 10.dp))
                                    }
                                }
                            }
                            if (tab == Tab.PLAY) item(key = "play") {
                                Card {
                                    OverlayDropdownPreference(
                                        title = stringResource(R.string.settings_toy),
                                        items = stringArrayResource(R.array.settings_toys).asList(),
                                        selectedIndex = settings.toy,
                                        onSelectedIndexChange = { onSettingsChange(settings.copy(toy = it)) },
                                    )
                                    if (!settings.yarnToy) SwitchPreference(
                                        title = stringResource(R.string.settings_yarn),
                                        checked = settings.yarn,
                                        onCheckedChange = { onSettingsChange(settings.copy(yarn = it)) },
                                    )
                                    SwitchPreference(
                                        title = stringResource(R.string.settings_fun),
                                        checked = settings.funEnabled,
                                        onCheckedChange = { onSettingsChange(settings.copy(funEnabled = it)) },
                                    )
                                    PlayPanel(settings, onSettingsChange)
                                    MotionPanel(settings, onSettingsChange)
                                }
                            }
                            if (tab == Tab.PLAY) item(key = "visitors") {
                                SectionTitle(stringResource(R.string.visitor_title))
                                Card { VisitPanel(settings, onSettingsChange) { editFriend(it, visitors?.visibleCoat(it)) } }
                            }
                            if (tab == Tab.PLAY) item(key = "sounds") {
                                Card {
                                    SoundPreferences(settings, onSettingsChange)
                                    if (settings.sounds) SoundPanel(settings, onSettingsChange)
                                }
                            }
                            if (tab == Tab.HOME) item(key = "refresh") {
                                Card {
                                    SwitchPreference(
                                        title = stringResource(R.string.settings_match_refresh),
                                        checked = settings.matchRefreshRate,
                                        onCheckedChange = { onSettingsChange(settings.withFrameRate(if (it) MATCH_DISPLAY else 0)) },
                                    )
                                    if (!settings.matchRefreshRate && !settings.powerSaving) {
                                        OverlayDropdownPreference(
                                            title = stringResource(R.string.settings_frame_limit),
                                            items = listOf(stringResource(R.string.settings_frame_auto)) +
                                                frameRateOptions.drop(1).map { stringResource(R.string.settings_frame_value, it) },
                                            selectedIndex = frameRateOptions.indexOf(settings.frameRateLimit).coerceAtLeast(0),
                                            onSelectedIndexChange = { onSettingsChange(settings.withFrameRate(frameRateOptions[it])) },
                                        )
                                    }
                                    SwitchPreference(
                                        title = stringResource(R.string.settings_power),
                                        summary = stringResource(R.string.settings_power_limit),
                                        checked = settings.powerSaving,
                                        onCheckedChange = { onSettingsChange(settings.copy(powerSaving = it)) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    SmallTitle(
        text = title,
        modifier = Modifier.semantics { heading() },
        textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        insideMargin = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
    )
}

package io.github.wboat.touchcat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.access.AccessModel
import io.github.wboat.touchcat.access.Grant
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

@Composable
internal fun SettingsScreen(
    settings: CatSettings,
    overlayEnabled: Boolean,
    onOverlayChange: (Boolean) -> Unit,
    onSettingsChange: (CatSettings) -> Unit,
    access: AccessModel,
    managePermission: (Grant) -> Unit,
    preview: @Composable (Modifier) -> Unit,
) {
    val theme = remember { ThemeController(ColorSchemeMode.System) }
    var showLicenses by rememberSaveable { mutableStateOf(false) }
    var showPermissions by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    MiuixTheme(controller = theme) {
        if (showPermissions) {
            PermissionScreen(access, managePermission) { showPermissions = false }
            return@MiuixTheme
        }
        if (showLicenses) {
            LicenseReader(onClose = { showLicenses = false })
            return@MiuixTheme
        }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val split = maxWidth >= 660.dp
            val compact = split || maxHeight < 700.dp
            val behavior = if (compact) null else MiuixScrollBehavior()
            Scaffold(
                topBar = {
                    val title = stringResource(R.string.app_name)
                    if (compact) SmallTopAppBar(title = title)
                    else TopAppBar(title = title, scrollBehavior = behavior)
                },
            ) { insets ->
                Box(
                    modifier = Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Row(Modifier.widthIn(max = 1080.dp).fillMaxSize()) {
                        if (split) {
                            Column(
                                modifier = Modifier.weight(0.44f)
                                    .verticalScroll(rememberScrollState())
                                    .padding(start = 12.dp, top = 4.dp),
                            ) {
                                Playground(settings.yarn, preview)
                            }
                        }

                        val scroll = behavior?.let { Modifier.nestedScroll(it.nestedScrollConnection) } ?: Modifier
                        LazyColumn(
                            modifier = Modifier.weight(0.56f).then(scroll),
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 28.dp),
                        ) {
                            if (!split) {
                                item(key = "preview") { Playground(settings.yarn, preview) }
                            }
                            item(key = "overlay") {
                                Card {
                                    SwitchPreference(
                                        title = stringResource(R.string.settings_overlay),
                                        checked = overlayEnabled,
                                        onCheckedChange = onOverlayChange,
                                    )
                                    ArrowPreference(
                                        title = stringResource(R.string.access_title),
                                        onClick = { access.refresh(); showPermissions = true },
                                    )
                                }
                            }
                            item(key = "appearance") {
                                SectionTitle(stringResource(R.string.settings_appearance))
                                Card {
                                    OverlayDropdownPreference(
                                        title = stringResource(R.string.settings_coat),
                                        items = stringArrayResource(R.array.settings_coats).asList(),
                                        selectedIndex = settings.coat,
                                        onSelectedIndexChange = { onSettingsChange(settings.copy(coat = it)) },
                                    )
                                    OverlayDropdownPreference(
                                        title = stringResource(R.string.settings_size),
                                        items = stringArrayResource(R.array.settings_sizes).asList(),
                                        selectedIndex = settings.size,
                                        onSelectedIndexChange = { onSettingsChange(settings.copy(size = it)) },
                                    )
                                }
                            }
                            item(key = "play") {
                                SectionTitle(stringResource(R.string.settings_play))
                                Card {
                                    OverlayDropdownPreference(
                                        title = stringResource(R.string.settings_toy),
                                        items = stringArrayResource(R.array.settings_toys).asList(),
                                        selectedIndex = settings.toy,
                                        onSelectedIndexChange = { onSettingsChange(settings.copy(toy = it)) },
                                    )
                                    SwitchPreference(
                                        title = stringResource(R.string.settings_yarn),
                                        checked = settings.yarn,
                                        onCheckedChange = { onSettingsChange(settings.copy(yarn = it)) },
                                    )
                                    SwitchPreference(
                                        title = stringResource(R.string.settings_fun),
                                        checked = settings.funEnabled,
                                        onCheckedChange = { onSettingsChange(settings.copy(funEnabled = it)) },
                                    )
                                }
                            }
                            item(key = "general") {
                                Card {
                                    SwitchPreference(
                                        title = stringResource(R.string.settings_power),
                                        summary = stringResource(R.string.settings_power_limit),
                                        checked = settings.powerSaving,
                                        onCheckedChange = { onSettingsChange(settings.copy(powerSaving = it)) },
                                    )
                                    ArrowPreference(
                                        title = stringResource(R.string.settings_licenses),
                                        onClick = { showLicenses = true },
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
private fun Playground(yarn: Boolean, preview: @Composable (Modifier) -> Unit) {
    Card {
        preview(Modifier.fillMaxWidth().height(216.dp))
        Text(
            text = stringResource(if (yarn) R.string.settings_gestures_yarn else R.string.settings_gestures),
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 16.dp),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
        )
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

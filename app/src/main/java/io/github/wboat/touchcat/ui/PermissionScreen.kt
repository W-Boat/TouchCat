package io.github.wboat.touchcat.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.access.AccessModel
import io.github.wboat.touchcat.access.AccessState
import io.github.wboat.touchcat.access.Connection
import io.github.wboat.touchcat.access.Grant
import io.github.wboat.touchcat.access.Route
import io.github.wboat.touchcat.access.SystemPage
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Close
import top.yukonga.miuix.kmp.icon.extended.Alarm
import top.yukonga.miuix.kmp.icon.extended.Layers
import top.yukonga.miuix.kmp.icon.extended.SearchDevice
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.window.WindowDialog

private fun AccessState.required(scroll: Boolean, connected: Boolean): Int? = when {
    !overlay -> R.string.setup_overlay_needed
    scroll && Build.VERSION.SDK_INT < 28 -> R.string.scroll_version
    scroll && !connected -> R.string.setup_accessibility_needed
    else -> null
}

internal fun AccessState.setupSummary(scroll: Boolean, connected: Boolean): Int? =
    required(scroll, connected) ?: when {
        restricted -> R.string.setup_restricted
        !notifications -> R.string.setup_notifications_off
        ignoringBattery == false -> R.string.setup_optimized
        else -> null
    }

@Composable
internal fun PermissionScreen(
    model: AccessModel, manage: (SystemPage) -> Unit, setup: Boolean,
    scroll: Boolean, connected: Boolean, accessibility: () -> Unit,
    hidden: Boolean, showInRecents: (Boolean) -> Unit,
    active: Boolean, start: () -> Unit, onClose: () -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf<Route?>(null) }
    var lockHelp by rememberSaveable { mutableStateOf(false) }
    val colorOS = listOf(Build.MANUFACTURER, Build.BRAND).any {
        it.lowercase() in setOf("oppo", "oneplus", "realme")
    }
    val available = state.running == null
    val missing = state.required(scroll, connected)
    DetailPage(stringResource(if (setup) R.string.setup_title else R.string.access_title), onClose) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            SmallTitle(text = stringResource(R.string.access_system))
            Card {
                ArrowPreference(title = stringResource(R.string.access_overlay),
                    summary = stringResource(when {
                        state.overlay -> R.string.access_allowed
                        setup -> R.string.setup_overlay_needed
                        else -> R.string.access_off
                    }), enabled = available, onClick = { manage(SystemPage.OVERLAY) })
                if (scroll) ArrowPreference(title = stringResource(R.string.setup_accessibility),
                    summary = stringResource(when {
                        Build.VERSION.SDK_INT < 28 -> R.string.scroll_version
                        connected -> R.string.setup_connected
                        else -> R.string.setup_accessibility_needed
                    }), enabled = available && Build.VERSION.SDK_INT >= 28, onClick = accessibility)
                ArrowPreference(title = stringResource(R.string.setup_notifications),
                    summary = stringResource(if (state.notifications) R.string.access_allowed else R.string.setup_notifications_off),
                    enabled = available, onClick = { manage(SystemPage.NOTIFICATIONS) })
            }
            if (!setup) {
                SmallTitle(text = stringResource(R.string.access_quick))
                Card {
                    for (route in Route.entries) {
                        ArrowPreference(
                            title = stringResource(route.title()),
                            summary = stringResource(state.summary(route)),
                            enabled = state.running == null,
                            onClick = {
                                model.refresh()
                                selected = route
                            },
                        )
                    }
                }
            }
            SmallTitle(text = stringResource(R.string.setup_background))
            Card {
                ArrowPreference(title = stringResource(R.string.battery_settings),
                    summary = stringResource(when (state.ignoringBattery) {
                        true -> R.string.setup_exempt
                        false -> R.string.battery_help
                        null -> R.string.setup_battery_unknown
                    }), enabled = available, onClick = { manage(SystemPage.BATTERY) })
                ArrowPreference(title = stringResource(R.string.setup_app_info),
                    summary = stringResource(when {
                        state.restricted && colorOS -> R.string.setup_coloros_restricted
                        state.restricted -> R.string.setup_restricted
                        colorOS -> R.string.setup_coloros_battery
                        else -> R.string.setup_app_battery
                    }), enabled = available, onClick = { manage(SystemPage.APP_INFO) })
                ArrowPreference(title = stringResource(R.string.setup_lock),
                    summary = stringResource(if (hidden) R.string.setup_hidden else R.string.setup_lock_summary),
                    enabled = available, onClick = { lockHelp = true })
            }
        }
        if (setup && !active) {
            Card(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                SwitchPreference(title = stringResource(R.string.setup_start), checked = false,
                    enabled = available && missing == null,
                    onCheckedChange = { if (it && missing == null) start() })
            }
        }
    }
    if (lockHelp) {
        WindowDialog(show = true, title = stringResource(R.string.setup_lock),
            summary = stringResource(if (colorOS) R.string.setup_lock_coloros else R.string.setup_lock_android),
            onDismissRequest = { lockHelp = false }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally) {
                SwitchPreference(title = stringResource(R.string.setup_show_recents), checked = !hidden,
                    onCheckedChange = showInRecents)
                IconAction(MiuixIcons.Basic.Close, R.string.settings_close) { lockHelp = false }
            }
        }
    }
    selected?.let { route ->
        val unavailable = route == Route.SHIZUKU && state.shizuku in
            listOf(Connection.OFFLINE, Connection.OUTDATED, Connection.OTHER)
        val apply: (Grant) -> Unit = {
            selected = null
            model.request(route, it)
        }
        WindowDialog(
            show = true,
            title = stringResource(route.title()),
            summary = stringResource(if (unavailable) state.shizuku.description() else R.string.access_scope),
            onDismissRequest = { selected = null },
        ) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!unavailable) {
                    if (!state.overlay) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.access_overlay), modifier = Modifier.weight(1f))
                        IconAction(MiuixIcons.Layers, R.string.access_grant_overlay, primary = true) { apply(Grant.OVERLAY) }
                    }
                    if (!state.notifications && Build.VERSION.SDK_INT >= 33) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.access_notifications), modifier = Modifier.weight(1f))
                        IconAction(MiuixIcons.Alarm, R.string.access_grant_notifications, primary = true) { apply(Grant.NOTIFICATIONS) }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.access_check), modifier = Modifier.weight(1f))
                        IconAction(MiuixIcons.SearchDevice, R.string.access_check, primary = true) { apply(Grant.CHECK) }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    IconAction(MiuixIcons.Basic.Close, android.R.string.cancel) { selected = null }
                }
            }
        }
    }
}

private fun Route.title() = if (this == Route.ROOT) R.string.access_root else R.string.access_shizuku

private fun AccessState.summary(route: Route): Int = when {
    running == route -> R.string.access_wait
    lastRoute == route && feedback != null -> feedback
    route == Route.ROOT -> R.string.access_root_idle
    else -> shizuku.description()
}

private fun Connection.description() = when (this) {
    Connection.OFFLINE -> R.string.access_shizuku_offline
    Connection.OUTDATED -> R.string.access_shizuku_old
    Connection.ASK -> R.string.access_shizuku_ask
    Connection.ADB -> R.string.access_shizuku_adb
    Connection.ROOT -> R.string.access_shizuku_root
    Connection.OTHER -> R.string.access_unsupported
}

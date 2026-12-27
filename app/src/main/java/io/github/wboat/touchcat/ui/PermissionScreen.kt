package io.github.wboat.touchcat.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Close
import top.yukonga.miuix.kmp.icon.extended.Alarm
import top.yukonga.miuix.kmp.icon.extended.Layers
import top.yukonga.miuix.kmp.icon.extended.SearchDevice
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.window.WindowDialog

@Composable
internal fun PermissionScreen(model: AccessModel, manage: (Grant) -> Unit, onClose: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf<Route?>(null) }
    BackHandler(onBack = onClose)
    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = stringResource(R.string.access_title),
                navigationIcon = {
                    IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                        Icon(MiuixIcons.Basic.Close, contentDescription = stringResource(R.string.settings_close))
                    }
                },
            )
        },
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 680.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 12.dp, bottom = 24.dp),
            ) {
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
                SmallTitle(text = stringResource(R.string.access_system))
                Card {
                    for (grant in listOf(Grant.OVERLAY, Grant.NOTIFICATIONS)) {
                        ArrowPreference(
                            title = stringResource(if (grant == Grant.OVERLAY) R.string.access_overlay else R.string.access_notifications),
                            summary = stringResource(if (state.granted(grant)) R.string.access_allowed else R.string.access_off),
                            enabled = state.running == null,
                            onClick = { manage(grant) },
                        )
                    }
                }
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

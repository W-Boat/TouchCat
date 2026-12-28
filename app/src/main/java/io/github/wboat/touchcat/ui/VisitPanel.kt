package io.github.wboat.touchcat.ui

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.VisitMode
import io.github.wboat.touchcat.engine.Animation
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.AddCircle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
internal fun InviteAction(value: CatSettings, visitors: Animation?, change: (CatSettings) -> Unit) {
    if (value.visits.mode != VisitMode.OFF) {
        if (visitors != null) {
            IconAction(ImageVector.vectorResource(R.drawable.visit_remove_circle), R.string.visitor_leave_one,
                onClick = visitors::sendOneHome)
        }
        IconAction(MiuixIcons.AddCircle, R.string.invite_now) {
            change(value.copy(visitRequest = SystemClock.uptimeMillis()))
        }
    }
}

@Composable
internal fun VisitPanel(value: CatSettings, change: (CatSettings) -> Unit) {
    val v = value.visits
    OverlayDropdownPreference(title = stringResource(R.string.visitor_mode),
        items = stringArrayResource(R.array.visitor_modes).toList(), selectedIndex = v.mode.ordinal,
        onSelectedIndexChange = { change(value.copy(visits = v.copy(mode = VisitMode.entries[it]), visitRequest = 0L)) })
    if (v.mode == VisitMode.OFF) return
    val animals = stringArrayResource(R.array.settings_coats)
    OverlayDropdownPreference(title = stringResource(R.string.visitor_first),
        items = listOf(stringResource(R.string.visitor_any)) + animals, selectedIndex = v.preferred + 1,
        onSelectedIndexChange = { change(value.copy(visits = v.copy(preferred = it - 1))) })
    OverlayDropdownPreference(title = stringResource(R.string.visitor_limit),
        items = listOf("1", "2", "3", "4"), selectedIndex = v.limit - 1,
        onSelectedIndexChange = { change(value.copy(visits = v.copy(limit = it + 1))) })
    if (v.limit > 1) SwitchPreference(title = stringResource(R.string.visitor_relay), checked = v.relay,
        onCheckedChange = { change(value.copy(visits = v.copy(relay = it))) })
    SwitchPreference(title = stringResource(R.string.visitor_stay), checked = v.stay,
        onCheckedChange = { change(value.copy(visits = v.copy(stay = it))) })
    ArrowPreference(title = stringResource(R.string.visitor_leave),
        onClick = { change(value.copy(visitRequest = -SystemClock.uptimeMillis())) })
}

package io.github.wboat.touchcat.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.FriendLook
import io.github.wboat.touchcat.MAX_FRIENDS
import io.github.wboat.touchcat.PetStyle
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.VisitMode
import io.github.wboat.touchcat.engine.Animation
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.AddCircle
import top.yukonga.miuix.kmp.icon.extended.Theme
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
internal fun VisitPanel(value: CatSettings, change: (CatSettings) -> Unit, edit: (Int) -> Unit) {
    val v = value.visits
    OverlayDropdownPreference(title = stringResource(R.string.visitor_mode),
        items = stringArrayResource(R.array.visitor_modes).toList(), selectedIndex = v.mode.ordinal,
        onSelectedIndexChange = { change(value.copy(visits = v.copy(mode = VisitMode.entries[it]), visitRequest = 0L)) })
    if (v.mode == VisitMode.OFF) return
    OverlayDropdownPreference(title = stringResource(R.string.visitor_limit),
        items = (1..MAX_FRIENDS).map(Int::toString), selectedIndex = v.limit - 1,
        onSelectedIndexChange = { change(value.copy(visits = v.copy(limit = it + 1))) })
    val choices = listOf(stringResource(R.string.visitor_any)) + stringArrayResource(R.array.settings_coats)
    val titles = stringArrayResource(R.array.visitor_slots)
    repeat(v.limit) { i ->
        val look = v.friends[i]
        Row(Modifier.fillMaxWidth().padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            OverlayDropdownPreference(title = titles[i], modifier = Modifier.weight(1f), items = choices,
                selectedIndex = (look?.coat ?: -1) + 1, onSelectedIndexChange = { selection ->
                    val next = if (selection == 0) null else FriendLook(selection - 1, look?.style ?: PetStyle())
                    change(value.copy(visits = v.withFriend(i, next)))
                })
            if (look != null) PetPortrait(look.coat, look.style, Modifier.size(38.dp))
            IconAction(MiuixIcons.Theme, stringResource(R.string.visitor_edit, titles[i])) { edit(i) }
        }
    }
    if (v.limit > 1) SwitchPreference(title = stringResource(R.string.visitor_relay), checked = v.relay,
        onCheckedChange = { change(value.copy(visits = v.copy(relay = it))) })
    SwitchPreference(title = stringResource(R.string.visitor_stay), checked = v.stay,
        onCheckedChange = { change(value.copy(visits = v.copy(stay = it))) })
    ArrowPreference(title = stringResource(R.string.visitor_leave),
        onClick = { change(value.copy(visitRequest = -SystemClock.uptimeMillis())) })
}

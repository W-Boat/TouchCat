package io.github.wboat.touchcat.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.MAX_CAT_SIZE
import io.github.wboat.touchcat.MIN_CAT_SIZE
import io.github.wboat.touchcat.R
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Close
import top.yukonga.miuix.kmp.icon.extended.Theme
import top.yukonga.miuix.kmp.icon.extended.Tune
import top.yukonga.miuix.kmp.menu.OverlayIconDropdownMenu
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun Playground(settings: CatSettings, change: (CatSettings) -> Unit, preview: @Composable () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val coats = stringArrayResource(R.array.settings_coats)
    val coatLabel = stringResource(R.string.preview_choose_cat)
    Card {
        preview()
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TooltipBox(text = coatLabel) {
                OverlayIconDropdownMenu(
                    entry = DropdownEntry(coats.mapIndexed { index, coat ->
                        DropdownItem(text = coat, selected = index == settings.coat,
                            onClick = { if (index in coats.indices) change(settings.copy(coat = index)) })
                    }),
                    minWidth = 48.dp, minHeight = 48.dp,
                ) {
                    Icon(MiuixIcons.Theme, contentDescription = coatLabel,
                        modifier = Modifier.size(26.dp).semantics { stateDescription = coats.getOrElse(settings.coat) { coats.firstOrNull() ?: "" } })
                }
            }
            if (expanded) {
                TabRowWithContour(
                    tabs = listOf(stringResource(R.string.preview_size), stringResource(R.string.preview_opacity)),
                    selectedTabIndex = tab,
                    onTabSelected = { tab = it },
                    maxWidth = 128.dp,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Text(
                    text = if (settings.toy >= 4) stringArrayResource(R.array.toy_gestures)[settings.toy] else stringResource(when {
                        settings.yarnToy -> R.string.yarn_drag
                        settings.yarn -> R.string.settings_gestures_yarn
                        else -> R.string.settings_gestures
                    }),
                    modifier = Modifier.weight(1f),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                )
            }
            if (!expanded) InviteAction(settings, change)
            IconAction(if (expanded) MiuixIcons.Basic.Close else MiuixIcons.Tune,
                if (expanded) R.string.settings_close else R.string.preview_adjust) { expanded = !expanded }
        }
        AnimatedVisibility(visible = expanded, enter = expandVertically(tween(180)), exit = shrinkVertically(tween(160))) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 6.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (tab == 0) {
                    val label = stringResource(R.string.settings_size, settings.size.roundToInt())
                    Slider(value = settings.size, valueRange = MIN_CAT_SIZE..MAX_CAT_SIZE,
                        modifier = Modifier.weight(1f).semantics { contentDescription = label },
                        onValueChange = { change(settings.copy(size = it)) })
                } else {
                    OpacitySlider(settings, change, Modifier.weight(1f))
                }
                val percent = if (tab == 0) settings.size.roundToInt() else settings.opacity
                Text(stringResource(R.string.preview_percent, percent),
                    modifier = Modifier.widthIn(min = 56.dp), textAlign = TextAlign.End,
                    style = MiuixTheme.textStyles.body2)
            }
        }
    }
}

@Composable
internal fun OpacitySlider(settings: CatSettings, change: (CatSettings) -> Unit, modifier: Modifier) {
    val label = stringResource(R.string.pet_opacity, settings.opacity)
    Slider(value = settings.opacity.toFloat(), valueRange = 10f..100f,
        modifier = modifier.semantics { contentDescription = label },
        onValueChange = { change(settings.withOpacity(it.roundToInt())) })
}

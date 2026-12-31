package io.github.wboat.touchcat.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.FriendLook
import io.github.wboat.touchcat.PetStyle
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.VisitMode
import io.github.wboat.touchcat.VisitSettings
import io.github.wboat.touchcat.engine.PreviewView
import io.github.wboat.touchcat.gearBySlot
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Check
import top.yukonga.miuix.kmp.icon.extended.Reset
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val slots = listOf(R.string.pet_slot_hat, R.string.pet_slot_eyes, R.string.pet_slot_bell,
    R.string.pet_slot_scarf, R.string.pet_slot_neck, R.string.pet_slot_costume, R.string.pet_slot_cape, R.string.pet_slot_tail)
private val pieces = listOf(
    listOf(
        R.string.pet_gear_100, R.string.pet_gear_101, R.string.pet_gear_102, R.string.pet_gear_103,
        R.string.pet_gear_104, R.string.pet_gear_105, R.string.pet_gear_106, R.string.pet_gear_107,
        R.string.pet_gear_108, R.string.pet_gear_109,
        R.string.pet_gear_180, R.string.pet_gear_181, R.string.pet_gear_182, R.string.pet_gear_183,
        R.string.pet_gear_184, R.string.pet_gear_185, R.string.pet_gear_186, R.string.pet_gear_187,
    ),
    listOf(R.string.pet_gear_110, R.string.pet_gear_111, R.string.pet_gear_112, R.string.pet_gear_113,
        R.string.pet_gear_114, R.string.pet_gear_115, R.string.pet_gear_116),
    listOf(R.string.pet_gear_120,R.string.pet_gear_121,R.string.pet_gear_122),
    listOf(R.string.pet_gear_130,R.string.pet_gear_131,R.string.pet_gear_132),
    listOf(R.string.pet_gear_140, R.string.pet_gear_141, R.string.pet_gear_142, R.string.pet_gear_143, R.string.pet_gear_144),
    listOf(R.string.pet_gear_150, R.string.pet_gear_151, R.string.pet_gear_152,
        R.string.pet_gear_153, R.string.pet_gear_154, R.string.pet_gear_155,
        R.string.pet_gear_156, R.string.pet_gear_157, R.string.pet_gear_158),
    listOf(R.string.pet_gear_160, R.string.pet_gear_161, R.string.pet_gear_162,
        R.string.pet_gear_163, R.string.pet_gear_164),
    listOf(R.string.pet_gear_170,R.string.pet_gear_171,R.string.pet_gear_172),
)

@Composable
private fun labels(ids: List<Int>) = ids.map { stringResource(it) }

@Composable
internal fun FriendEditor(settings: CatSettings, index: Int, visibleCoat: Int?, change: (CatSettings) -> Unit, close: () -> Unit) {
    val current = settings.visits.friends[index]
    var coat by rememberSaveable(index) { mutableIntStateOf(current?.coat ?: visibleCoat ?: settings.coat) }
    val saver = remember { Saver<PetStyle, String>(save = { it.encode() }, restore = { PetStyle.decode(it) }) }
    var style by rememberSaveable(index, stateSaver = saver) { mutableStateOf(current?.style ?: PetStyle()) }
    val draft = CatSettings(coat = coat, style = style, visits = VisitSettings(mode = VisitMode.OFF),
        frameRates = List(settings.frameRates.size) { settings.frameRate }, powerSaving = settings.powerSaving)
    PetEditorPage(draft, { coat = it.coat; style = it.style }, { modifier ->
        AndroidView(factory = { PreviewView(it) }, modifier = modifier, update = { it.settings = draft })
    }, title = stringArrayResource(R.array.visitor_slots)[index], save = {
        change(settings.copy(visits = settings.visits.withFriend(index, FriendLook(coat, style))))
        close()
    }, close = close)
}

@Composable
internal fun PetEditorPage(value: CatSettings, change: (CatSettings) -> Unit,
    preview: @Composable (Modifier) -> Unit, title: String = stringResource(R.string.pet_editor),
    save: (() -> Unit)? = null, close: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(if (save == null) 0 else 1) }
    val s = value.style
    fun apply(style: PetStyle) = change(value.copy(style = style))
    DetailPage(title, close, actions = {
        if (s != PetStyle()) IconAction(MiuixIcons.Reset, R.string.pet_reset_value) { apply(PetStyle()) }
        if (save != null) IconAction(MiuixIcons.Basic.Check, R.string.visitor_save, primary = true, onClick = save)
    }) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().imePadding()) {
            val height = (maxHeight * .33f).coerceAtMost(230.dp)
            Column(Modifier.fillMaxSize()) {
                if (height >= 84.dp) Card { preview(Modifier.fillMaxWidth().height(height)) }
                TabRowWithContour(tabs = labels(listOf(R.string.pet_skin, R.string.pet_body, R.string.pet_effects, R.string.pet_presets)),
                    selectedTabIndex = tab, onTabSelected = { tab = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp))
                key(tab) {
                    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
                        when (tab) {
                            0 -> Card { Outfit(value.coat, s, ::apply) }
                            1 -> Card { CoatPreference(value, change); Body(s, ::apply) }
                            2 -> Card { Hero(s, ::apply) }
                            else -> CharacterLibrary(value, change)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Palette(label: Int, rgb: Int, change: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), style = MiuixTheme.textStyles.body1, modifier = Modifier.weight(1f))
        Text(if (rgb == 0) stringResource(R.string.pet_default_color) else "#%06X".format(rgb),
            style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        if (rgb != 0) IconAction(MiuixIcons.Reset, R.string.pet_reset_color) { change(0) }
    }
    val initial = if (rgb == 0) MiuixTheme.colorScheme.primary.toArgb() else rgb
    // Keep hue when saturation drops to zero. These RGB fields have no alpha channel.
    var hsv by remember(rgb == 0) { mutableStateOf(FloatArray(3).also { Color.colorToHSV(initial, it) }) }
    LaunchedEffect(initial) {
        if ((Color.HSVToColor(hsv) and 0xffffff) != (initial and 0xffffff)) {
            hsv = FloatArray(3).also { Color.colorToHSV(initial, it) }
        }
    }
    fun set(channel: Int, value: Float) {
        hsv = hsv.copyOf().also { it[channel] = value }
        change((Color.HSVToColor(hsv) and 0xffffff).coerceAtLeast(1))
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HsvHueSlider(hsv[0], onHueChanged = { set(0, it * 360f) })
        HsvSaturationSlider(hsv[0], hsv[1], onSaturationChanged = { set(1, it) })
        HsvValueSlider(hsv[0], hsv[1], hsv[2], onValueChanged = { set(2, it) })
    }
}

@Composable
private fun Outfit(coat: Int, s: PetStyle, apply: (PetStyle) -> Unit) {
    var slot by rememberSaveable { mutableIntStateOf(0) }
    OverlayDropdownPreference(title = stringResource(R.string.pet_slot), items = labels(slots),
        selectedIndex = slot, onSelectedIndexChange = { slot = it })
    key(slot) {
        val options = remember { listOf(0 to R.string.pet_no_gear) +
            gearBySlot[slot].zip(pieces[slot]).sortedByDescending { it.first >= 180 } }
        val rows = if (options.size > 6) 2 else 1
        val selected = options.indexOfFirst { it.first == s.gear[slot] }
        val state = rememberLazyGridState(initialFirstVisibleItemIndex = (selected - rows).coerceAtLeast(0))
        val angle = when (slot) { 5 -> 32f; 6 -> if (s.gear[slot] >= 163) 24f else 116f; 7 -> 82f; else -> 4f }
        val rowHeight = 88.dp + 42.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale
        LazyHorizontalGrid(rows = GridCells.Fixed(rows), state = state,
            modifier = Modifier.fillMaxWidth().height(rowHeight * rows).padding(bottom = 4.dp),
            contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(options, key = { _, option -> option.first }) { _, (id, name) ->
                val worn = s.wear(slot, id)
                PortraitOption(coat, worn, stringResource(name), id == s.gear[slot], Modifier.width(102.dp),
                    if (slot == 6 && id != 0) { if (id >= 163) 24f else 116f } else angle) { apply(worn) }
            }
        }
    }
    if (s.gear[slot] != 0) key(slot, s.gear[slot]) {
        Palette(R.string.pet_gear_color, s.colors[slot]) { color ->
            apply(s.copy(colors = s.colors.toMutableList().also { it[slot] = color }))
        }
    }
}

@Composable
private fun ShapeSlider(label: Int, ratio: Float, set: (Float) -> Unit) {
    PercentSlider(stringResource(label), (ratio * 100).roundToInt(), 60..160) { set(it / 100f) }
}

@Composable
private fun Body(s: PetStyle, apply: (PetStyle) -> Unit) {
    var target by rememberSaveable { mutableIntStateOf(0) }
    if (s.texture.isNotEmpty()) {
        Palette(R.string.pet_eye_color, s.eyeColor) { apply(s.copy(eyeColor = it)) }
    } else {
        OverlayDropdownPreference(title = stringResource(R.string.pet_pattern), selectedIndex = s.pattern,
            items = labels(listOf(R.string.pet_default_color, R.string.pet_pattern_1, R.string.pet_pattern_2, R.string.pet_pattern_3)),
            onSelectedIndexChange = { apply(s.copy(pattern = it)) })
        val parts = listOf(R.string.pet_fur, R.string.pet_accent, R.string.pet_eye_color)
        OverlayDropdownPreference(title = stringResource(R.string.pet_color_part), items = labels(parts),
            selectedIndex = target, onSelectedIndexChange = { target = it })
        key(target) {
            Palette(R.string.pet_color, listOf(s.furColor, s.accentColor, s.eyeColor)[target]) {
                apply(when (target) { 0 -> s.copy(furColor = it); 1 -> s.copy(accentColor = it); else -> s.copy(eyeColor = it) })
            }
        }
    }
    ShapeSlider(R.string.pet_head, s.headScale) { apply(s.copy(headScale = it)) }
    ShapeSlider(R.string.pet_ears, s.earScale) { apply(s.copy(earScale = it)) }
    ShapeSlider(R.string.pet_eye_shape, s.eyeScale) { apply(s.copy(eyeScale = it)) }
    ShapeSlider(R.string.pet_tail, s.tailScale) { apply(s.copy(tailScale = it)) }
}

@Composable
private fun Hero(s: PetStyle, apply: (PetStyle) -> Unit) {
    OverlayDropdownPreference(title = stringResource(R.string.pet_hero), selectedIndex = s.hero,
        items = labels(listOf(R.string.pet_hero_0, R.string.pet_hero_1, R.string.pet_hero_2, R.string.pet_hero_3,
            R.string.pet_hero_4, R.string.pet_hero_5, R.string.pet_hero_6, R.string.pet_hero_7, R.string.pet_hero_8,
            R.string.pet_hero_9, R.string.pet_hero_10, R.string.pet_hero_11, R.string.pet_hero_12)),
        onSelectedIndexChange = { apply(s.copy(hero = it)) })
    if (s.hero == 0) return
    SwitchPreference(title = stringResource(R.string.pet_reduce_flash), checked = s.reduceFlash,
        onCheckedChange = { apply(s.copy(reduceFlash = it)) })
    PercentSlider(stringResource(R.string.pet_strength), s.strength, 0..100) { apply(s.copy(strength = it)) }
    ShapeSlider(R.string.pet_trail, s.trail) { apply(s.copy(trail = it)) }
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(stringResource(R.string.pet_cooldown_ms, s.cooldownMs), style = MiuixTheme.textStyles.body1)
        Slider(value = s.cooldownMs.toFloat(), valueRange = 350f..5000f, modifier = Modifier.padding(top = 8.dp),
            onValueChange = { apply(s.copy(cooldownMs = (it / 50f).roundToInt() * 50)) })
    }
    Palette(R.string.pet_effect_color, s.heroColor) { apply(s.copy(heroColor = it)) }
}

package io.github.wboat.touchcat.ui

import android.webkit.WebView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.PetStyle
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.TouchCatApp
import kotlin.math.roundToInt
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Check
import top.yukonga.miuix.kmp.icon.extended.*
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private typealias Command = (String, String) -> Unit
private val tools = listOf("brush", "leaf", "lasso", "catface", "circle", "square", "rectshape", "rubber", "pan")
private val anchors = listOf("face", "left", "right", "nose", "body", "back", "ear0", "ear1", "limb")
private val masks = listOf("auto", "crop", "alpha")
private val levels = listOf(0, 2, 3, 4, 6)

internal data class CoatFrame(val stage: Int, val token: Int, val image: ImageBitmap)

@Composable
private fun CoatImage(drawing: State<CoatFrame?>, stage: Int, token: Int, label: String, send: Command) {
    val frame = drawing.value?.takeIf { it.stage == stage && it.token == token } ?: return
    val command by rememberUpdatedState(send)
    // Size the touch region to the image itself, including in a landscape split view.
    val fit = Modifier.aspectRatio(frame.image.width.toFloat() / frame.image.height)
    val input = if (stage != 0) fit else fit.pointerInput(token) {
        try {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    for (point in event.changes) {
                        val action = when {
                            point.pressed && !point.previousPressed -> "down"
                            !point.pressed && point.previousPressed -> "up"
                            point.pressed && point.position != point.previousPosition -> "move"
                            else -> continue
                        }
                        val x = point.position.x / size.width
                        val y = point.position.y / size.height
                        command("touch", "$action,${point.id.value},$x,$y")
                        point.consume()
                    }
                }
            }
        } finally { command("touch", "cancel") }
    }
    Image(bitmap = frame.image, contentDescription = label, modifier = input, contentScale = ContentScale.Fit)
}

@Composable
internal fun CoatStudio(page: WebView, drawing: State<CoatFrame?>, model: JSONObject, draft: ByteArray?, busy: Boolean, failed: Boolean,
    coat: Int, style: PetStyle, changeCoat: (Int) -> Unit, send: Command, close: () -> Unit, pick: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    var atlas by remember { mutableStateOf(false) }
    var playback by remember { mutableStateOf(Playback(3, 0, true, -1f)) }
    var preview by remember { mutableStateOf<StudioView?>(null) }
    val token = model.optInt("sourceToken")
    val available = model.optBoolean("source") && !model.optBoolean("opening") && !busy && !failed
    val empty = available && model.optBoolean("empty")
    val error = failed || model.optBoolean("error")
    val tabs = stringArrayResource(R.array.coat_tabs).toList()
    val stage = when (tab) { 0 -> 0; 1 -> if (atlas) 2 else 1; else -> -1 }
    val app = LocalContext.current.applicationContext as TouchCatApp
    val saved by app.settings.collectAsStateWithLifecycle()
    val settings = remember(saved, coat, style) {
        val current = saved ?: CatSettings()
        CatSettings(coat = coat, style = style,
            frameRates = List(current.frameRates.size) { current.frameRate }, powerSaving = current.powerSaving)
    }
    LaunchedEffect(coat, model.has("source")) { if (model.has("source")) send("coat", coat.toString()) }
    LaunchedEffect(token) { tab = 0; atlas = false }
    LaunchedEffect(stage, model.has("source")) { if (model.has("source")) send("stage", stage.toString()) }
    DetailPage(stringResource(R.string.pet_photo_studio), close, actions = {
        IconAction(MiuixIcons.Photos, R.string.coat_open, enabled = !failed && !busy && !model.optBoolean("opening") && model.has("source"), onClick = pick)
        if (busy || draft == null && !error && !empty) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            InfiniteProgressIndicator(size = 22.dp, color = MiuixTheme.colorScheme.primary)
        } else IconAction(MiuixIcons.Basic.Check, R.string.coat_apply, primary = true, enabled = available && draft != null) {
            send("apply", model.optInt("generation").toString())
        }
    }) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(bottom = 8.dp)) {
            val wide = maxWidth > maxHeight * 1.15f
            val w = if (wide) maxWidth * .47f else maxWidth
            val h = if (wide) maxHeight else minOf(maxHeight * .45f, w * .75f, 376.dp)
            val zoom = minOf(2.2f, w / 162.dp, h / 144.dp).coerceAtLeast(.5f)
            val canvas: @Composable () -> Unit = {
                Card(modifier = Modifier.size(w, h)) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        // Keep the JS engine attached. Its view is never the display or touch surface.
                        AndroidView(factory = { page }, modifier = Modifier.size(1.dp).align(Alignment.TopStart))
                        if (tab != 0 && (empty || error) && !failed) {
                            TextButton(text = stringResource(R.string.coat_select_first), onClick = { tab = 0 })
                        } else if (stage == 0 || stage > 0 && draft != null) CoatImage(drawing, stage, token, tabs[tab], send)
                        if (tab == 2 && draft != null) key(zoom) {
                            AndroidView(factory = { StudioView(it, zoom).also { view -> preview = view } },
                                modifier = Modifier.fillMaxSize(), update = {
                                    it.settings = settings
                                    it.contentDescription = tabs[2]
                                    it.show(playback, draft)
                                })
                        }
                        if (failed) Text(stringResource(R.string.coat_unavailable), Modifier.padding(16.dp))
                    }
                }
            }
            val panel: @Composable () -> Unit = {
                Column(Modifier.fillMaxSize().padding(start = if (wide) 12.dp else 0.dp)) {
                    TabRowWithContour(tabs = tabs, selectedTabIndex = tab, onTabSelected = { tab = it },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    if (!failed) key(tab, token) {
                        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                            if (error && tab == 0) Text(stringResource(R.string.coat_adjust), Modifier.padding(12.dp))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                if (tab == 2) {
                                    IconAction(MiuixIcons.RotateLeft, R.string.studio_rotate) {
                                        playback = playback.copy(angle = (playback.angle + 45) % 360)
                                    }
                                    IconAction(if (playback.playing) MiuixIcons.Pause else MiuixIcons.Play,
                                        if (playback.playing) R.string.studio_pause else R.string.studio_play) {
                                        playback = playback.copy(playing = !playback.playing,
                                            seek = if (playback.playing) preview?.sprites?.info?.get(13) ?: .22f else -1f)
                                    }
                                } else if (tab == 0) {
                                    val zoomPercent = model.optInt("zoom", 100)
                                    if (empty) {
                                        TextButton(text = stringResource(R.string.coat_auto), onClick = { send("autoSel", "") })
                                    } else {
                                        IconAction(MiuixIcons.Delete, R.string.coat_blank, enabled = available) { send("blankSel", "") }
                                    }
                                    if (zoomPercent != 100) {
                                        IconAction(MiuixIcons.ZoomOut, R.string.coat_fit, enabled = available) { send("fitView", "") }
                                    } else if (!empty) {
                                        IconAction(MiuixIcons.Reset, R.string.coat_reset, enabled = available) { send("reset", "") }
                                    }
                                } else {
                                    SwitchPreference(title = stringResource(R.string.coat_atlas), checked = atlas,
                                        modifier = Modifier.weight(1f), onCheckedChange = { atlas = it })
                                }
                                if (tab != 1) Spacer(Modifier.weight(1f))
                                IconAction(MiuixIcons.Undo, R.string.coat_undo, enabled = available && model.optBoolean("undo")) { send("undo", "") }
                                IconAction(MiuixIcons.Redo, R.string.coat_redo, enabled = available && model.optBoolean("redo")) { send("redo", "") }
                            }
                            Card {
                                if (tab != 1) OverlayDropdownPreference(title = stringResource(R.string.settings_coat),
                                    items = stringArrayResource(R.array.settings_coats).toList(), selectedIndex = coat,
                                    onSelectedIndexChange = changeCoat)
                                when (tab) {
                                    0 -> Selection(model, send, pick, empty, available)
                                    1 -> Colors(model, send)
                                    else -> {
                                        OverlayDropdownPreference(title = stringResource(R.string.studio_clip), items = actionNames(coat),
                                            selectedIndex = playback.clip, onSelectedIndexChange = {
                                                playback = playback.copy(clip = it, playing = true, seek = 0f)
                                            })
                                        EyeColors(model, send)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (wide) Row(Modifier.fillMaxSize()) { canvas(); panel() }
            else Column(Modifier.fillMaxSize()) { canvas(); panel() }
        }
    }
}

@Composable
private fun Selection(model: JSONObject, send: Command, pick: () -> Unit, empty: Boolean, available: Boolean) {
    val mode = model.optString("mode", "brush")
    val locating = mode in anchors
    val options = if (locating) anchors else tools
    OverlayDropdownPreference(title = stringResource(R.string.coat_source), items = stringArrayResource(R.array.coat_samples).toList(),
        selectedIndex = model.optInt("sampleId", 0) + 1,
        onSelectedIndexChange = { if (available) { if (it == 0) pick() else send("sample", (it - 1).toString()) } })
    TabRowWithContour(tabs = stringArrayResource(R.array.coat_operations).toList(),
        selectedTabIndex = if (locating) 2 else if (mode == "rubber" || model.optString("op") == "sub") 1 else 0,
        onTabSelected = { if (it == 2) send("mode", "face") else send(if (it == 0) "addSel" else "subSel", "") },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp))
    val toolTitle = when (mode) {
        "left", "right", "nose" -> R.string.coat_mark_point
        in anchors -> R.string.coat_mark_box
        else -> R.string.coat_tool
    }
    OverlayDropdownPreference(title = stringResource(toolTitle),
        items = stringArrayResource(if (locating) R.array.coat_parts else R.array.coat_tools).toList(),
        selectedIndex = options.indexOf(mode).coerceAtLeast(0), onSelectedIndexChange = { send("mode", options[it]) })
    if (mode == "brush" || mode == "leaf" || mode == "rubber") {
        val size = model.optInt("brush", 28)
        val label = stringResource(R.string.coat_brush, size)
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(label, style = MiuixTheme.textStyles.body1)
            Slider(value = size.toFloat(), valueRange = 1f..200f,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).semantics { contentDescription = label },
                onValueChange = { send("brushSize", it.roundToInt().toString()) })
        }
    }
    SwitchPreference(title = stringResource(R.string.coat_marks), checked = model.optBoolean("marks", true),
        onCheckedChange = { send("showmarks", "") })
    if (locating) ArrowPreference(title = stringResource(R.string.coat_clear_parts), onClick = { send("clearpart", "") })
    else {
        OverlayDropdownPreference(title = stringResource(R.string.coat_base), items = stringArrayResource(R.array.coat_masks).toList(),
            selectedIndex = masks.indexOf(model.optString("mask")).coerceAtLeast(0), onSelectedIndexChange = { send("maskMode", masks[it]) })
        if (!empty) ArrowPreference(title = stringResource(R.string.coat_auto), onClick = { send("autoSel", "") })
    }
}

@Composable
private fun Colors(model: JSONObject, send: Command) {
    val level = model.optInt("levels", 4)
    OverlayDropdownPreference(title = stringResource(R.string.coat_levels), items = stringArrayResource(R.array.coat_steps).toList(),
        selectedIndex = levels.indexOf(level), onSelectedIndexChange = { send("levels", levels[it].toString()) })
    PercentSlider(stringResource(R.string.coat_strength), model.optInt("strength", 76), 0..100) { send("strength", it.toString()) }
    if (level > 0) PercentSlider(stringResource(R.string.coat_sharpness), model.optInt("sharpness", 65), 0..100) {
        send("sharpness", it.toString())
    }
    SwitchPreference(title = stringResource(R.string.coat_cleanup), checked = model.optBoolean("removeFeatures", true),
        onCheckedChange = { send("withoutFeatures", "") })
}

@Composable
private fun EyeColors(model: JSONObject, send: Command) {
    var eye by remember { mutableIntStateOf(0) }
    SwitchPreference(title = stringResource(R.string.coat_bright), checked = model.optBoolean("enhance", true),
        onCheckedChange = { send("enhance", "") })
    TabRowWithContour(tabs = stringArrayResource(R.array.coat_eyes).toList(), selectedTabIndex = eye, onTabSelected = { eye = it },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp))
    val color = model.optJSONArray("eyes")?.optString(eye)?.removePrefix("#")?.toIntOrNull(16) ?: return
    key(eye) {
        Palette(R.string.pet_eye_color, color) { send("eye$eye", if (it == 0) "auto" else "#%06x".format(it)) }
    }
}

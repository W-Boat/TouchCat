package io.github.wboat.touchcat.ui

import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.PetStyle
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.engine.NativeCat
import io.github.wboat.touchcat.petPresets
import io.github.wboat.touchcat.withoutPreset
import io.github.wboat.touchcat.profiles.PetLibraryData
import io.github.wboat.touchcat.profiles.PhotoTextures
import io.github.wboat.touchcat.profiles.characters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

private data class Appearance(val coat: Int, val style: PetStyle, val angle: Float = 2f)
private data class Choice(val id: String, val label: String, val look: Appearance)

// A still frame, never a running Animation per cell. Limit memory across all entry points.
private object Portraits {
    private val frames = LruCache<Appearance, ImageBitmap>(40)
    private val mutex = Mutex()
    fun cached(look: Appearance): ImageBitmap? = frames.get(look)

    suspend fun render(look: Appearance, root: java.io.File) = withContext(Dispatchers.Default) {
        mutex.withLock {
            cached(look)?.let { return@withLock it }
            val handle = NativeCat.create(320f, 320f)
            try {
                val pet = createBitmap(480, 480)
                val toy = createBitmap(480, 480)
                val info = FloatArray(NativeCat.FRAME_FLOATS)
                if (look.style.texture.isNotEmpty()) NativeCat.setPhoto(handle, PhotoTextures(root).load(look.style.texture))
                // Long trails and shadows should not determine the scale of a portrait.
                NativeCat.applySettings(handle, CatSettings(coat = look.coat, style = look.style.copy(hero = 0)), false)
                NativeCat.preview(handle, 3, look.angle, false, .22f)
                NativeCat.frame(handle, 1500L, 0f, pet, toy, info)
                toy.recycle()
                val scale = pet.width / info[12].coerceAtLeast(1f)
                val left = (info[7] * scale - 12).toInt().coerceIn(0, pet.width - 1)
                val top = (info[8] * scale - 8).toInt().coerceIn(0, pet.height - 1)
                val right = (info[9] * scale + 15).toInt().coerceIn(left + 1, pet.width)
                val bottom = (info[10] * scale + 13).toInt().coerceIn(top + 1, pet.height)
                val crop = android.graphics.Bitmap.createBitmap(pet, left, top, right - left, bottom - top)
                if (crop !== pet) pet.recycle()
                crop.asImageBitmap().also { frames.put(look, it) }
            } finally {
                NativeCat.destroy(handle)
            }
        }
    }
}

@Composable
internal fun PetPortrait(coat: Int, style: PetStyle, modifier: Modifier, angle: Float = 2f) {
    val root = LocalContext.current.filesDir
    val look = remember(coat, style, angle) { Appearance(coat, style, angle) }
    key(look) {
        val image by produceState(Portraits.cached(look), look) {
            if (value == null) value = Portraits.render(look, root)
        }
        val frame = image
        if (frame != null) Image(frame, contentDescription = null, modifier = modifier) else Spacer(modifier)
    }
}

@Composable
internal fun PortraitOption(coat: Int, style: PetStyle, label: String, active: Boolean,
    modifier: Modifier, angle: Float = 2f, select: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Column(modifier.clip(RoundedCornerShape(16.dp))
        .then(if (active) Modifier.background(colors.primary.copy(alpha = .12f)) else Modifier)
        .selectable(active, role = Role.RadioButton, onClick = select)
        .padding(horizontal = 3.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        PetPortrait(coat, style, Modifier.fillMaxWidth().height(74.dp), angle)
        Text(label, style = MiuixTheme.textStyles.body2, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (active) colors.primary else colors.onSurface)
    }
}

@Composable
internal fun PetGallery(settings: CatSettings, change: (CatSettings) -> Unit, presets: Boolean = false,
    close: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(if (presets) 1 else 0) }
    var showHandDrawn by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current.applicationContext
    val source = remember(context) { context.characters().catch { emit(PetLibraryData()) } }
    val library by source.collectAsStateWithLifecycle(PetLibraryData())
    val names = stringArrayResource(R.array.settings_coats)
    val choices = when (tab) {
        0 -> names.mapIndexed { i, name -> Choice(i.toString(), name, Appearance(i, settings.style.copy(texture = ""))) }
        1 -> listOf(Choice("none", stringResource(R.string.pet_no_preset),
            Appearance(settings.coat, settings.style.withoutPreset(settings.coat)))) +
            petPresets.filter { it.style.hero >= 7 }.map {
                Choice(it.id, it.name, Appearance(it.coat, it.style, 26f))
            }
        else -> library.characters.sortedByDescending { it.id in library.favorites }.map {
            Choice(it.id, it.name, Appearance(it.coat, it.style))
        }
    }
    fun LazyGridScope.options(entries: List<Choice>) {
        items(entries, key = { it.id }) { item ->
            val active = item.look.coat == settings.coat && item.look.style == settings.style
            PortraitOption(item.look.coat, item.look.style, item.label, active,
                Modifier.fillMaxWidth(), item.look.angle) {
                change(settings.copy(coat = item.look.coat, style = item.look.style))
                close()
            }
        }
    }
    WindowDialog(show = true, onDismissRequest = close, maxWidth = 520.dp) {
        Column(Modifier.fillMaxWidth()) {
            TabRowWithContour(tabs = listOf(stringResource(R.string.settings_coat), stringResource(R.string.pet_templates),
                stringResource(R.string.pet_presets)), selectedTabIndex = tab, onTabSelected = { tab = it },
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp))
            if (tab == 0) PhotoImport(settings, change, close)
            if (choices.isEmpty()) Text(stringResource(R.string.pet_library_empty),
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 40.dp))
            else key(tab) {
                LazyVerticalGrid(columns = GridCells.Adaptive(86.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 432.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    options(choices)
                    if (tab == 1) {
                        item(key = "hand-drawn", span = { GridItemSpan(maxLineSpan) }) {
                            TextButton(
                                text = stringResource(if (showHandDrawn) R.string.pet_hide_hand_drawn else R.string.pet_show_hand_drawn),
                                onClick = { showHandDrawn = !showHandDrawn },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (showHandDrawn) options(petPresets.filter { it.style.hero < 7 }.map {
                            Choice(it.id, it.name, Appearance(it.coat, it.style))
                        })
                    }
                }
            }
        }
    }
}

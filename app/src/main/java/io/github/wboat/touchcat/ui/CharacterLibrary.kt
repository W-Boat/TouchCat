package io.github.wboat.touchcat.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.petPresets
import io.github.wboat.touchcat.withoutPreset
import io.github.wboat.touchcat.profiles.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.catch
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Close
import top.yukonga.miuix.kmp.icon.extended.*
import top.yukonga.miuix.kmp.menu.OverlayIconDropdownMenu
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

private enum class Edit { New, Rename, Update, Remove }

@Composable
internal fun CharacterLibrary(value: CatSettings, change: (CatSettings) -> Unit) {
    val context = LocalContext.current.applicationContext
    val resolver = context.contentResolver
    val textures = remember(context) { PhotoTextures(context.filesDir) }
    val scope = rememberCoroutineScope()
    fun feedback(id: Int) = Toast.makeText(context, id, Toast.LENGTH_SHORT).show()
    val source = remember(context) { context.characters().catch { feedback(R.string.pet_library_io_error) } }
    val library by source.collectAsStateWithLifecycle(PetLibraryData())
    var favorites by rememberSaveable { mutableStateOf(false) }
    var action by remember { mutableStateOf<Edit?>(null) }
    var current by remember { mutableStateOf<PetLook?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun runIo(failure: Int = R.string.pet_library_io_error, work: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { work() }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { feedback(failure) }
            finally { busy = false }
        }
    }

    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runIo(R.string.pet_library_bad_import) {
            val pack = withContext(Dispatchers.IO) {
                requireNotNull(resolver.openInputStream(uri)).use { textures.readPack(it,
                    PetLibraryCodec.MAX_CHARACTERS - library.characters.size) }
            }
            if (pack.characters.size + library.characters.size > PetLibraryCodec.MAX_CHARACTERS) {
                feedback(R.string.pet_library_full)
            } else {
                context.editCharacters { it.append(pack) }
                favorites = false
                feedback(R.string.pet_library_imported)
            }
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runIo {
            val snapshot = library
            require(snapshot.characters.isNotEmpty() && snapshot.textures.isEmpty())
            withContext(Dispatchers.IO) {
                requireNotNull(resolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(PetLibraryCodec.encode(snapshot)) }
            }
            Toast.makeText(context, context.getString(R.string.pet_library_exported, snapshot.characters.size), Toast.LENGTH_SHORT).show()
        }
    }
    val archive = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) runIo {
            val snapshot = library
            withContext(Dispatchers.IO) {
                requireNotNull(resolver.openOutputStream(uri, "wt")).use { textures.writePack(snapshot, it) }
            }
            Toast.makeText(context, context.getString(R.string.pet_library_exported, snapshot.characters.size), Toast.LENGTH_SHORT).show()
        }
    }
    fun applyLook(look: PetLook) = change(value.copy(coat = look.coat, style = look.style))
    fun edit(next: Edit, look: PetLook? = null) { current = look; action = next }
    var gallery by rememberSaveable { mutableStateOf(false) }
    if (gallery) PetGallery(value, change, presets = true) { gallery = false }
    Card {
        val matched = petPresets.firstOrNull { it.coat == value.coat && it.style == value.style }
        ArrowPreference(title = stringResource(R.string.pet_templates),
            summary = matched?.name ?: stringResource(if (value.style == value.style.withoutPreset(value.coat))
                R.string.pet_no_preset else R.string.pet_customize), onClick = { gallery = true })
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(if (favorites) R.string.pet_library_favorites else R.string.pet_library_all),
            modifier = Modifier.weight(1f), style = MiuixTheme.textStyles.body1)
        IconAction(if (favorites) MiuixIcons.FavoritesFill else MiuixIcons.Favorites,
            if (favorites) R.string.pet_library_all else R.string.pet_library_favorites, primary = favorites) { favorites = !favorites }
        IconAction(MiuixIcons.Import, R.string.pet_library_import) {
            if (library.characters.size >= PetLibraryCodec.MAX_CHARACTERS) feedback(R.string.pet_library_full)
            else load.launch(arrayOf("application/json", "text/plain", "application/zip", "application/x-zip-compressed"))
        }
        IconAction(MiuixIcons.Download, if (library.textures.isEmpty()) R.string.pet_library_export else R.string.pet_export_photos) {
            if (library.characters.isEmpty()) feedback(R.string.pet_library_empty_export)
            else if (library.textures.isEmpty()) save.launch("TouchCat.json")
            else archive.launch("TouchCat.zip")
        }
        IconAction(MiuixIcons.Add, R.string.pet_library_save, primary = true) {
            if (library.characters.size >= PetLibraryCodec.MAX_CHARACTERS) feedback(R.string.pet_library_full) else edit(Edit.New)
        }
    }
    val looks = library.characters.filter { !favorites || it.id in library.favorites }
    if (looks.isEmpty()) Text(stringResource(if (favorites) R.string.pet_library_empty_favorites else R.string.pet_library_empty),
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(16.dp))
    else Card {
        for (look in looks) key(look.id) {
            val starred = look.id in library.favorites
            val applied = look.coat == value.coat && look.style == value.style
            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                PetPortrait(look.coat, look.style, Modifier.padding(end = 8.dp).size(44.dp))
                Text(look.name, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                IconAction(MiuixIcons.Ok, R.string.pet_library_apply, primary = applied) { applyLook(look) }
                IconAction(if (starred) MiuixIcons.FavoritesFill else MiuixIcons.Favorites,
                    if (starred) R.string.pet_library_unfavorite else R.string.pet_library_favorite, primary = starred) {
                    runIo { context.editCharacters { it.toggle(look.id) } }
                }
                OverlayIconDropdownMenu(entry = DropdownEntry(listOf(
                    DropdownItem(text = stringResource(R.string.pet_library_update), onClick = { edit(Edit.Update, look) }),
                    DropdownItem(text = stringResource(R.string.pet_library_rename), onClick = { edit(Edit.Rename, look) }),
                    DropdownItem(text = stringResource(R.string.pet_library_remove), onClick = { edit(Edit.Remove, look) }),
                )), minWidth = 48.dp, minHeight = 48.dp) {
                    Icon(MiuixIcons.More, contentDescription = context.getString(R.string.pet_manage, look.name), modifier = Modifier.size(26.dp))
                }
            }
        }
    }
    val op = action ?: return
    val look = current
    val title = when (op) {
        Edit.New -> R.string.pet_library_save
        Edit.Rename -> R.string.pet_library_rename
        Edit.Update -> R.string.pet_library_update
        Edit.Remove -> R.string.pet_library_delete_confirm
    }
    val name = rememberTextFieldState(look?.name.orEmpty())
    WindowDialog(show = true, title = stringResource(title), onDismissRequest = { action = null }) {
        if (op == Edit.New || op == Edit.Rename) {
            TextField(state = name, modifier = Modifier.fillMaxWidth(), label = stringResource(R.string.pet_library_name),
                lineLimits = TextFieldLineLimits.SingleLine)
        } else Text(look!!.name)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            IconAction(MiuixIcons.Basic.Close, R.string.settings_close) { action = null }
            IconAction(if (op == Edit.Remove) MiuixIcons.Delete else MiuixIcons.Ok, title, primary = true) {
                val requested = name.text.toString().trim()
                if (requested.length !in 1..48) feedback(R.string.pet_library_empty_name)
                else runIo {
                    context.editCharacters { db -> when (op) {
                        Edit.New -> db.save(requested, value.coat, value.style)
                        Edit.Update -> db.save(look!!.name, value.coat, value.style, look.id)
                        Edit.Rename -> db.save(requested, look!!.coat, look.style, look.id)
                        Edit.Remove -> db.remove(look!!.id)
                    } }
                    if (op == Edit.New) favorites = false
                    action = null
                    feedback(when (op) {
                        Edit.New -> R.string.pet_library_saved
                        Edit.Remove -> R.string.pet_library_removed
                        else -> R.string.pet_library_updated
                    })
                }
            }
        }
    }
}

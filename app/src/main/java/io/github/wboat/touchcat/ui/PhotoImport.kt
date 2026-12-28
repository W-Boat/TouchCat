package io.github.wboat.touchcat.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.profiles.PhotoTextures
import kotlinx.coroutines.*
import top.yukonga.miuix.kmp.preference.ArrowPreference

@Composable
internal fun PhotoImport(settings: CatSettings, change: (CatSettings) -> Unit, close: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(settings)
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) scope.launch {
            busy = true
            try {
                val id = withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openInputStream(uri)).use(PhotoTextures(context.filesDir)::importAtlas)
                }
                change(latest.copy(coat = 2, style = latest.style.copy(texture = id, pattern = 0,
                    eyeColor = 0, furColor = 0, accentColor = 0)))
                close()
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { Toast.makeText(context, R.string.pet_photo_error, Toast.LENGTH_LONG).show() }
            finally { busy = false }
        }
    }
    ArrowPreference(title = stringResource(R.string.pet_photo_import), onClick = {
        if (!busy) open.launch(arrayOf("*/*"))
    })
}

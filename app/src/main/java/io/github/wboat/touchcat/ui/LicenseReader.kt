package io.github.wboat.touchcat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wboat.touchcat.R
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Close
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val projects = listOf(
    "CatCursor Native" to "CatCursor-Native.txt",
    "CatCursor" to "CatCursor.txt",
    "Miuix" to "Miuix.txt",
    "kotlinx.serialization" to "Kotlinx-Serialization.txt",
    "Shizuku API" to "Shizuku-API.txt",
    "CatCursorNew" to "CatCursorNew.txt",
    "KuroCat" to "KuroCat.txt",
    "Cat Cursor Windows" to "CatCursor-Windows.txt",
)

@Composable
internal fun LicenseReader(onClose: () -> Unit) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(onBack = onClose)
    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = stringResource(R.string.settings_licenses),
                navigationIcon = {
                    IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                        Icon(MiuixIcons.Basic.Close, contentDescription = stringResource(R.string.settings_close))
                    }
                },
            )
        },
    ) { insets ->
        Box(
            modifier = Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 12.dp)) {
                Card {
                    OverlayDropdownPreference(
                        title = stringResource(R.string.settings_project),
                        items = projects.map { it.first },
                        selectedIndex = selected,
                        onSelectedIndexChange = { selected = it },
                    )
                }
                key(selected) { LicenseText(projects[selected].second) }
            }
        }
    }
}

@Composable
private fun LicenseText(fileName: String) {
    val assets = LocalContext.current.assets
    val error = stringResource(R.string.settings_license_error)
    val paragraphs by produceState<List<String>>(emptyList(), fileName, assets, error) {
        value = withContext(Dispatchers.IO) {
            try {
                assets.open("licenses/$fileName").bufferedReader().use { reader ->
                    reader.readText().split(Regex("\\r?\\n\\s*\\r?\\n"))
                        .map { it.trimIndent() }
                        .filter { it.isNotBlank() }
                }
            } catch (_: IOException) {
                listOf(error)
            }
        }
    }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(paragraphs) { paragraph ->
            Text(text = paragraph, style = MiuixTheme.textStyles.body1, lineHeight = 24.sp)
        }
    }
}

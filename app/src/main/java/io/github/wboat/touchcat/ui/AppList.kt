package io.github.wboat.touchcat.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import io.github.wboat.touchcat.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Close
import top.yukonga.miuix.kmp.icon.extended.Remove
import top.yukonga.miuix.kmp.icon.extended.SelectAll
import top.yukonga.miuix.kmp.preference.CheckboxLocation
import top.yukonga.miuix.kmp.preference.CheckboxPreference

@Composable
internal fun DetailPage(title: String, close: () -> Unit, actions: @Composable RowScope.() -> Unit = {},
                        content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = close)
    Scaffold(topBar = {
        SmallTopAppBar(title = title, actions = actions, navigationIcon = {
            IconAction(MiuixIcons.Basic.Close, R.string.settings_close, onClick = close)
        })
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 680.dp).fillMaxSize().padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally, content = content)
        }
    }
}

@Composable
internal fun AppList(selected: Set<String>?, update: (Set<String>?) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val pm = context.packageManager
    val apps by produceState<List<Pair<String, String>>>(emptyList(), context) {
        value = withContext(Dispatchers.IO) {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .filter { it.activityInfo.packageName != context.packageName }.distinctBy { it.activityInfo.packageName }
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }.sortedBy { it.second.lowercase() }
        }
    }
    val search = rememberTextFieldState()
    val query = search.text.toString().trim()
    val shown = remember(apps, query) { apps.filter { it.first.contains(query, true) || it.second.contains(query, true) } }
    val all = remember(apps) { apps.mapTo(mutableSetOf()) { it.first } }
    val checked = selected ?: all
    DetailPage(stringResource(R.string.apps_title), close) {
        TextField(state = search, modifier = Modifier.fillMaxWidth(), label = stringResource(android.R.string.search_go),
            useLabelAsPlaceholder = true, lineLimits = TextFieldLineLimits.SingleLine)
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${checked.count { it in all }} / ${apps.size}", modifier = Modifier.weight(1f))
            IconAction(MiuixIcons.SelectAll, R.string.select_all) { update(null) }
            IconAction(MiuixIcons.Remove, R.string.select_none) { update(emptySet()) }
        }
        Card {
            LazyColumn(Modifier.fillMaxWidth()) {
                items(shown, key = { it.first }) { (pkg, label) ->
                    val icon by produceState<ImageBitmap?>(null, pkg) {
                        value = withContext(Dispatchers.IO) { runCatching { pm.getApplicationIcon(pkg).toBitmap(120, 120).asImageBitmap() }.getOrNull() }
                    }
                    CheckboxPreference(title = label, summary = pkg, checked = pkg in checked,
                        checkboxLocation = CheckboxLocation.End,
                        startAction = { Box(Modifier.padding(end = 12.dp).size(38.dp)) { icon?.let { Image(it, null, Modifier.fillMaxSize()) } } },
                        onCheckedChange = { update(if (it) checked + pkg else checked - pkg) })
                }
            }
        }
    }
}

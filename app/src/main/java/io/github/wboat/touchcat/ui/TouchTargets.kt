package io.github.wboat.touchcat.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.wboat.touchcat.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Close
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun TouchTargets(selected: Set<String>, update: (Set<String>) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val choices by produceState<List<Pair<String, String>>?>(null, context) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcher, 0).asSequence()
                .filter { it.activityInfo.packageName != context.packageName && it.activityInfo.exported }
                .distinctBy { it.activityInfo.packageName }
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .sortedWith(compareByDescending<Pair<String, String>> { it.first in selected }.thenBy { it.second })
                .toList()
        }
    }
    BackHandler(onBack = close)
    Scaffold(topBar = {
        SmallTopAppBar(title = stringResource(R.string.target_apps), navigationIcon = {
            IconButton(onClick = close, modifier = Modifier.size(48.dp)) {
                Icon(MiuixIcons.Basic.Close, contentDescription = stringResource(R.string.settings_close))
            }
        })
    }) { insets ->
        LazyColumn(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
            item {
                Text(stringResource(R.string.target_explain), style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                if (selected.isNotEmpty()) TextButton(text = stringResource(R.string.target_clear),
                    onClick = { update(emptySet()) }, modifier = Modifier.padding(8.dp))
            }
            items(choices.orEmpty(), key = { it.first }) { (id, name) ->
                SwitchPreference(title = name, checked = id in selected,
                    onCheckedChange = { checked -> update(if (checked) selected + id else selected - id) })
            }
        }
    }
}

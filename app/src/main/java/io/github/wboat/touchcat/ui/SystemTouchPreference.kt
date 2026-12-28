package io.github.wboat.touchcat.ui

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.wboat.touchcat.R
import top.yukonga.miuix.kmp.preference.ArrowPreference

@Composable
internal fun SystemTouchPreference() {
    val context = LocalContext.current
    ArrowPreference(
        title = stringResource(R.string.system_touches),
        summary = stringResource(R.string.system_touches_info),
        onClick = {
            // SHOW_TOUCHES belongs to the system. Leave its state entirely under user control.
            try {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
            } catch (_: RuntimeException) {
                Toast.makeText(context, R.string.system_touches_unavailable, Toast.LENGTH_LONG).show()
            }
        },
    )
}

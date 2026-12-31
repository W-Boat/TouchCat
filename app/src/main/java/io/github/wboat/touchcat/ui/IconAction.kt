package io.github.wboat.touchcat.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun IconAction(image: ImageVector, @StringRes label: Int, primary: Boolean = false,
    enabled: Boolean = true, onClick: () -> Unit) {
    IconAction(image, stringResource(label), primary, enabled, onClick)
}

@Composable
internal fun IconAction(image: ImageVector, description: String, primary: Boolean = false,
    enabled: Boolean = true, onClick: () -> Unit) {
    TooltipBox(text = description) {
        IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp)) {
            Icon(image, contentDescription = description, modifier = Modifier.size(26.dp),
                tint = when {
                    !enabled -> MiuixTheme.colorScheme.onSurface.copy(alpha = .3f)
                    primary -> MiuixTheme.colorScheme.primary
                    else -> MiuixTheme.colorScheme.onSurface
                })
        }
    }
}

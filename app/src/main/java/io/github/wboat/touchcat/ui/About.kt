package io.github.wboat.touchcat.ui

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri
import io.github.wboat.touchcat.R
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun About(openLicenses: () -> Unit, close: () -> Unit) {
    val ctx = LocalContext.current
    val logo = remember(ctx) { ctx.packageManager.getApplicationIcon(ctx.packageName).toBitmap(256, 256).asImageBitmap() }
    val version = remember(ctx) { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName.orEmpty() }
    fun link(path: String) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, "https://github.com/$path".toUri())) } }
    DetailPage(stringResource(R.string.about_title), close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Image(logo, null, Modifier.size(84.dp))
            Text("TouchCat", modifier = Modifier.padding(top = 12.dp), style = MiuixTheme.textStyles.body1, fontSize = androidx.compose.ui.unit.TextUnit(24f, androidx.compose.ui.unit.TextUnitType.Sp))
            Text(version, modifier = Modifier.padding(top = 4.dp, bottom = 32.dp))
            Card {
                ArrowPreference(title = stringResource(R.string.repository), summary = "W-Boat/TouchCat", onClick = { link("W-Boat/TouchCat") })
                ArrowPreference(title = stringResource(R.string.settings_licenses), onClick = openLicenses)
            }
            Text(stringResource(R.string.pet_credits), style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 24.dp, bottom = 8.dp))
            Card {
                ArrowPreference(title = "CatCursor", summary = stringResource(R.string.pet_credits_cursor), onClick = { link("SpaceX-Vision/CatCursor") })
                ArrowPreference(title = "CatCursor Native", summary = stringResource(R.string.pet_credits_native), onClick = { link("Nemo-TuTu/CatCursor-Native") })
                ArrowPreference(title = "CatCursorNew", summary = stringResource(R.string.pet_credits_new), onClick = { link("Solstica/CatCursorNew") })
                ArrowPreference(title = "KuroCat", summary = stringResource(R.string.pet_credits_wardrobe), onClick = { link("qianyiai/KuroCat") })
                ArrowPreference(title = "Cat Cursor Windows", summary = stringResource(R.string.pet_credits_powers), onClick = { link("URBO-SAHA/cat-cursor-windows") })
                ArrowPreference(title = "Miuix", summary = stringResource(R.string.pet_credits_miuix), onClick = { link("compose-miuix-ui/miuix") })
                ArrowPreference(title = "Shizuku API", summary = stringResource(R.string.pet_credits_shizuku), onClick = { link("RikkaApps/Shizuku-API") })
                ArrowPreference(title = "kotlinx.serialization", summary = stringResource(R.string.pet_credits_kotlin), onClick = { link("Kotlin/kotlinx.serialization") })
            }
        }
    }
}

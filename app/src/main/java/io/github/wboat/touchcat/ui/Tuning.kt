package io.github.wboat.touchcat.ui

import android.os.SystemClock
import android.provider.Settings
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wboat.touchcat.CatSettings
import io.github.wboat.touchcat.MotionSettings
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.engine.FrameStats
import io.github.wboat.touchcat.runtime.Session
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Reset
import top.yukonga.miuix.kmp.icon.extended.Tune
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PercentSlider(name: String, value: Int, range: IntRange, change: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(name, style = MiuixTheme.textStyles.body1, modifier = Modifier.weight(1f))
            Text("$value%", style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
        Slider(value = value.toFloat(), valueRange = range.first.toFloat()..range.last.toFloat(),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).semantics { contentDescription = name },
            onValueChange = { change(it.roundToInt()) })
    }
}

@Composable
private fun Adjustments(title: Int, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(title), style = MiuixTheme.textStyles.body1, modifier = Modifier.weight(1f))
        IconAction(MiuixIcons.Tune, title, primary = open) { open = !open }
    }
    AnimatedVisibility(open) { Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), content = content) }
}

@Composable
internal fun MotionPanel(value: CatSettings, change: (CatSettings) -> Unit) {
    Adjustments(R.string.motion_controls) {
        val labels = stringArrayResource(R.array.motion_controls)
        val factors = value.motion.encode()
        for (i in factors.indices) {
            PercentSlider(labels[i], (factors[i] * 100).roundToInt(), if (i == 0) 40..250 else 50..150) {
                factors[i] = it / 100f
                change(value.copy(motion = MotionSettings.decode(factors)))
            }
        }
        Box(Modifier.align(Alignment.End).padding(end = 8.dp)) {
            IconAction(MiuixIcons.Reset, R.string.pet_reset_value) { change(value.copy(motion = MotionSettings())) }
        }
    }
}

@Composable
internal fun PlayPanel(value: CatSettings, change: (CatSettings) -> Unit) {
    if (value.toy < 4) return
    if (value.funEnabled && (value.reactions and 8) != 0) {
        SwitchPreference(title = stringResource(R.string.toy_auto), checked = value.play.automatic,
            onCheckedChange = { change(value.copy(play = value.play.copy(automatic = it))) })
    }
    PercentSlider(stringResource(R.string.toy_energy), value.play.energy, 50..150) {
        change(value.copy(play = value.play.copy(energy = it)))
    }
}

@Composable
internal fun SoundPanel(value: CatSettings, change: (CatSettings) -> Unit) {
    PercentSlider(stringResource(R.string.voice_volume), value.voiceVolume, 0..100) { change(value.copy(voiceVolume = it)) }
    PercentSlider(stringResource(R.string.action_volume), value.actionVolume, 0..100) { change(value.copy(actionVolume = it)) }
}

@Composable
internal fun RuntimePanel() {
    val context = LocalContext.current
    val status by Session.status.collectAsStateWithLifecycle()
    var boot by remember { mutableStateOf(Session.boot(context)) }
    Adjustments(R.string.runtime_controls) {
        var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
        LaunchedEffect(status.since) {
            while (status.since > 0) { now = SystemClock.elapsedRealtime(); delay(1000) }
        }
        val summary = when {
            status.error -> stringResource(R.string.overlay_failed)
            status.waiting -> stringResource(R.string.waiting_access)
            status.paused -> stringResource(R.string.overlay_paused)
            status.since == 0L -> stringResource(R.string.runtime_off)
            else -> stringResource(R.string.runtime_reading, ((now - status.since) / 60_000).coerceAtLeast(0),
                status.restores, FrameStats.fps, FrameStats.targetFps)
        }
        Text(summary, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        SwitchPreference(title = stringResource(R.string.resume_boot), checked = boot,
            onCheckedChange = { boot = it; Session.boot(context, it) })
        val battery = remember { Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) }
        if (battery.resolveActivity(context.packageManager) != null) {
            ArrowPreference(title = stringResource(R.string.battery_settings), summary = stringResource(R.string.battery_help),
                onClick = { runCatching { context.startActivity(battery) } })
        }
    }
}

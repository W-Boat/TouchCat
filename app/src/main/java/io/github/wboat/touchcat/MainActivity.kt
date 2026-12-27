package io.github.wboat.touchcat

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.runtime.getValue
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wboat.touchcat.engine.PreviewView
import io.github.wboat.touchcat.overlay.CatService
import io.github.wboat.touchcat.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    private val app get() = application as TouchCatApp
    private val service get() = Intent(this, CatService::class.java)

    private val overlayGrant = registerForActivityResult(StartActivityForResult()) {
        if (Settings.canDrawOverlays(this)) startCat()
        else Toast.makeText(this, R.string.overlay_denied, Toast.LENGTH_LONG).show()
    }
    private val notifications = registerForActivityResult(RequestPermission()) {
        // Notification permission controls the drawer, not permission to start a foreground service.
        launchService()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by app.settings.collectAsStateWithLifecycle()
            val active by app.serviceActive.collectAsStateWithLifecycle()
            val current = settings ?: return@setContent
            SettingsScreen(current, active, ::setOverlay, app::change) { modifier ->
                AndroidView(
                    factory = { PreviewView(it) },
                    modifier = modifier,
                    update = { it.settings = current },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        app.settingsVisible.value = true
    }

    override fun onResume() {
        super.onResume()
        if (app.serviceActive.value && !Settings.canDrawOverlays(this)) stopService(service)
    }

    override fun onStop() {
        if (!isChangingConfigurations) app.settingsVisible.value = false
        super.onStop()
    }

    private fun setOverlay(enabled: Boolean) {
        when {
            !enabled -> stopService(service)
            Settings.canDrawOverlays(this) -> startCat()
            else -> {
                val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:$packageName".toUri())
                try {
                    overlayGrant.launch(intent)
                } catch (_: ActivityNotFoundException) {
                    try {
                        overlayGrant.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                    } catch (_: ActivityNotFoundException) {
                        showFailure()
                    }
                }
            }
        }
    }

    private fun startCat() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else launchService()
    }

    private fun launchService() {
        if (!Settings.canDrawOverlays(this)) return showFailure()
        try {
            startForegroundService(service)
        } catch (_: SecurityException) {
            showFailure()
        } catch (_: IllegalStateException) {
            showFailure()
        }
    }

    private fun showFailure() = Toast.makeText(this, R.string.overlay_failed, Toast.LENGTH_LONG).show()
}

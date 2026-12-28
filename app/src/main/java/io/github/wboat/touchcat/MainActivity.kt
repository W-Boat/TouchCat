package io.github.wboat.touchcat

import android.Manifest
import android.app.ActivityManager
import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wboat.touchcat.access.AccessModel
import io.github.wboat.touchcat.access.Grant
import io.github.wboat.touchcat.engine.Gesture
import io.github.wboat.touchcat.engine.PreviewView
import io.github.wboat.touchcat.overlay.CatService
import io.github.wboat.touchcat.overlay.CatSignal
import io.github.wboat.touchcat.overlay.CatWallpaper
import io.github.wboat.touchcat.runtime.Session
import io.github.wboat.touchcat.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    private val app get() = application as TouchCatApp
    private val access by viewModels<AccessModel>()
    private val service get() = Intent(this, CatService::class.java)

    private val media = registerForActivityResult(OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val isVideo = withContext(Dispatchers.IO) {
                runCatching {
                    require(uri.scheme == "content")
                    val mime = requireNotNull(contentResolver.getType(uri))
                    require(mime.startsWith("image/") || mime.startsWith("video/"))
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    mime.startsWith("video/")
                }.getOrNull()
            }
            if (isVideo == null) showMediaError()
            else app.settings.value?.let { app.change(it.copy(wallpaperUri = uri.toString(), wallpaperVideo = isVideo,
                cropX = .5f, cropY = .5f, cropZoom = 1f)) }
        }
    }

    private fun selectMedia() {
        runCatching { media.launch(arrayOf("image/*", "video/*")) }.onFailure { showMediaError() }
    }

    private fun showMediaError() = Toast.makeText(this, R.string.wallpaper_media_error, Toast.LENGTH_LONG).show()

    private val overlayGrant = registerForActivityResult(StartActivityForResult()) {
        if (!canStartSelectedMode()) return@registerForActivityResult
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
            val connected by app.scrollConnected.collectAsStateWithLifecycle()
            val testing by app.eventTest.collectAsStateWithLifecycle()
            val current = settings ?: return@setContent
            LaunchedEffect(current.hideFromRecents) { updateRecents(current.hideFromRecents) }
            SettingsScreen(current, active, ::setOverlay, ::applySettings, access, ::managePermission,
                connected, ::openAccessibility, ::applyWallpaper, ::selectMedia, testing,
                { app.eventTest.value = it }) { modifier ->
                AndroidView(
                    factory = { PreviewView(it) },
                    modifier = modifier,
                    update = { it.settings = if (current.follow == FollowMode.SCROLL)
                        current.copy(follow = FollowMode.WINDOW, windowOpacity = current.scrollOpacity) else current },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        app.settingsVisible.value = true
        app.settings.value?.let { updateRecents(it.hideFromRecents) }
    }

    @Suppress("DEPRECATION")
    private fun updateRecents(hide: Boolean) {
        try {
            val tasks = getSystemService(ActivityManager::class.java)?.appTasks.orEmpty()
            val current = tasks.firstOrNull {
                val info = it.taskInfo ?: return@firstOrNull false
                (if (Build.VERSION.SDK_INT >= 29) info.taskId else info.id) == taskId
            } ?: return
            current.setExcludeFromRecents(hide)
        } catch (_: RuntimeException) {
            // The task can disappear while its activity is being recreated.
            if (!isFinishing && !isDestroyed) Toast.makeText(this, R.string.recents_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    // React only to keys delivered to this activity. Leave volume and auto-repeat
    // handling to Android, including when the preview is off screen.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (event.repeatCount == 0 &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) &&
            app.settings.value?.funEnabled == true) {
            val preview = window.decorView.findViewById<PreviewView>(R.id.touchcat_preview)
            if (preview?.renderer != null) preview.renderer?.input(Gesture.MEOW, 0f, 0f, event.eventTime)
            else app.scrollTarget.value?.invoke(CatSignal.Direct(Gesture.MEOW, 0f, 0f))
        }
        return super.onKeyDown(keyCode, event)
    }

    private val holdMs = ViewConfiguration.getLongPressTimeout().toLong()
    private var directTarget: ((CatSignal) -> Unit)? = null
    private val direct by lazy {
        Gesture(ViewConfiguration.get(this).scaledTouchSlop.toFloat(), holdMs) { action, x, y, _ ->
            directTarget?.invoke(CatSignal.Direct(action, x, y))
        }
    }
    private val hold = Runnable {
        if (app.scrollTarget.value === directTarget && !app.eventTest.value && app.settingsVisible.value) {
            direct.hold(android.os.SystemClock.uptimeMillis())
        }
    }

    private fun stopDirectTouch() {
        if (directTarget == null) return
        window.decorView.removeCallbacks(hold)
        direct.cancel(android.os.SystemClock.uptimeMillis())
        directTarget = null
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        // Only observe our own activity. The diagnostic switch intentionally disables this
        // shortcut so the user can try exactly the same event route as an external app.
        val send = app.scrollTarget.value
        if (send == null || app.eventTest.value || !app.settingsVisible.value || event.pointerCount != 1 ||
            event.actionMasked == MotionEvent.ACTION_CANCEL) {
            stopDirectTouch()
        } else if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            stopDirectTouch()
            directTarget = send
            direct.allowYarn = app.settings.value?.yarn == true
            direct.sensitivity = app.settings.value?.motion?.sensitivity ?: 1f
            val yarnToy = app.settings.value?.yarnToy == true
            direct.down(event.getPointerId(0), event.rawX, event.rawY, event.eventTime, yarnToy)
            if (!yarnToy) send(CatSignal.Direct(Gesture.TRACK, event.rawX, event.rawY))
            if (direct.allowYarn) window.decorView.postDelayed(hold, holdMs)
        } else if (directTarget !== send) stopDirectTouch()
        else when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> direct.move(event.rawX, event.rawY, event.eventTime)
            MotionEvent.ACTION_UP -> {
                direct.up(event.rawX, event.rawY, event.eventTime)
                stopDirectTouch()
            }
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onResume() {
        super.onResume()
        access.refresh()
        if (!Settings.canDrawOverlays(this)) stopCat()
    }

    // Opening a settings row never starts the pet, even if access is granted on return.
    private fun managePermission(grant: Grant) {
        val uri = "package:$packageName".toUri()
        val intent = when (grant) {
            Grant.OVERLAY -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, uri)
            Grant.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            Grant.CHECK -> return
        }
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            val fallback = if (grant == Grant.OVERLAY) Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)
            runCatching { startActivity(fallback) }.onFailure { showFailure() }
        } catch (_: SecurityException) {
            showFailure()
        }
    }

    override fun onStop() {
        stopDirectTouch()
        if (!isChangingConfigurations) app.settingsVisible.value = false
        super.onStop()
    }

    private fun applySettings(value: CatSettings) {
        if (app.settings.value?.follow != value.follow) stopCat()
        app.change(value)
    }

    private fun canStartSelectedMode() = when (app.settings.value?.follow) {
        FollowMode.WINDOW -> true
        FollowMode.SCROLL -> app.scrollConnected.value
        else -> false
    }

    private fun openAccessibility() {
        runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .onFailure { Toast.makeText(this, R.string.scroll_unavailable, Toast.LENGTH_LONG).show() }
    }

    private fun applyWallpaper() {
        val live = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
            .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(this, CatWallpaper::class.java))
        runCatching { startActivity(live) }
            .recoverCatching { startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) }
            .onFailure { Toast.makeText(this, R.string.desktop_unavailable, Toast.LENGTH_LONG).show() }
    }

    private fun stopCat() {
        Session.disarm(this)
        stopService(service)
    }

    private fun setOverlay(enabled: Boolean) {
        when {
            !enabled -> stopCat()
            !canStartSelectedMode() -> return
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
        if (!canStartSelectedMode()) return
        if (!Settings.canDrawOverlays(this)) {
            stopCat()
            return showFailure()
        }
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

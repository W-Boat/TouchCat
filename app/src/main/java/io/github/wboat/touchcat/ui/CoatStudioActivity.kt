package io.github.wboat.touchcat.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Bundle
import android.util.Base64
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.view.doOnLayout
import androidx.lifecycle.lifecycleScope
import io.github.wboat.touchcat.COAT_COUNT
import io.github.wboat.touchcat.PetStyle
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.profiles.PhotoTextures
import io.github.wboat.touchcat.overlay.background.decodeWallpaper
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/** Only offline image processing runs in the private WebView. Android presents its pixels. */
class CoatStudioActivity : ComponentActivity() {
    private lateinit var page: WebView
    private val photo = AtomicReference<String>()
    private var model by mutableStateOf(JSONObject())
    private val drawing = mutableStateOf<CoatFrame?>(null)
    private var draft by mutableStateOf<Pair<Int, ByteArray>?>(null)
    private var coat by mutableIntStateOf(2)
    private var busy by mutableStateOf(false)
    private var failed by mutableStateOf(false)
    private val textures by lazy { PhotoTextures(filesDir) }
    private val pick = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        busy = true
        lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) {
                runCatching {
                    require(uri.scheme == "content")
                    // Apply EXIF orientation and downsample before passing pixels to the 1250px editor.
                    val bitmap = decodeWallpaper(this@CoatStudioActivity, uri, 1250, 1250, 1250)
                    try {
                        require(minOf(bitmap.width, bitmap.height) >= 10)
                        val out = ByteArrayOutputStream()
                        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
                        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    } finally { bitmap.recycle() }
                }.getOrNull()
            }
            if (data == null) {
                busy = false
                errorMessage()
            } else {
                photo.set(data)
                command("photo", "")
            }
        }
    }

    private fun errorMessage() = Toast.makeText(this, R.string.coat_error, Toast.LENGTH_LONG).show()

    private fun command(key: String, value: String) {
        if (isDestroyed || isFinishing) return
        page.evaluateJavascript("window.coatCommand(${JSONObject.quote(key)},${JSONObject.quote(value)})", null)
    }

    private fun applyDraft(id: Int) {
        if (busy || !model.optBoolean("valid") || model.optInt("generation") != id) return
        val bytes = draft?.takeIf { it.first == id }?.second ?: return
        val animal = coat
        busy = true
        lifecycleScope.launch {
            val texture = withContext(Dispatchers.IO) { runCatching { textures.importAtlas(bytes.inputStream()) }.getOrNull() }
            if (texture == null) {
                busy = false
                errorMessage()
            } else {
                setResult(RESULT_OK, Intent().putExtra("texture", texture).putExtra("coat", animal))
                finish()
            }
        }
    }

    private inner class Bridge {
        @JavascriptInterface fun takePhoto(): String = photo.getAndSet(null).orEmpty()
        @JavascriptInterface fun confirm(id: Int) = runOnUiThread {
            if (!isDestroyed && !isFinishing) applyDraft(id)
        }
        @JavascriptInterface fun failed() = runOnUiThread {
            if (!isDestroyed && !isFinishing) { busy = false; errorMessage() }
        }
        @JavascriptInterface fun state(json: String) {
            val next = runCatching { JSONObject(json) }.getOrNull() ?: return
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                if (next.optInt("sourceToken") != model.optInt("sourceToken")) {
                    draft = null
                    if (drawing.value?.token != next.optInt("sourceToken")) drawing.value = null
                    busy = false
                }
                if (next.optBoolean("empty")) draft = null
                model = next
            }
        }
        // JavaScript interfaces run on WebView's bridge thread. Only a validated,
        // immutable image crosses onto the UI thread. No photo is written to disk.
        @JavascriptInterface fun frame(stage: Int, token: Int, encoded: String) {
            val next = runCatching {
                require(stage in 0..2 && encoded.length in 1..1_400_000)
                val bytes = Base64.decode(encoded, Base64.NO_WRAP)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (stage == 2) require(bounds.outWidth == 384 && bounds.outHeight == 256)
                else require(bounds.outWidth == 560 && bounds.outHeight == 420)
                val image = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
                CoatFrame(stage, token, image.asImageBitmap())
            }.getOrNull()
            runOnUiThread {
                if (isDestroyed || isFinishing || token < model.optInt("sourceToken")) return@runOnUiThread
                if (next == null) errorMessage() else drawing.value = next
            }
        }
        @JavascriptInterface fun preview(id: Int, encoded: String) {
            val bytes = runCatching {
                require(encoded.length == 393260)
                textures.readAtlas(Base64.decode(encoded, Base64.NO_WRAP).inputStream())
            }.getOrNull()
            runOnUiThread {
                if (isDestroyed || isFinishing || !model.optBoolean("valid") || id != model.optInt("generation")) return@runOnUiThread
                draft = bytes?.let { id to it }
                if (bytes == null) errorMessage()
            }
        }
    }

    @Suppress("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        coat = (savedInstanceState?.getInt("coat") ?: intent.getIntExtra("coat", 2)).takeIf { it in 0 until COAT_COUNT } ?: 2
        val style = PetStyle.decode(intent.getStringExtra("style").orEmpty())
        page = WebView(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            isFocusable = false
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            settings.apply {
                allowFileAccess = false
                allowContentAccess = false
                blockNetworkLoads = true
                javaScriptEnabled = true
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                override fun onPageFinished(view: WebView, url: String) {
                    view.evaluateJavascript("typeof window.coatCommand === 'function'") { failed = it != "true" }
                }
            }
            addJavascriptInterface(Bridge(), "TouchCatStudio")
        }
        setContent {
            MiuixTheme(controller = remember { ThemeController(ColorSchemeMode.System) }) {
                val current = draft?.takeIf { model.optBoolean("valid") && it.first == model.optInt("generation") }?.second
                CoatStudio(page, drawing, model, current, busy, failed, coat, style, { coat = it }, ::command, ::finish) {
                    runCatching { pick.launch(arrayOf("image/*")) }.onFailure { errorMessage() }
                }
            }
        }
        lifecycleScope.launch {
            val html = withContext(Dispatchers.IO) {
                fun asset(path: String) = assets.open(path).bufferedReader().use { it.readText() }
                asset("PhotoCoatStudio.html").replace("/* TOUCHCAT_MOBILE */", asset("CoatCanvas.js"))
            }
            page.doOnLayout {
                if (!isDestroyed && !isFinishing) {
                    page.loadDataWithBaseURL("https://studio.invalid/", html, "text/html", "UTF-8", null)
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("coat", coat)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        photo.set(null)
        page.removeJavascriptInterface("TouchCatStudio")
        super.onDestroy()
        page.destroy()
    }
}

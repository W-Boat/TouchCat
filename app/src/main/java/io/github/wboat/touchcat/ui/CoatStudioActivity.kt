package io.github.wboat.touchcat.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.webkit.*
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.github.wboat.touchcat.R
import io.github.wboat.touchcat.profiles.PhotoTextures

/** Private offline CatCursorNew studio. The only result is a validated local texture ID. */
class CoatStudioActivity : ComponentActivity() {
    private var chooser: ValueCallback<Array<Uri>>? = null
    private lateinit var page: WebView
    private val pick = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        chooser?.onReceiveValue(uri?.takeIf { it.scheme == "content" }?.let { arrayOf(it) })
        chooser = null
    }

    @Suppress("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = WebView(this)
        ViewCompat.setOnApplyWindowInsetsListener(page) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(page)
        page.settings.apply {
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
            javaScriptEnabled = true
        }
        page.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
        }
        page.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                chooser?.onReceiveValue(null)
                chooser = callback
                pick.launch(arrayOf("image/*"))
                return true
            }
        }
        page.addJavascriptInterface(object {
            @JavascriptInterface fun applyCoat(encoded: String) {
                val id = runCatching {
                    require(encoded.length == 393260)
                    PhotoTextures(filesDir).importAtlas(Base64.decode(encoded, Base64.NO_WRAP).inputStream())
                }.getOrNull()
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (id == null) Toast.makeText(this@CoatStudioActivity, R.string.pet_photo_error, Toast.LENGTH_SHORT).show()
                    else {
                        setResult(RESULT_OK, Intent().putExtra("texture", id))
                        finish()
                    }
                }
            }
        }, "TouchCatStudio")
        val html = assets.open("PhotoCoatStudio.html").bufferedReader().use { it.readText() }
        page.loadDataWithBaseURL("https://studio.invalid/", html, "text/html", "UTF-8", null)
    }

    override fun onDestroy() {
        chooser?.onReceiveValue(null)
        page.removeJavascriptInterface("TouchCatStudio")
        page.destroy()
        super.onDestroy()
    }
}

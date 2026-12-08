package dev.luniko.thorsheet

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.view.Display
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch

/**
 * Top screen: the real Archivist web app, full screen. On start it opens the companion
 * panel on the other display (the Thor's bottom screen).
 */
class MainActivity : ComponentActivity() {

    private lateinit var web: WebView
    private lateinit var panelButton: TextView
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private val prefs by lazy { getSharedPreferences("web", Context.MODE_PRIVATE) }

    private val pickFile = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data))
        fileCallback = null
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = updatePanelButton()
        override fun onDisplayRemoved(displayId: Int) = updatePanelButton()
        override fun onDisplayChanged(displayId: Int) = Unit
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        web = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#1A1714"))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val host = request.url.host.orEmpty()
                    if (host == "archivist.gg" || host.endsWith(".archivist.gg")) return false
                    // Anything else (Discord, docs links) opens in the normal browser.
                    try { startActivity(Intent(Intent.ACTION_VIEW, request.url)) } catch (_: ActivityNotFoundException) {}
                    return true
                }

                override fun onPageFinished(view: WebView, url: String) {
                    prefs.edit().putString("lastUrl", url).apply()
                    CookieManager.getInstance().flush()
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(
                    view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams,
                ): Boolean {
                    fileCallback?.onReceiveValue(null)
                    fileCallback = callback
                    return try { pickFile.launch(params.createIntent()); true } catch (_: Exception) { fileCallback = null; false }
                }
            }
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)

        panelButton = TextView(this).apply {
            text = "Panel"
            setTextColor(Color.parseColor("#1A1714"))
            setBackgroundColor(Color.parseColor("#C9A86A"))
            setPadding(28, 16, 28, 16)
            setOnClickListener { startActivity(Intent(this@MainActivity, PanelActivity::class.java)) }
        }

        setContentView(FrameLayout(this).apply {
            addView(web, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            addView(panelButton, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END,
            ).apply { setMargins(0, 0, 24, 24) })
        })

        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl(prefs.getString("lastUrl", null)?.takeIf { it.startsWith(APP) } ?: "$APP#/")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (web.canGoBack()) web.goBack() else finish() }
        })

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                ScreenBus.events.collect { e ->
                    when (e) {
                        is ScreenBus.Event.OpenInWeb -> web.loadUrl(APP + e.hashPath)
                        ScreenBus.Event.ReloadWeb -> web.reload()
                        ScreenBus.Event.CharacterSaved -> Unit
                    }
                }
            }
        }

        getSystemService(DisplayManager::class.java).registerDisplayListener(displayListener, null)
        if (savedInstanceState == null) openPanelOnOtherScreen()
        updatePanelButton()
    }

    private fun otherDisplay(): Display? {
        val dm = getSystemService(DisplayManager::class.java)
        val here = display?.displayId ?: Display.DEFAULT_DISPLAY
        return dm.displays.firstOrNull { it.displayId != here && it.state != Display.STATE_OFF }
    }

    private fun updatePanelButton() {
        // With a second screen the panel lives there; without one, offer a button instead.
        panelButton.visibility = if (otherDisplay() == null) TextView.VISIBLE else TextView.GONE
    }

    private fun openPanelOnOtherScreen() {
        val target = otherDisplay() ?: return
        val intent = Intent(this, PanelActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(target.displayId)
        try {
            startActivity(intent, options.toBundle())
        } catch (e: SecurityException) {
            Toast.makeText(this, "Couldn't open the panel on the other screen", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onDestroy() {
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener)
        web.destroy()
        super.onDestroy()
    }

    companion object {
        const val APP = "https://app.archivist.gg/"
    }
}

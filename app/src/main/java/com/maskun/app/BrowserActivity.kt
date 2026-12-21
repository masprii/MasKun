package com.maskun.app

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebStorage
import android.webkit.WebViewDatabase
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout

open class BrowserActivity : Activity() {
    private lateinit var webView: WebView
    private lateinit var progress: ProgressBar
    private lateinit var titleView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val provider = intent.getStringExtra(EXTRA_PROVIDER).orEmpty()
        val label = intent.getStringExtra(EXTRA_ACCOUNT_LABEL).orEmpty()
        val reset = intent.getBooleanExtra(EXTRA_RESET_PROFILE, false)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(16, 16, 26))
        }
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setBackgroundColor(Color.rgb(27, 27, 42))
        }
        val back = button("‹") { if (::webView.isInitialized && webView.canGoBack()) webView.goBack() }
        val refresh = button("↻") { if (::webView.isInitialized) webView.reload() }
        titleView = TextView(this).apply {
            text = "$label • $provider"
            setTextColor(Color.WHITE)
            textSize = 14f
            maxLines = 1
        }
        toolbar.addView(back, LinearLayout.LayoutParams(dp(48), dp(48)))
        toolbar.addView(titleView, LinearLayout.LayoutParams(0, dp(48), 1f))
        toolbar.addView(refresh, LinearLayout.LayoutParams(dp(48), dp(48)))
        val close = button("✕") { finish() }
        toolbar.addView(close, LinearLayout.LayoutParams(dp(48), dp(48)))
        root.addView(toolbar)

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        root.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 3))

        webView = WebView(this)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        webView.setBackgroundColor(Color.WHITE)
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                return request.url.scheme != "https" && request.url.scheme != "http"
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                titleView.text = view.title?.takeIf { it.isNotBlank() } ?: "$label • $provider"
            }
        }
        root.addView(webView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        // Tombol yang jelas untuk menutup browser dan kembali ke aplikasi MasKun.
        val returnToApp = Button(this).apply {
            text = "Kembali ke MasKun"
            textSize = 14f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(112, 82, 210))
            isAllCaps = false
            setOnClickListener { finish() }
        }
        root.addView(returnToApp, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
        ).apply {
            setMargins(dp(12), dp(8), dp(12), dp(12))
        })

        setContentView(root)

        val url = when (provider.lowercase()) {
            "muse" -> "https://muse.ai"
            else -> "https://claude.ai/"
        }
        if (reset) clearProfileData { webView.loadUrl(url) } else webView.loadUrl(url)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun button(text: String, action: () -> Unit) = Button(this).apply {
        this.text = text
        textSize = 18f
        setTextColor(Color.WHITE)
        setBackgroundColor(Color.TRANSPARENT)
        setOnClickListener { action() }
        isAllCaps = false
    }

    private fun clearProfileData(onCleared: () -> Unit) {
        CookieManager.getInstance().removeAllCookies {
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            WebViewDatabase.getInstance(this).clearFormData()
            WebViewDatabase.getInstance(this).clearHttpAuthUsernamePassword()
            webView.clearCache(true)
            onCleared()
        }
    }

    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_ACCOUNT_ID = "account_id"
        const val EXTRA_ACCOUNT_LABEL = "account_label"
        const val EXTRA_PROVIDER = "provider"
        const val EXTRA_RESET_PROFILE = "reset_profile"
    }
}

class BrowserProfile1Activity : BrowserActivity()
class BrowserProfile2Activity : BrowserActivity()
class BrowserProfile3Activity : BrowserActivity()
class BrowserProfile4Activity : BrowserActivity()
class BrowserProfile5Activity : BrowserActivity()
class BrowserProfile6Activity : BrowserActivity()
class BrowserProfile7Activity : BrowserActivity()
class BrowserProfile8Activity : BrowserActivity()

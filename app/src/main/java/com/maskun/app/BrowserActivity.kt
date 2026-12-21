package com.maskun.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.graphics.Color
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executor

open class BrowserActivity : Activity() {
    private lateinit var webView: WebView
    private lateinit var progress: ProgressBar
    private lateinit var titleView: TextView
    private var proxyHost = ""
    private var proxyUsername = ""
    private var proxyPassword = ""
    private var proxyType = "HTTP"
    private var proxyApplied = false
    private var failureDialogShown = false
    private var targetUrl = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val provider = intent.getStringExtra(EXTRA_PROVIDER).orEmpty()
        val label = intent.getStringExtra(EXTRA_ACCOUNT_LABEL).orEmpty()
        val reset = intent.getBooleanExtra(EXTRA_RESET_PROFILE, false)
        val proxyEnabled = intent.getBooleanExtra(EXTRA_PROXY_ENABLED, false)
        proxyType = intent.getStringExtra(EXTRA_PROXY_TYPE).orEmpty().ifBlank { "HTTP" }
        proxyHost = intent.getStringExtra(EXTRA_PROXY_HOST).orEmpty()
        val proxyPort = intent.getStringExtra(EXTRA_PROXY_PORT).orEmpty()
        proxyUsername = intent.getStringExtra(EXTRA_PROXY_USERNAME).orEmpty()
        proxyPassword = intent.getStringExtra(EXTRA_PROXY_PASSWORD).orEmpty()
        targetUrl = if (provider.equals("Muse", true)) "https://muse.ai" else "https://claude.ai/"

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(16,16,26)) }
        val toolbar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10),dp(8),dp(10),dp(8)); setBackgroundColor(Color.rgb(27,27,42)) }
        titleView = TextView(this).apply { text = label + " • " + provider; setTextColor(Color.WHITE); textSize = 14f; maxLines = 1 }
        toolbar.addView(button("‹") { if (::webView.isInitialized && webView.canGoBack()) webView.goBack() }, LinearLayout.LayoutParams(dp(48),dp(48)))
        toolbar.addView(titleView, LinearLayout.LayoutParams(0,dp(48),1f))
        toolbar.addView(button("↻") { if (::webView.isInitialized) webView.reload() }, LinearLayout.LayoutParams(dp(48),dp(48)))
        toolbar.addView(button("✕") { finish() }, LinearLayout.LayoutParams(dp(48),dp(48)))
        root.addView(toolbar)
        progress = ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply { max=100; visibility=View.GONE }
        root.addView(progress,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,3))

        webView = WebView(this)
        webView.settings.apply {
            javaScriptEnabled=true; domStorageEnabled=true; databaseEnabled=true
            allowFileAccess=false; allowContentAccess=false; javaScriptCanOpenWindowsAutomatically=false
            setSupportMultipleWindows(false); mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        webView.setBackgroundColor(Color.WHITE)
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view:WebView, request:WebResourceRequest):Boolean =
                request.url.scheme != "https" && request.url.scheme != "http"

            override fun onReceivedHttpAuthRequest(view:WebView, handler:HttpAuthHandler, host:String, realm:String) {
                if (proxyApplied && host.equals(proxyHost,true) && proxyUsername.isNotBlank() && proxyPassword.isNotBlank()) {
                    handler.proceed(proxyUsername,proxyPassword)
                } else if (proxyApplied && host.equals(proxyHost,true)) {
                    handler.cancel()
                    runOnUiThread { handleProxyFailure("Proxy meminta autentikasi yang tidak dapat dipenuhi.") }
                } else handler.cancel()
            }

            override fun onReceivedError(view:WebView, request:WebResourceRequest, error:WebResourceError) {
                super.onReceivedError(view,request,error)
                if (request.isForMainFrame && proxyApplied && error.errorCode == WebViewClient.ERROR_PROXY_AUTHENTICATION) {
                    runOnUiThread { handleProxyFailure("Autentikasi proxy ditolak.") }
                }
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view:WebView,newProgress:Int) {
                progress.progress=newProgress
                progress.visibility=if(newProgress in 1..99) View.VISIBLE else View.GONE
                titleView.text=view.title?.takeIf{it.isNotBlank()} ?: label + " • " + provider
            }
        }
        root.addView(webView,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1f))
        root.addView(Button(this).apply {
            text="Kembali ke MasKun"; textSize=14f; setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(112,82,210)); isAllCaps=false; setOnClickListener{finish()}
        },LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(52)).apply{setMargins(dp(12),dp(8),dp(12),dp(12))})
        setContentView(root)

        val launch = { if (reset) clearProfileData { webView.loadUrl(targetUrl) } else webView.loadUrl(targetUrl) }
        if (!proxyEnabled) clearProxyThen(launch)
        else if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            showProxyChoice("Proxy tidak didukung oleh Android System WebView pada perangkat ini.",launch)
        } else {
            val port = proxyPort.toIntOrNull() ?: -1
            testProxyReachability(proxyHost,port) { reachable ->
                if (!reachable) showProxyChoice("Host/port proxy tidak dapat dijangkau. Proxy tidak diterapkan.",launch)
                else applyProxy(proxyPort,launch)
            }
        }
    }

    private fun testProxyReachability(host:String, port:Int, done:(Boolean)->Unit) {
        Thread {
            val reachable = runCatching {
                Socket().use { it.connect(InetSocketAddress(host,port),3500); true }
            }.getOrDefault(false)
            runOnUiThread { if (!isFinishing) done(reachable) }
        }.start()
    }

    private fun applyProxy(port:String, launch:()->Unit) {
        val scheme = when(proxyType.uppercase()) { "HTTPS" -> "https"; "SOCKS5" -> "socks"; else -> "http" }
        try {
            val config = ProxyConfig.Builder().addProxyRule(scheme + "://" + proxyHost + ":" + port).build()
            ProxyController.getInstance().setProxyOverride(config,Executor{it.run()},Runnable{proxyApplied=true;launch()})
        } catch (e:Exception) {
            clearProxyThen { showProxyChoice("Proxy tidak dapat diterapkan: " + (e.message ?: "kesalahan konfigurasi") + ".",launch) }
        }
    }

    private fun handleProxyFailure(reason:String) {
        if (failureDialogShown || isFinishing) return
        failureDialogShown=true
        webView.stopLoading()
        clearProxyThen {
            AlertDialog.Builder(this).setTitle("Proxy gagal digunakan")
                .setMessage(reason + "\nProxy telah dihapus. Lanjutkan membuka situs tanpa proxy?")
                .setPositiveButton("Lanjut tanpa proxy") { _,_ ->
                    proxyUsername=""; proxyPassword=""
                    webView.loadUrl(targetUrl)
                }
                .setNegativeButton("Batalkan") { _,_ -> finish() }
                .setOnCancelListener { finish() }.show()
        }
    }

    private fun showProxyChoice(message:String, launch:()->Unit) {
        clearProxyThen {
            AlertDialog.Builder(this).setTitle("Proxy tidak tersedia")
                .setMessage(message + "\\nLanjutkan membuka situs tanpa proxy?")
                .setPositiveButton("Lanjut tanpa proxy") { _,_ -> launch() }
                .setNegativeButton("Batalkan") { _,_ -> finish() }
                .setOnCancelListener { finish() }.show()
        }
    }

    private fun clearProxyThen(done:()->Unit) {
        proxyApplied=false
        if (!runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE) }.getOrDefault(false)) {
            done(); return
        }
        try {
            ProxyController.getInstance().clearProxyOverride(Executor{it.run()},Runnable{done()})
        } catch (_:Exception) { done() }
    }

    private fun dp(value:Int)=(value*resources.displayMetrics.density).toInt()
    private fun button(text:String,action:()->Unit)=Button(this).apply {
        this.text=text; textSize=18f; setTextColor(Color.WHITE); setBackgroundColor(Color.TRANSPARENT)
        setOnClickListener{action()}; isAllCaps=false
    }

    private fun clearProfileData(done:()->Unit) {
        CookieManager.getInstance().removeAllCookies {
            CookieManager.getInstance().flush(); WebStorage.getInstance().deleteAllData()
            WebViewDatabase.getInstance(this).clearFormData()
            WebViewDatabase.getInstance(this).clearHttpAuthUsernamePassword()
            webView.clearCache(true); done()
        }
    }

    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }
    override fun onDestroy() {
        if (::webView.isInitialized) {
            (webView.parent as? ViewGroup)?.removeView(webView); webView.stopLoading(); webView.destroy()
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_ACCOUNT_ID="account_id"
        const val EXTRA_ACCOUNT_LABEL="account_label"
        const val EXTRA_PROVIDER="provider"
        const val EXTRA_RESET_PROFILE="reset_profile"
        const val EXTRA_PROXY_ENABLED="proxy_enabled"
        const val EXTRA_PROXY_TYPE="proxy_type"
        const val EXTRA_PROXY_HOST="proxy_host"
        const val EXTRA_PROXY_PORT="proxy_port"
        const val EXTRA_PROXY_USERNAME="proxy_username"
        const val EXTRA_PROXY_PASSWORD="proxy_password"
    }
}
class BrowserProfile1Activity:BrowserActivity()
class BrowserProfile2Activity:BrowserActivity()
class BrowserProfile3Activity:BrowserActivity()
class BrowserProfile4Activity:BrowserActivity()
class BrowserProfile5Activity:BrowserActivity()
class BrowserProfile6Activity:BrowserActivity()
class BrowserProfile7Activity:BrowserActivity()
class BrowserProfile8Activity:BrowserActivity()

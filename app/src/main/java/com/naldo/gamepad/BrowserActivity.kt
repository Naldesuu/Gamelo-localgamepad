package com.naldo.gamepad

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset

/**
 * Navegador do app. O controle virtual é instalado em 3 camadas, conforme o que o WebView suporta:
 *  1) script no início de cada documento (androidx.webkit DOCUMENT_START_SCRIPT);
 *  2) script inserido no HTML da página principal (interceptando o pedido);
 *  3) injeção ao começar/terminar de carregar (serve de reforço).
 */
class BrowserActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var url: EditText
    private lateinit var info: TextView
    private var layer = 2

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val prefs = getSharedPreferences("gp", MODE_PRIVATE)
        val js = GamepadJs.script(prefs.getInt("pad_id", 0))
        val d = resources.displayMetrics.density

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding((6 * d).toInt(), (4 * d).toInt(), (6 * d).toInt(), 0)
        }
        url = EditText(this).apply {
            setSingleLine(true); textSize = 14f; hint = "Endereço ou busca"
            imeOptions = EditorInfo.IME_ACTION_GO
            setText(prefs.getString("browser_home", "")?.takeIf { it.isNotBlank() }
                ?: prefs.getString("browser_url", "https://hardwaretester.com/gamepad"))
            setOnEditorActionListener { _, _, _ -> go(); true }
        }
        top.addView(url, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(Button(this).apply { text = "Ir"; isAllCaps = false; setOnClickListener { go() } })
        top.addView(Button(this).apply {
            text = "🎮"; isAllCaps = false
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@BrowserActivity)) {
                    Toast.makeText(this@BrowserActivity, "Permita a sobreposição na tela inicial do app", Toast.LENGTH_LONG).show()
                } else startForegroundService(Intent(this@BrowserActivity, OverlayService::class.java))
            }
        })
        info = TextView(this).apply { textSize = 11f; setPadding((8 * d).toInt(), 0, (8 * d).toInt(), (2 * d).toInt()) }
        web = WebView(this)
        root.addView(top)
        root.addView(info)
        root.addView(web, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
        }
        if (prefs.getBoolean("desktop_mode", false)) {
            web.settings.userAgentString =
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        web.webChromeClient = WebChromeClient()

        // escolhe a camada de injeção
        val ver = try { WebView.getCurrentWebViewPackage()?.versionName } catch (_: Throwable) { null } ?: "?"
        layer = 2
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(web, js, setOf("*"))
                layer = 1
            }
        } catch (_: Throwable) { layer = 2 }
        info.text = "WebView $ver · camada $layer (" +
            (if (layer == 1) "script no início da página" else "script no HTML da página + injeção ao carregar") + ")"

        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, u: String, favicon: Bitmap?) {
                url.setText(u)
                prefs.edit().putString("browser_url", u).apply()
                if (layer == 2) view.evaluateJavascript(js, null)
            }

            override fun onPageFinished(view: WebView, u: String) {
                if (layer == 2) view.evaluateJavascript(js, null)
            }

            override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): WebResourceResponse? {
                if (layer != 2 || !req.isForMainFrame || req.method != "GET") return null
                val u = req.url.toString()
                if (!u.startsWith("http")) return null
                return try {
                    val c = URL(u).openConnection() as HttpURLConnection
                    c.instanceFollowRedirects = true
                    c.connectTimeout = 15000; c.readTimeout = 20000
                    req.requestHeaders.forEach { (k, v) -> if (!k.equals("Accept-Encoding", true)) c.setRequestProperty(k, v) }
                    CookieManager.getInstance().getCookie(u)?.let { c.setRequestProperty("Cookie", it) }
                    val ct = c.contentType ?: ""
                    if (!ct.contains("text/html", true)) { c.disconnect(); return null }
                    c.headerFields["Set-Cookie"]?.forEach { CookieManager.getInstance().setCookie(u, it) }
                    val cs = Regex("charset=([^;]+)", RegexOption.IGNORE_CASE).find(ct)?.groupValues?.get(1)?.trim() ?: "utf-8"
                    val charset = Charset.forName(cs)
                    val html = c.inputStream.readBytes().toString(charset)
                    val out = injectHtml(html, "<script>" + js + "</script>")
                    WebResourceResponse("text/html", cs, 200, "OK", emptyMap(), ByteArrayInputStream(out.toByteArray(charset)))
                } catch (_: Throwable) {
                    null
                }
            }
        }
        web.loadUrl(normalize(url.text.toString()))
    }

    private fun injectHtml(html: String, tag: String): String {
        val h = Regex("<head(\\s[^>]*)?>", RegexOption.IGNORE_CASE).find(html)
            ?: Regex("<html(\\s[^>]*)?>", RegexOption.IGNORE_CASE).find(html)
        if (h != null) { val i = h.range.last + 1; return html.substring(0, i) + tag + html.substring(i) }
        return tag + html
    }

    private fun normalize(t0: String): String {
        val t = t0.trim()
        return when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            t.contains(" ") || !t.contains(".") -> "https://www.google.com/search?q=" + Uri.encode(t)
            else -> "https://$t"
        }
    }

    private fun go() { web.loadUrl(normalize(url.text.toString())) }

    override fun onResume() {
        super.onResume()
        web.onResume()
        GamepadHub.web = web
        GamepadHub.browserActive = true
    }

    override fun onPause() {
        GamepadHub.browserActive = false
        GamepadHub.releaseAll()
        GamepadHub.web = null
        web.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}

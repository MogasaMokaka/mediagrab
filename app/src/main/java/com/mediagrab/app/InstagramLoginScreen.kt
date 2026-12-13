package com.mediagrab.app

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri

private const val HOME = "https://www.instagram.com/"
private const val LOGIN = "https://www.instagram.com/accounts/login/"

fun clearWebViewCookies() = CookieManager.getInstance().removeAllCookies(null)

/** Instagram's own login page. The app only reads the session cookies afterwards, never the password. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InstagramLoginScreen(vm: MainViewModel) {
    BackHandler { vm.open(Screen.SETTINGS) }
    var host by remember { mutableStateOf("www.instagram.com") }
    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(host, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { vm.open(Screen.SETTINGS) }) { Text("Cancel") }
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        webViewClient = object : WebViewClient() {
                            private var done = false

                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                request.url.scheme != "https" // ignore "open in app" links

                            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                                host = url.toUri().host.orEmpty()
                            }

                            override fun onPageFinished(view: WebView, url: String) = check(view)

                            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) =
                                check(view)

                            private fun check(view: WebView) {
                                if (done) return
                                val cookies = InstagramCookies.fromHeader(
                                    CookieManager.getInstance().getCookie(HOME), System.currentTimeMillis() / 1000,
                                ) ?: return
                                done = true
                                vm.saveInstagram(cookies, view.settings.userAgentString)
                            }
                        }
                        // Start clean, so an expired session is not captured again.
                        CookieManager.getInstance().removeAllCookies { loadUrl(LOGIN) }
                    }
                },
                onRelease = { it.destroy() },
            )
        }
    }
}

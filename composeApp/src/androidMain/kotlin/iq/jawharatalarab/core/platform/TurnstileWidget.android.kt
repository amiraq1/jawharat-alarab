package iq.jawharatalarab.core.platform

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import iq.jawharatalarab.core.config.AppConfig

class TurnstileJsBridge(
    private val onToken: (String) -> Unit,
    private val onError: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onVerified(token: String) {
        mainHandler.post { onToken(token) }
    }

    @JavascriptInterface
    fun onExpired() {
        mainHandler.post { onToken("") }
    }

    @JavascriptInterface
    fun onFailed(code: String) {
        mainHandler.post { onError(code) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun TurnstileChallengeWidget(
    siteKey: String,
    resetSignal: Int,
    onToken: (String) -> Unit,
    onError: (String) -> Unit
) {
    val currentOnToken by rememberUpdatedState(onToken)
    val currentOnError by rememberUpdatedState(onError)
    val lastResetSignal = remember { intArrayOf(resetSignal) }
    val html = remember(siteKey) { buildTurnstileHtml(siteKey, isIos = false) }

    AndroidView(
        modifier = Modifier.fillMaxWidth().height(96.dp),
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webViewClient = WebViewClient()
                addJavascriptInterface(
                    TurnstileJsBridge(
                        onToken = { currentOnToken(it) },
                        onError = { currentOnError(it) }
                    ),
                    "TurnstileBridge"
                )
                loadDataWithBaseURL(
                    AppConfig.TURNSTILE_BASE_URL,
                    html,
                    "text/html",
                    "UTF-8",
                    null
                )
            }
        },
        update = { webView ->
            if (lastResetSignal[0] != resetSignal) {
                lastResetSignal[0] = resetSignal
                webView.evaluateJavascript(
                    "window.resetTurnstileWidget && window.resetTurnstileWidget();",
                    null
                )
            }
        },
        onRelease = { webView ->
            webView.removeJavascriptInterface("TurnstileBridge")
            webView.destroy()
        }
    )
}

package iq.jawharatalarab.core.platform

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitView
import iq.jawharatalarab.core.config.AppConfig
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import platform.Foundation.NSURL
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKScriptMessageHandlerProtocol
import platform.WebKit.WKUserContentController
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.darwin.NSObject

@OptIn(ExperimentalForeignApi::class, ExperimentalComposeUiApi::class)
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
    val html = remember(siteKey) { buildTurnstileHtml(siteKey, isIos = true) }

    UIKitView(
        modifier = Modifier.fillMaxWidth().height(96.dp),
        factory = {
            val controller = WKUserContentController()
            val handler = object : NSObject(), WKScriptMessageHandlerProtocol {
                override fun userContentController(
                    userContentController: WKUserContentController,
                    didReceiveScriptMessage: WKScriptMessage
                ) {
                    val body = didReceiveScriptMessage.body as? String ?: return
                    when {
                        body.startsWith("TOKEN:") -> currentOnToken(body.removePrefix("TOKEN:"))
                        body == "EXPIRED" -> currentOnToken("")
                        body.startsWith("ERROR:") -> currentOnError(body.removePrefix("ERROR:"))
                    }
                }
            }
            controller.addScriptMessageHandler(handler, name = "turnstile")
            val config = WKWebViewConfiguration().apply {
                userContentController = controller
            }
            WKWebView(frame = platform.CoreGraphics.CGRectZero.readValue(), configuration = config).apply {
                loadHTMLString(html, baseURL = NSURL.URLWithString(AppConfig.TURNSTILE_BASE_URL))
            }
        },
        update = { webView ->
            if (lastResetSignal[0] != resetSignal) {
                lastResetSignal[0] = resetSignal
                webView.evaluateJavaScript(
                    "window.resetTurnstileWidget && window.resetTurnstileWidget();",
                    completionHandler = null
                )
            }
        },
        onRelease = { webView ->
            webView.configuration.userContentController.removeScriptMessageHandlerForName("turnstile")
        }
    )
}

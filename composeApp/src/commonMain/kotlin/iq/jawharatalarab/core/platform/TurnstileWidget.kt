package iq.jawharatalarab.core.platform

import androidx.compose.runtime.Composable

@Composable
expect fun TurnstileChallengeWidget(
    siteKey: String,
    resetSignal: Int,
    onToken: (String) -> Unit,
    onError: (String) -> Unit
)

internal fun buildTurnstileHtml(siteKey: String, isIos: Boolean): String {
    val onSuccessJs = if (isIos) {
        "window.webkit.messageHandlers.turnstile.postMessage('TOKEN:' + token);"
    } else {
        "TurnstileBridge.onVerified(token);"
    }
    val onExpiredJs = if (isIos) {
        "window.webkit.messageHandlers.turnstile.postMessage('EXPIRED');"
    } else {
        "TurnstileBridge.onExpired();"
    }
    val onErrorJs = if (isIos) {
        "window.webkit.messageHandlers.turnstile.postMessage('ERROR:' + String(code));"
    } else {
        "TurnstileBridge.onFailed(String(code));"
    }
    return """
        <!DOCTYPE html>
        <html lang="ar" dir="rtl">
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1.0" />
          <script src="https://challenges.cloudflare.com/turnstile/v0/api.js" async defer></script>
          <style>body{margin:0;display:flex;justify-content:center;align-items:center;background:transparent;}</style>
        </head>
        <body>
          <div class="cf-turnstile"
               data-sitekey="$siteKey"
               data-language="ar"
               data-callback="onTurnstileSuccess"
               data-expired-callback="onTurnstileExpired"
               data-error-callback="onTurnstileError"></div>
          <script>
            function onTurnstileSuccess(token) { $onSuccessJs }
            function onTurnstileExpired() { $onExpiredJs }
            function onTurnstileError(code) { $onErrorJs }
            window.resetTurnstileWidget = function() {
              if (window.turnstile) {
                window.turnstile.reset();
              } else {
                location.reload();
              }
            };
          </script>
        </body>
        </html>
    """.trimIndent()
}

package iq.jawharatalarab.core.platform

import kotlin.experimental.ExperimentalNativeApi
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.UIKit.UIApplication

actual fun generateRequestId(): String = NSUUID().UUIDString().lowercase()

actual fun openExternalUrl(url: String) {
    val nsUrl = NSURL.URLWithString(url) ?: return
    UIApplication.sharedApplication.openURL(
        url = nsUrl,
        options = emptyMap<Any?, Any>(),
        completionHandler = null
    )
}

@OptIn(ExperimentalNativeApi::class)
actual fun isReleaseBuild(): Boolean = !kotlin.native.Platform.isDebugBinary

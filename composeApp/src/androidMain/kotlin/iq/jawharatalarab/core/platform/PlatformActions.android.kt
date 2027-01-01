package iq.jawharatalarab.core.platform

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import java.util.UUID

object AndroidContextHolder {
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun get(): Context? = appContext
}

actual fun generateRequestId(): String = UUID.randomUUID().toString()

actual fun openExternalUrl(url: String) {
    val context = AndroidContextHolder.get() ?: return
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

actual fun isReleaseBuild(): Boolean {
    val context = AndroidContextHolder.get() ?: return true
    return (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) == 0
}

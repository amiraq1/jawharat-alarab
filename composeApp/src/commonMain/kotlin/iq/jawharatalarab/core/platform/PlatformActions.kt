package iq.jawharatalarab.core.platform

expect fun generateRequestId(): String
expect fun openExternalUrl(url: String)
expect fun isReleaseBuild(): Boolean

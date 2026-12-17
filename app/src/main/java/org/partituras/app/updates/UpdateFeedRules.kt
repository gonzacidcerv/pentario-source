package org.partituras.app.updates

import java.net.URI

/** Pure rules: testable without Android, rejects cross-site download URL injection. */
internal object UpdateFeedRules {
    fun resolveApk(manifestUrl: URI, link: String): String {
        require(manifestUrl.scheme == "https" && !manifestUrl.host.isNullOrBlank() && manifestUrl.userInfo == null)
        require(link.isNotBlank() && link.length <= 2048)
        val target = manifestUrl.resolve(link).normalize()
        require(target.scheme == "https" &&
            target.host?.equals(manifestUrl.host, ignoreCase = true) == true &&
            target.port == manifestUrl.port && target.userInfo == null &&
            target.query == null && target.fragment == null &&
            target.path.endsWith(".apk", ignoreCase = true)) { "Invalid APK URL" }
        return target.toASCIIString()
    }

    fun validVersion(code: Long, name: String): Boolean =
        code in 1..Int.MAX_VALUE.toLong() && name.length in 1..40 &&
            name.all { it.isLetterOrDigit() || it in ".-_" }
}

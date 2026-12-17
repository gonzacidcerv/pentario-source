package org.partituras.app.updates

import android.content.Context
import android.os.Build
import org.partituras.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/** Optional update notices: one small static HTTPS GET; never uploads a score or device ID. */
data class AvailableUpdate(val versionCode: Long, val versionName: String,
    val apkUrl: String, val notes: String)

object CloudflareUpdates {
    private const val PREFS = "pentario_updates"
    private const val INTERVAL_MS = 24 * 60 * 60 * 1000L
    private const val MAX_BYTES = 16 * 1024
    private val feed = BuildConfig.PENTARIO_UPDATE_URL.trim()

    val configured: Boolean
        get() = BuildConfig.PENTARIO_DISTRIBUTION == "cloudflare" &&
            runCatching { URI(feed).let { it.scheme == "https" && !it.host.isNullOrBlank() && it.userInfo == null } }
                .getOrDefault(false)

    fun automatic(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getBoolean("automatic", true)

    fun setAutomatic(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("automatic", enabled).apply()
    }

    fun shouldCheck(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        if (!configured || !automatic(context)) return false
        val prev = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong("last_checked", 0L)
        return prev <= 0L || now - prev >= INTERVAL_MS || now < prev
    }

    fun installedCode(context: Context): Long {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        @Suppress("DEPRECATION")
        return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    }

    suspend fun check(context: Context, manual: Boolean = false): AvailableUpdate? {
        if (!configured) throw IllegalStateException("Update URL not configured")
        if (!manual && !shouldCheck(context)) return null
        // Also throttle failed automatic checks: do not retry on every app launch.
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("last_checked", System.currentTimeMillis()).apply()
        val manifest = withContext(Dispatchers.IO) {
            val address = URI(feed)
            val connection = (URL(feed).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4000
                readTimeout = 4000
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "PENTARIO-UpdateCheck/1")
                useCaches = false
            }
            try {
                if (connection.responseCode != 200) throw IOException("Update HTTP ${connection.responseCode}")
                val bytes = connection.inputStream.use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(4096)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (output.size() + count > MAX_BYTES) throw IOException("Update manifest too large")
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
                parse(String(bytes, Charsets.UTF_8), address)
            } finally { connection.disconnect() }
        }
        return manifest.takeIf { it.versionCode > installedCode(context) }
    }

    /** Strictly same-origin APK URL; never follow arbitrary download redirects. */
    internal fun parse(json: String, manifestUrl: URI): AvailableUpdate {
        val parsed = JSONObject(json)
        val version = parsed.getLong("versionCode")
        val label = parsed.getString("versionName").trim()
        val link = parsed.getString("apkUrl").trim()
        val notes = parsed.optString("notes", "").take(1500)
        require(UpdateFeedRules.validVersion(version, label))
        return AvailableUpdate(version, label, UpdateFeedRules.resolveApk(manifestUrl, link), notes)
    }
}

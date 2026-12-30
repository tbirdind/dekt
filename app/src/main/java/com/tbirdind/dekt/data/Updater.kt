package com.tbirdind.dekt.data

import android.content.Context
import com.tbirdind.dekt.core.AppVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** A newer version of Dekt on GitHub. */
data class Release(val version: String, val notes: String, val url: String, val size: Long, val sha256: String?)

/** Finds and downloads new versions from Dekt's GitHub releases. Android's own installer does the installing. */
class Updater(private val context: Context) {
    val version: String = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    private val file = File(File(context.cacheDir, "shared"), FILE_NAME)

    /** The newest release, or null if this is already it. */
    suspend fun check(): Release? = withContext(Dispatchers.IO) {
        file.delete()
        val reply = connect("https://api.github.com/repos/$REPO/releases/latest", "application/vnd.github+json") { c ->
            JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        }
        val tag = reply.getString("tag_name")
        if (!AppVersion.isNewer(tag, version)) return@withContext null
        val assets = reply.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.getString("name") == "Dekt.apk" }
            ?: throw IOException("The new version isn't ready to download yet. Try again in a few minutes.")
        val url = apk.getString("browser_download_url")
        if (!url.startsWith("https://github.com/$REPO/releases/download/")) throw IOException("GitHub gave an unexpected download address.")
        val notes = reply.optString("body").lines().filter { !it.startsWith("Open Dekt.apk") }.joinToString("\n").trim()
        val hash = apk.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
        Release(tag.removePrefix("v"), notes, url, apk.getLong("size"), hash)
    }

    /** Downloads [release] and makes sure it arrived whole and really is a newer Dekt. */
    suspend fun download(release: Release, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        file.parentFile?.mkdirs()
        val hash = MessageDigest.getInstance("SHA-256")
        var done = 0L
        try {
            connect(release.url, "application/octet-stream") { c ->
                c.inputStream.use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var shown = 0
                        while (true) {
                            ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            hash.update(buffer, 0, n)
                            done += n
                            val percent = (done * 100 / release.size.coerceAtLeast(1)).toInt()
                            if (percent != shown) { shown = percent; onProgress((percent / 100f).coerceAtMost(1f)) }
                        }
                    }
                }
            }
            val sum = hash.digest().joinToString("") { "%02x".format(it) }
            if (done != release.size || (release.sha256 != null && !sum.equals(release.sha256, ignoreCase = true))) {
                throw IOException("The download didn't arrive whole. Try again.")
            }
            val apk = context.packageManager.getPackageArchiveInfo(file.path, 0)
            if (apk?.packageName != context.packageName || !AppVersion.isNewer(apk.versionName.orEmpty(), version)) {
                throw IOException("That download isn't a newer version of Dekt, so it wasn't installed.")
            }
            file
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
    }

    private inline fun <T> connect(url: String, accept: String, read: (HttpURLConnection) -> T): T {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("User-Agent", "Dekt/$version")
            connection.setRequestProperty("Accept", accept)
            when (val code = connection.responseCode) {
                200 -> return read(connection)
                403, 429 -> throw IOException("GitHub is limiting requests from your network. Try again in an hour.")
                404 -> throw IOException("Dekt can't see its releases on GitHub. If the repo is private, use Open releases page instead.")
                else -> throw IOException("GitHub answered with error $code. Try again later.")
            }
        } catch (e: java.net.UnknownHostException) {
            throw IOException("Couldn't reach GitHub. Check your internet and try again.", e)
        } catch (e: java.net.SocketTimeoutException) {
            throw IOException("GitHub took too long to answer. Try again.", e)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val REPO = "tbirdind/dekt"
        const val RELEASES_PAGE = "https://github.com/$REPO/releases/latest"
        const val FILE_NAME = "Dekt-update.apk"
    }
}

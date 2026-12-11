package app.diecut

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A release newer than the one installed: its version ("1.4.0"), its page, and its APK if one is attached. */
data class AppUpdate(val version: String, val page: String, val apk: String?, val bytes: Long) {
    /** The download's size in MB, rounded up, or null if unknown. */
    val sizeMb: Int? get() = if (bytes <= 0) null else ((bytes + MB - 1) / MB).toInt()

    private companion object {
        const val MB = 1024L * 1024L
    }
}

/** The rules of the update check, apart from Android so they can be tested. */
object UpdateRules {
    const val REPO = "https://github.com/Sayandeep1013/diecut/"
    const val DOWNLOADS = REPO + "releases/download/"

    /** How often the app asks GitHub on its own. */
    const val EVERY_MS = 6 * 60 * 60 * 1000L

    /** How long Later keeps a version from being offered again. */
    const val SNOOZE_MS = 3 * 24 * 60 * 60 * 1000L

    /** Compares "1.10.0" with "1.9" as versions: negative, zero or positive. Anything after a "-" or "+" ("-dev.40") is ignored. */
    fun compare(a: String, b: String): Int {
        fun parts(v: String) = v.trim().removePrefix("v").split('-', '+').first().split('.').map { it.toIntOrNull() ?: 0 }
        val x = parts(a)
        val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    /** [url] if it is an APK attached to one of Diecut's own releases; null otherwise, so nothing else is ever offered for install. */
    fun ours(url: String?): String? = url?.takeIf {
        it.startsWith(DOWNLOADS) && it.endsWith(".apk") && ".." !in it && "%" !in it && "?" !in it && "#" !in it
    }

    /** [url] if it is a page of Diecut's repository, else the latest release's page. */
    fun page(url: String?): String = url?.takeIf { it.startsWith(REPO) && ".." !in it } ?: REPO + "releases/latest"

    /** Whether the app should ask GitHub again: never asked, asked [EVERY_MS] ago, or the clock went back. */
    fun due(checked: Long, now: Long): Boolean = checked <= 0 || checked > now || now - checked >= EVERY_MS

    /**
     * Whether to offer [version] unasked: not once skipped, nor within [SNOOZE_MS] of Later.
     * A newer version than the one put off is offered at once, and so is any if the clock was wound back.
     */
    fun shouldOffer(version: String, skipped: String?, laterVersion: String?, laterUntil: Long, now: Long): Boolean {
        if (skipped == version) return false
        if (laterVersion != version) return true
        return now >= laterUntil || laterUntil - now > SNOOZE_MS
    }
}

/**
 * Whether there is a newer Diecut on GitHub, and getting it. Diecut is not in a store yet, so nothing
 * else tells people a new version is out. Every few hours the app asks GitHub for the latest release:
 * one request, no account, nothing about the person or their widgets in it. It can be turned off.
 */
object AppUpdates {
    private const val API = "https://api.github.com/repos/Sayandeep1013/diecut/releases/latest"
    private const val APK = "application/vnd.android.package-archive"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("update", Context.MODE_PRIVATE)

    fun enabled(ctx: Context): Boolean = prefs(ctx).getBoolean("enabled", true)

    fun setEnabled(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("enabled", on).apply()

    private fun installed(ctx: Context): PackageInfo? = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0) }.getOrNull()

    /**
     * The newer release, or null when this is the latest. Asks GitHub at most every six hours unless
     * [force]; otherwise answers from the last answer. Off the main thread only.
     * @throws IOException when [force] and GitHub can't be reached.
     */
    fun check(ctx: Context, force: Boolean): AppUpdate? {
        if (!force && !enabled(ctx)) return null
        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        val kept = p.getString("latest", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
        val latest = if (!force && kept != null && !UpdateRules.due(p.getLong("checked", 0), now)) {
            kept
        } else {
            val fresh = fetch() ?: if (force) throw IOException("GitHub could not be reached") else return null
            p.edit().putLong("checked", now).putString("latest", fresh.toString()).apply()
            fresh
        }
        return newer(ctx, latest)
    }

    private fun newer(ctx: Context, latest: JSONObject): AppUpdate? {
        val tag = latest.optString("tag").removePrefix("v")
        val mine = installed(ctx)?.versionName ?: return null
        if (tag.isEmpty() || UpdateRules.compare(tag, mine) <= 0) return null
        return AppUpdate(
            version = tag,
            page = UpdateRules.page(latest.optString("page")),
            apk = UpdateRules.ours(latest.optString("apk").ifEmpty { null }),
            bytes = latest.optLong("bytes"),
        )
    }

    /** The latest release as GitHub describes it, cut down to what the check needs; null if it can't be had. */
    private fun fetch(): JSONObject? {
        val conn = URL(API).openConnection() as HttpURLConnection
        return try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("User-Agent", "Diecut")
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            if (conn.responseCode != 200) return null
            val body = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val assets = body.optJSONArray("assets")
            var apk: JSONObject? = null
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    if (a.optString("name").endsWith(".apk")) {
                        apk = a
                        break
                    }
                }
            }
            JSONObject()
                .put("tag", body.optString("tag_name"))
                .put("page", body.optString("html_url"))
                .put("apk", apk?.optString("browser_download_url") ?: "")
                .put("bytes", apk?.optLong("size") ?: 0L)
        } catch (e: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    /** Whether to offer [u] as the app opens (see [UpdateRules.shouldOffer]). */
    fun shouldOffer(ctx: Context, u: AppUpdate): Boolean {
        val p = prefs(ctx)
        return UpdateRules.shouldOffer(u.version, p.getString("skipped", null), p.getString("laterVersion", null), p.getLong("laterUntil", 0), System.currentTimeMillis())
    }

    /** Later: offer [u] again in three days. */
    fun putOff(ctx: Context, u: AppUpdate) = prefs(ctx).edit()
        .putString("laterVersion", u.version).putLong("laterUntil", System.currentTimeMillis() + UpdateRules.SNOOZE_MS).apply()

    /** Skip this version: never offer [u] unasked again. */
    fun skip(ctx: Context, u: AppUpdate) = prefs(ctx).edit().putString("skipped", u.version).apply()

    private fun file(ctx: Context) = File(File(ctx.cacheDir, "update").apply { mkdirs() }, "diecut-update.apk")

    /** Downloads [u]'s APK into the cache, telling [progress] how far (0 to 1, or null while the size is unknown). Off the main thread; cancellable. */
    suspend fun download(ctx: Context, u: AppUpdate, progress: (Float?) -> Unit): File {
        val url = UpdateRules.ours(u.apk) ?: throw IOException("No APK in this release")
        val out = file(ctx)
        out.delete()
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", "Diecut")
            if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: u.bytes
            var done = 0L
            conn.inputStream.use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        progress(if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null)
                    }
                }
            }
            return out
        } catch (e: Exception) {
            out.delete()
            throw e
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Whether [apk] is really a newer Diecut, signed with the same key as this one; Android would refuse
     * anything else, but less clearly. Anything that is not is deleted.
     */
    fun isOwnUpdate(ctx: Context, apk: File): Boolean {
        val pm = ctx.packageManager
        val ok = runCatching {
            @Suppress("DEPRECATION")
            val theirs = pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES) ?: return@runCatching false
            @Suppress("DEPRECATION")
            val mine = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            theirs.packageName == ctx.packageName &&
                theirs.longVersionCode > mine.longVersionCode &&
                signers(theirs).isNotEmpty() && signers(theirs) == signers(mine)
        }.getOrDefault(false)
        if (!ok) apk.delete()
        return ok
    }

    private fun signers(p: PackageInfo): Set<String> {
        val info = p.signingInfo ?: return emptySet()
        val sigs = if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
        return sigs.orEmpty().map { it.toCharsString() }.toSet()
    }

    /** Whether Android lets Diecut open its installer; the first time it doesn't. */
    fun canInstall(ctx: Context): Boolean = ctx.packageManager.canRequestPackageInstalls()

    /** Android's page where Diecut can be allowed to install its updates. */
    fun askToInstall(ctx: Context) {
        runCatching {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /** Opens Android's installer on [apk], which asks for one last tap. */
    fun install(ctx: Context, apk: File): Boolean = runCatching {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, APK)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess
}

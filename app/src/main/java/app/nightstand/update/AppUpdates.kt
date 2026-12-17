package app.nightstand.update

import app.nightstand.i18n.T

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.nightstand.R
import app.nightstand.core.Notifications
import app.nightstand.data.readTextCapped
import app.nightstand.ui.main.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Updates from this project's GitHub Releases, for copies installed from an APK (not the Play Store).
 *
 * Now and then it asks GitHub for the latest release. When that's newer than this copy it says so
 * (a notification, and a card in settings). One tap downloads the release's APK, checks that it's
 * Nightstand, newer, and signed with the same key as this copy, and hands it to Android's own
 * installer. Android shows its usual "Update this app?" prompt, and refuses any APK that isn't signed
 * with the same key, so a tampered download can never be installed.
 *
 * Only GitHub is contacted, and only the request itself is sent (no device or user details).
 */
object AppUpdates {
    private const val TAG = "AppUpdates"
    private const val REPO = "Chenul-Thenuwara/StandBy"
    private const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"
    private const val DOWNLOAD_PREFIX = "https://github.com/$REPO/releases/download/"
    private const val PREFS = "nightstand_update"
    private const val CHECK_EVERY_MS = 12 * 60 * 60 * 1000L
    private const val MAX_APK_BYTES = 150L * 1024 * 1024
    const val CHANNEL = "app_updates"
    private const val NOTIFICATION_ID = 1003

    /** A release on GitHub. */
    data class Release(val version: String, val notes: String, val apkUrl: String, val apkSize: Long, val pageUrl: String)

    sealed interface State {
        /** Not checked yet in this session. */
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val release: Release) : State
        data class Downloading(val release: Release, val progress: Float) : State
        /** Waiting for "Install unknown apps" to be allowed for Nightstand. */
        data class NeedsPermission(val release: Release) : State
        data class Installing(val release: Release) : State
        data class Failed(val message: String, val release: Release? = null) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    /** This copy's version name, e.g. "1.21". */
    fun currentVersion(ctx: Context): String = installedInfo(ctx, 0)?.versionName.orEmpty()

    /**
     * Asks GitHub for the latest release, unless that was done in the last 12 hours ([force] skips
     * the wait). With [notify], posts a notification the first time a new version is seen.
     */
    fun check(ctx: Context, force: Boolean = false, notify: Boolean = false) {
        val app = ctx.applicationContext
        scope.launch {
            mutex.withLock {
                // Don't interrupt a download or install in progress.
                val s = _state.value
                if (s is State.Downloading || s is State.Installing) return@withLock
                val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val now = System.currentTimeMillis()
                if (!force && now - prefs.getLong("last_check", 0L) < CHECK_EVERY_MS) return@withLock
                if (force) _state.value = State.Checking
                try {
                    val release = fetchLatest()
                    prefs.edit().putLong("last_check", now).apply()
                    if (release != null && isNewer(release.version, currentVersion(app))) {
                        _state.value = State.Available(release)
                        if (notify && prefs.getString("notified", null) != release.version) {
                            if (postNotification(app, release)) prefs.edit().putString("notified", release.version).apply()
                        }
                    } else {
                        _state.value = State.UpToDate
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "check", t)
                    // Keep the stored message in English; the UI translates it when it is shown.
                    if (force) _state.value = State.Failed("Couldn't reach GitHub. Check the internet connection and try again.")
                }
            }
        }
    }

    /** Downloads the release, checks it, and asks Android to install it. */
    fun install(ctx: Context, release: Release) {
        val app = ctx.applicationContext
        if (!app.packageManager.canRequestPackageInstalls()) {
            _state.value = State.NeedsPermission(release)
            return
        }
        scope.launch {
            mutex.withLock {
                try {
                    _state.value = State.Downloading(release, 0f)
                    val apk = download(app, release)
                    verify(app, apk)
                    _state.value = State.Installing(release)
                    startInstall(app, apk)
                } catch (e: UpdateException) {
                    _state.value = State.Failed(e.message ?: T("The update didn't work."), release)
                } catch (t: Throwable) {
                    Log.w(TAG, "install", t)
                    _state.value = State.Failed(T("The download didn't finish. Check the internet connection and try again."), release)
                }
            }
        }
    }

    /** Opens the setting that lets Nightstand install its updates ("Install unknown apps"). */
    fun openInstallPermission(ctx: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(intent) }
    }

    /** After returning from that setting: carry on if it's now allowed. */
    fun onReturnFromPermission(ctx: Context) {
        val s = _state.value
        if (s is State.NeedsPermission && ctx.packageManager.canRequestPackageInstalls()) install(ctx, s.release)
    }

    // --- Called by UpdateReceiver ----------------------------------------------------------------------

    internal fun onInstallFinished(success: Boolean, message: String?) {
        val release = (_state.value as? State.Installing)?.release
        _state.value = if (success) State.UpToDate
        else State.Failed(message?.takeIf { it.isNotBlank() } ?: T("The update was cancelled."), release)
    }

    // --- GitHub ----------------------------------------------------------------------------------------

    private class UpdateException(message: String) : Exception(message)

    private fun fetchLatest(): Release? {
        val conn = URL(LATEST_URL).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "Nightstand-app")
            if (conn.responseCode == 404) return null // no releases yet
            if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
            val json = JSONObject(conn.inputStream.readTextCapped(512 * 1024))
            if (json.optBoolean("draft") || json.optBoolean("prerelease")) return null
            val assets = json.optJSONArray("assets") ?: return null
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val url = a.optString("browser_download_url")
                // Only an APK attached to this repository's own releases.
                if (a.optString("name").endsWith(".apk", ignoreCase = true) && url.startsWith(DOWNLOAD_PREFIX)) {
                    return Release(
                        version = json.optString("tag_name").removePrefix("v").removePrefix("V"),
                        notes = json.optString("body"),
                        apkUrl = url,
                        apkSize = a.optLong("size"),
                        pageUrl = json.optString("html_url"),
                    )
                }
            }
            return null
        } finally {
            conn.disconnect()
        }
    }

    /** "1.21" vs "1.20.3" and so on, number by number. */
    internal fun isNewer(candidate: String, current: String): Boolean {
        fun parts(v: String) = v.split('.', '-', '+').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private suspend fun download(ctx: Context, release: Release): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // only ever keep the one being installed
        val file = File(dir, "Nightstand.apk")
        val conn = URL(release.apkUrl).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.instanceFollowRedirects = true // GitHub sends the file from its download servers (https)
            conn.setRequestProperty("User-Agent", "Nightstand-app")
            if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
            if (conn.url.protocol != "https") throw UpdateException(T("The download wasn't secure, so it was stopped."))
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.apkSize
            if (total > MAX_APK_BYTES) throw UpdateException(T("The update file is unexpectedly large, so it wasn't downloaded."))
            var done = 0L
            var lastShown = 0f
            conn.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        done += n
                        if (done > MAX_APK_BYTES) throw UpdateException(T("The update file is unexpectedly large, so it was stopped."))
                        out.write(buf, 0, n)
                        if (total > 0) {
                            val p = (done.toFloat() / total).coerceIn(0f, 1f)
                            if (p - lastShown >= 0.01f) {
                                lastShown = p
                                _state.value = State.Downloading(release, p)
                            }
                        }
                    }
                }
            }
            file
        } finally {
            conn.disconnect()
        }
    }

    /** It must be Nightstand, newer than this copy, and signed with the same key. */
    private fun verify(ctx: Context, apk: File) {
        val pm = ctx.packageManager
        val archive = archiveInfo(pm, apk) ?: throw UpdateException(T("The downloaded file isn't a valid app."))
        if (archive.packageName != ctx.packageName) throw UpdateException(T("The downloaded file isn't Nightstand."))
        val installed = installedInfo(ctx, PackageManager.GET_SIGNING_CERTIFICATES)
            ?: throw UpdateException(T("Couldn't read this copy of Nightstand."))
        if (archive.longVersionCode <= installed.longVersionCode) {
            throw UpdateException(T("This copy is already up to date."))
        }
        val theirs = archive.signingInfo?.apkContentsSigners?.map { it.toByteArray().toList() }?.toSet()
        val ours = installed.signingInfo?.apkContentsSigners?.map { it.toByteArray().toList() }?.toSet()
        // Android refuses an update signed with another key anyway; this just says why up front.
        if (theirs != null && ours != null && theirs != ours) {
            throw UpdateException(
                "This update is signed with a different key than your copy of Nightstand (for example, " +
                    "you installed a copy you built yourself). Uninstall Nightstand, then install the new " +
                    "version from GitHub.",
            )
        }
    }

    private fun startInstall(ctx: Context, apk: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            setSize(apk.length())
            // Once Nightstand has installed an update itself, Android may let later ones through
            // without asking; otherwise it shows its usual prompt.
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("Nightstand.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            // Mutable so the installer can add its result; explicit, so only our receiver gets it.
            val intent = Intent(ctx, UpdateReceiver::class.java).setPackage(ctx.packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pi = PendingIntent.getBroadcast(ctx, id, intent, flags)
            session.commit(pi.intentSender)
        }
    }

    // --- Notification ----------------------------------------------------------------------------------

    fun createChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, T("App updates"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = T("Tells you when a new version of Nightstand is ready to install.")
                setShowBadge(true)
            },
        )
    }

    private fun postNotification(ctx: Context, release: Release): Boolean {
        if (!Notifications.canPost(ctx)) return false
        createChannel(ctx)
        val open = PendingIntent.getActivity(
            ctx, 4, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_standby)
            .setContentTitle("Nightstand ${release.version} is available")
            .setContentText(T("Tap to update."))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build()
        return try {
            NotificationManagerCompat.from(ctx).notify(NOTIFICATION_ID, n)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun cancelNotification(ctx: Context) {
        NotificationManagerCompat.from(ctx).cancel(NOTIFICATION_ID)
    }

    // --- Package info ----------------------------------------------------------------------------------

    private fun installedInfo(ctx: Context, flags: Int): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= 33) ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        else @Suppress("DEPRECATION") ctx.packageManager.getPackageInfo(ctx.packageName, flags)
    }.getOrNull()

    private fun archiveInfo(pm: PackageManager, apk: File): PackageInfo? = runCatching {
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        if (Build.VERSION.SDK_INT >= 33) pm.getPackageArchiveInfo(apk.path, PackageManager.PackageInfoFlags.of(flags.toLong()))
        else @Suppress("DEPRECATION") pm.getPackageArchiveInfo(apk.path, flags)
    }.getOrNull()
}

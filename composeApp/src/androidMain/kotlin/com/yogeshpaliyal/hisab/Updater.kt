package com.yogeshpaliyal.hisab

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.yogeshpaliyal.hisab.ui.UpdateInfo
import com.yogeshpaliyal.hisab.ui.UpdateState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Updates Hisab from GitHub Releases, inside the app: checks the release, downloads the APK
 * and hands it to Android's PackageInstaller (Android still asks the person to confirm).
 *
 * Release builds follow the latest release (tag vX.Y.Z, compared with versionName).
 * Debug builds follow the "latest-master" pre-release (compared by commit, see GIT_SHA).
 * The only network request Hisab makes outside sync, and only to api.github.com / github.com.
 */
class Updater private constructor(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state
    private var apkUrl: String? = null
    private var downloaded: File? = null
    private var downloadedInfo: UpdateInfo? = null
    /** Android's "Update this app?" screen, kept so the app can open it from the foreground. */
    private var pendingConfirm: Intent? = null

    val currentVersion: String =
        if (BuildConfig.DEBUG) "${BuildConfig.VERSION_NAME} (${BuildConfig.GIT_SHA.take(7).ifEmpty { "local" }})"
        else BuildConfig.VERSION_NAME

    fun check(quiet: Boolean) {
        val s = _state.value
        if (s is UpdateState.Checking || s is UpdateState.Downloading || s is UpdateState.Installing) return
        if (quiet && System.currentTimeMillis() - prefs.getLong("lastCheck", 0) < CHECK_EVERY_MS) {
            // Checked recently: just show what we found then, if it was an update.
            restoreAvailable()
            return
        }
        if (BuildConfig.DEBUG && BuildConfig.GIT_SHA.isEmpty()) {
            if (!quiet) _state.value = UpdateState.Failed("Built on this computer: updates are for builds from GitHub")
            return
        }
        if (!quiet) _state.value = UpdateState.Checking
        scope.launch {
            val result = runCatching { fetchRelease() }
            prefs.edit().putLong("lastCheck", System.currentTimeMillis()).apply()
            result.fold(
                onSuccess = { release ->
                    val apk = release?.assets?.firstOrNull { it.name.endsWith(".apk") && (!BuildConfig.DEBUG || it.name.contains("debug")) }
                    if (release == null || apk == null || !isNewer(release)) {
                        prefs.edit().remove("available").apply()
                        _state.value = if (quiet) UpdateState.Idle else UpdateState.UpToDate
                    } else {
                        apkUrl = apk.url
                        val info = UpdateInfo(release.displayVersion(), release.body.orEmpty().take(1500), apk.size)
                        prefs.edit().putString("available", json.encodeToString(Saved.serializer(), Saved(info.version, info.notes, apk.size, apk.url))).apply()
                        if (prefs.getString("dismissed", null) != info.version || !quiet) _state.value = UpdateState.Available(info)
                    }
                },
                onFailure = { e ->
                    if (!quiet) {
                        val reason = when (e) {
                            is java.net.UnknownHostException -> "No internet connection, or github.com is blocked on this network."
                            is java.net.SocketTimeoutException -> "GitHub took too long to answer. Try again."
                            is javax.net.ssl.SSLException -> "Secure connection to GitHub failed (${e.message})."
                            else -> e.message ?: e::class.simpleName.orEmpty()
                        }
                        _state.value = UpdateState.Failed("Couldn't check for updates: $reason")
                    }
                },
            )
        }
    }

    fun dismiss() {
        (_state.value as? UpdateState.Available)?.let { prefs.edit().putString("dismissed", it.info.version).apply() }
        _state.value = UpdateState.Idle
    }

    fun update() {
        val info = when (val s = _state.value) {
            is UpdateState.Available -> s.info
            is UpdateState.NeedsPermission -> s.info
            is UpdateState.ReadyToInstall -> {
                // Open the confirm screen from the app itself (allowed while it's on screen).
                val confirm = pendingConfirm
                if (confirm != null) {
                    runCatching { context.startActivity(Intent(confirm).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { installOtherWay() }
                } else {
                    installOtherWay()
                }
                return
            }
            else -> return
        }
        val url = apkUrl ?: return
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            _state.value = UpdateState.NeedsPermission(info)
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        _state.value = UpdateState.Downloading(info, 0f)
        scope.launch {
            runCatching {
                val file = download(url, info)
                downloaded = file
                downloadedInfo = info
                _state.value = UpdateState.Installing(info)
                install(file)
            }.onFailure { _state.value = UpdateState.Failed("Update failed: ${it.message ?: "download error"}") }
        }
    }

    internal fun installFailed(message: String) {
        _state.value = UpdateState.Failed("Update didn't install: $message")
    }

    /** Android wants the person to confirm. Try opening its screen; keep it for the Install button too. */
    internal fun needsConfirmation(confirm: Intent) {
        pendingConfirm = confirm
        downloadedInfo?.let { _state.value = UpdateState.ReadyToInstall(it) }
        // Some phones block opening it from here (the result arrives in the background);
        // then the person taps Install in the app.
        runCatching { context.startActivity(Intent(confirm).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** The classic way: open the downloaded APK in Android's package installer. */
    fun installOtherWay() {
        val file = downloaded?.takeIf { it.exists() } ?: return
        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(view) }
            .onFailure { _state.value = UpdateState.Failed("Couldn't open the installer: ${it.message}") }
    }

    private fun restoreAvailable() {
        val saved = prefs.getString("available", null)?.let { runCatching { json.decodeFromString(Saved.serializer(), it) }.getOrNull() } ?: return
        val stillNewer = if (BuildConfig.DEBUG) BuildConfig.GIT_SHA.isEmpty() || !saved.version.endsWith(BuildConfig.GIT_SHA.take(7))
        else isNewerVersionName(saved.version)
        if (!stillNewer) return
        apkUrl = saved.url
        if (prefs.getString("dismissed", null) != saved.version) {
            _state.value = UpdateState.Available(UpdateInfo(saved.version, saved.notes, saved.size))
        }
    }

    // ---- GitHub ---------------------------------------------------------------------------------

    @Serializable
    private data class Release(
        @SerialName("tag_name") val tag: String,
        val name: String? = null,
        val body: String? = null,
        @SerialName("target_commitish") val target: String? = null,
        val assets: List<Asset> = emptyList(),
    ) {
        fun displayVersion() = if (tag == "latest-master") "build ${target?.take(7).orEmpty()}" else tag.removePrefix("v")
    }

    @Serializable
    private data class Asset(val name: String, @SerialName("browser_download_url") val url: String, val size: Long = 0)

    @Serializable
    private data class Saved(val version: String, val notes: String, val size: Long, val url: String)

    @Serializable
    private data class UpdateJson(
        val version: String,
        val commit: String? = null,
        val notes: String = "",
        val apk: String,
        val size: Long = 0,
    )

    /**
     * The newest build's update.json, published next to its APK. Downloaded from github.com
     * (a CDN), not the GitHub API: the API allows 60 requests an hour per IP address, which
     * runs out quickly behind the shared IPs many Indian ISPs and mobile networks use.
     */
    private fun fetchRelease(): Release? {
        val base = "https://github.com/$REPO/releases"
        val url = if (BuildConfig.DEBUG) "$base/download/latest-master/update.json" else "$base/latest/download/update.json"
        val text = httpGet(url)
        if (text != null) {
            val u = json.decodeFromString(UpdateJson.serializer(), text)
            val name = u.apk.substringAfterLast('/')
            return Release(
                tag = if (BuildConfig.DEBUG) "latest-master" else "v${u.version}",
                body = u.notes,
                target = u.commit,
                assets = listOf(Asset(name, u.apk, u.size)),
            )
        }
        // Builds published before update.json existed: ask the API.
        val path = if (BuildConfig.DEBUG) "releases/tags/latest-master" else "releases/latest"
        val api = httpGet("https://api.github.com/repos/$REPO/$path", accept = "application/vnd.github+json") ?: return null
        return json.decodeFromString(Release.serializer(), api)
    }

    /** GET as text, following redirects; null on 404. Throws with a readable reason otherwise. */
    private fun httpGet(url: String, accept: String? = null): String? {
        var current = url
        repeat(5) {
            val conn = URL(current).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", "Hisab-Android")
            accept?.let { conn.setRequestProperty("Accept", it) }
            conn.connectTimeout = 15_000
            conn.readTimeout = 15_000
            try {
                when (val code = conn.responseCode) {
                    in 200..299 -> return conn.inputStream.bufferedReader().readText()
                    in 300..399 -> current = conn.getHeaderField("Location") ?: throw IllegalStateException("redirect without location")
                    404 -> return null
                    403, 429 -> throw IllegalStateException("GitHub is limiting requests from your network right now (HTTP $code). Try again in a while.")
                    else -> throw IllegalStateException("GitHub answered HTTP $code")
                }
            } finally {
                conn.disconnect()
            }
        }
        throw IllegalStateException("Too many redirects")
    }

    private fun isNewer(release: Release): Boolean =
        if (BuildConfig.DEBUG) release.target != null && !release.target.startsWith(BuildConfig.GIT_SHA)
        else isNewerVersionName(release.tag.removePrefix("v"))

    private fun isNewerVersionName(other: String): Boolean {
        fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(other)
        val b = parts(BuildConfig.VERSION_NAME)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun download(url: String, info: UpdateInfo): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val file = File(dir, "hisab-update.apk")
        var conn = URL(url).openConnection() as HttpURLConnection
        // GitHub redirects downloads to its file storage.
        var hops = 0
        while (conn.responseCode in 300..399 && hops++ < 5) {
            val next = conn.getHeaderField("Location")
            conn.disconnect()
            conn = URL(next).openConnection() as HttpURLConnection
        }
        try {
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: info.sizeBytes
            conn.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) _state.value = UpdateState.Downloading(info, (done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        return file
    }

    private fun install(file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("hisab.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val callback = PendingIntent.getBroadcast(
                context, sessionId, Intent(context, InstallResultReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0),
            )
            session.commit(callback.intentSender)
        }
    }

    companion object {
        private const val REPO = "yogeshpaliyal/Hisab"
        private const val CHECK_EVERY_MS = 12 * 60 * 60 * 1000L

        @Volatile private var instance: Updater? = null

        fun get(context: Context): Updater =
            instance ?: synchronized(this) { instance ?: Updater(context.applicationContext).also { instance = it } }
    }
}

/** Android reports the install here: ask the person to confirm, or report a failure. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                confirm?.let { Updater.get(context).needsConfirmation(it) }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit // the app restarts as the new version
            PackageInstaller.STATUS_FAILURE_ABORTED -> Updater.get(context).installFailed("cancelled")
            else -> Updater.get(context).installFailed(
                intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "status $status",
            )
        }
    }
}

package com.yogeshpaliyal.hisab

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.yogeshpaliyal.hisab.app.HisabApp
import com.yogeshpaliyal.hisab.ui.HisabRoot

class MainActivity : ComponentActivity() {
    private lateinit var app: HisabApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        app = AppHolder.get(this)
        if (savedInstanceState == null) handleShared(intent)
        app.ensureBackgroundSync()
        setContent { HisabRoot(app) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShared(intent)
    }

    override fun onStart() {
        super.onStart()
        app.setForeground(true)
    }

    override fun onStop() {
        app.setForeground(false)
        super.onStop()
    }

    /** A sync file or invite shared to Hisab (e.g. from WhatsApp) or opened with it. */
    private fun handleShared(intent: Intent?) {
        intent?.getStringExtra(EXTRA_OPEN_GROUP)?.let { app.requestOpen(it) }
        val text = when (intent?.action) {
            Intent.ACTION_SEND -> intent.streamUri()?.let(::readText) ?: intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.data?.let { uri ->
                // Invite links carry the invite in the URL itself; files are read.
                if (uri.scheme == "hisab" || uri.scheme == "https") uri.toString() else readText(uri)
            }
            else -> null
        }
        if (!text.isNullOrBlank()) app.offerShared(text)
    }

    companion object {
        /** Set by the "what changed" notification: the group to open. */
        const val EXTRA_OPEN_GROUP = "open_group"
    }

    @Suppress("DEPRECATION")
    private fun Intent.streamUri(): Uri? =
        if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else getParcelableExtra(Intent.EXTRA_STREAM)

    private fun readText(uri: Uri): String? = runCatching {
        contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
    }.getOrNull()
}

/** One HisabApp per process, shared by the screen and the background sync service. */
object AppHolder {
    private var app: HisabApp? = null

    @Synchronized
    fun get(context: Context): HisabApp =
        app ?: HisabApp(androidPlatformDeps(context)).also { app = it }
}

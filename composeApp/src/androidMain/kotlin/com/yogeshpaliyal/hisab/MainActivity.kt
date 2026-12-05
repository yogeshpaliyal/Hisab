package com.yogeshpaliyal.hisab

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.yogeshpaliyal.hisab.app.HisabApp
import com.yogeshpaliyal.hisab.ui.HisabRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = AppHolder.get(this)
        setContent { HisabRoot(app) }
    }
}

/** One HisabApp per process, so groups and sync survive rotation. */
object AppHolder {
    private var app: HisabApp? = null

    fun get(activity: ComponentActivity): HisabApp =
        app ?: HisabApp(androidPlatformDeps(activity)).also { app = it }
}

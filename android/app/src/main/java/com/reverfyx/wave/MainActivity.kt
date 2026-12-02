package com.reverfyx.wave

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.reverfyx.wave.core.WaveCore
import com.reverfyx.wave.ui.WaveApp
import java.io.File

class MainActivity : ComponentActivity() {
    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val dir = File(filesDir, "logs").apply { mkdirs() }
                val log = dir.listFiles()?.maxByOrNull { it.lastModified() } ?: File(dir, "crash.log")
                log.appendText("\nCRASH: " + error.stackTraceToString() + "\n")
                WaveCore.nativeUploadLog(log.path)
            }
            previous?.uncaughtException(thread, error)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installCrashHandler()
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
        }
        setContent {
            WaveApp(viewModel())
        }
    }
}

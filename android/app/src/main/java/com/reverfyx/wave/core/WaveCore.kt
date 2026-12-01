package com.reverfyx.wave.core

object WaveCore {
    init {
        System.loadLibrary("wave_core")
    }

    interface Progress {
        fun onProgress(stage: String, done: Long, total: Long)
    }

    external fun nativeInit(root: String): String
    external fun nativeManifest(force: Boolean): String
    external fun nativeInstalled(): String
    external fun nativeInstall(version: String, progress: Progress): String
    external fun nativeUninstall(version: String): String
    external fun nativeInstallRuntime(manifestJson: String, javaMajor: Int, renderer: String, progress: Progress): String
    external fun nativeLaunch(version: String, accountJson: String, settingsJson: String, runtimeJson: String): String
    external fun nativeDefaultSettings(ramMb: Int): String
    external fun nativeOfflineAccount(name: String): String
}

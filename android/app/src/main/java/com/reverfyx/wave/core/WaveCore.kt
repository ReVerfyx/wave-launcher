package com.reverfyx.wave.core

object WaveCore {
    init {
        System.loadLibrary("wave_core")
    }

    interface Progress {
        fun onProgress(stage: String, done: Long, total: Long)
    }

    external fun nativeInit(root: String): String
    external fun nativeSetMirror(source: String, base: String): String
    external fun nativeManifest(force: Boolean): String
    external fun nativeInstalled(): String
    external fun nativeInstall(version: String, progress: Progress): String
    external fun nativeUninstall(version: String): String
    external fun nativeInstallRuntime(manifestJson: String, javaMajor: Int, renderer: String, progress: Progress): String
    external fun nativeLaunch(version: String, accountJson: String, settingsJson: String, runtimeJson: String): String
    external fun nativeLaunchArgv(version: String, accountJson: String, settingsJson: String, runtimeJson: String): String
    external fun nativeGameExited(logPath: String, code: Int): String
    external fun nativeUploadLog(logPath: String): String
    external fun nativeDefaultSettings(ramMb: Int): String
    external fun nativeOfflineAccount(name: String): String
    external fun nativeFabricInstall(game: String): String
    external fun nativeModSearch(query: String, kind: String, source: String, apiKey: String, loader: String, game: String, offset: Int, limit: Int): String
    external fun nativeModInstall(project: String, kind: String, source: String, apiKey: String, gameDir: String, game: String, loader: String): String
    external fun nativeZipInstall(url: String, kind: String, gameDir: String, name: String): String
    external fun nativeModList(kind: String, gameDir: String): String
    external fun nativeAddonDelete(path: String): String
    external fun nativeHttpGet(url: String): String
}

package com.reverfyx.wave.core

import org.json.JSONArray
import org.json.JSONObject

data class VersionEntry(
    val id: String,
    val type: String,
    val releaseTime: String,
    val url: String,
)

data class VersionManifest(
    val latestRelease: String,
    val latestSnapshot: String,
    val versions: List<VersionEntry>,
) {
    companion object {
        fun parse(raw: String): VersionManifest {
            val root = JSONObject(raw)
            val latest = root.optJSONObject("latest") ?: JSONObject()
            val array = root.optJSONArray("versions") ?: JSONArray()
            val list = ArrayList<VersionEntry>(array.length())
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                list += VersionEntry(
                    id = item.optString("id"),
                    type = item.optString("type", "release"),
                    releaseTime = item.optString("releaseTime"),
                    url = item.optString("url"),
                )
            }
            return VersionManifest(
                latestRelease = latest.optString("release"),
                latestSnapshot = latest.optString("snapshot"),
                versions = list,
            )
        }
    }
}

data class InstalledVersion(
    val id: String,
    val type: String,
    val installedAt: Long,
    val javaMajor: Int,
    val releaseTime: String?,
) {
    companion object {
        fun parse(raw: String): List<InstalledVersion> {
            val array = JSONArray(raw)
            val list = ArrayList<InstalledVersion>(array.length())
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                list += InstalledVersion(
                    id = item.optString("id"),
                    type = item.optString("type", "release"),
                    installedAt = item.optLong("installed_at"),
                    javaMajor = item.optInt("java_major", 8),
                    releaseTime = item.optString("release_time").ifEmpty { null },
                )
            }
            return list
        }
    }
}

data class Account(
    val name: String,
    val uuid: String,
    val accessToken: String,
    val userType: String,
) {
    fun toJson(): String = JSONObject()
        .put("name", name)
        .put("uuid", uuid)
        .put("access_token", accessToken)
        .put("user_type", userType)
        .toString()

    companion object {
        fun parse(raw: String): Account {
            val o = JSONObject(raw)
            return Account(
                name = o.optString("name"),
                uuid = o.optString("uuid"),
                accessToken = o.optString("access_token", "0"),
                userType = o.optString("user_type", "legacy"),
            )
        }

        fun fromJsonArray(raw: String?): List<Account> {
            if (raw.isNullOrBlank()) return emptyList()
            val array = JSONArray(raw)
            val list = ArrayList<Account>(array.length())
            for (i in 0 until array.length()) {
                list += parse(array.getJSONObject(i).toString())
            }
            return list
        }
    }
}

data class Settings(
    val ramMb: Int = 512,
    val minRamMb: Int = 256,
    val renderer: String = "auto",
    val resolutionScale: Float = 0.85f,
    val customResolution: Boolean = false,
    val width: Int = 1280,
    val height: Int = 720,
    val jvmArgs: String = "",
    val javaMajorOverride: Int? = null,
    val runtimeManifestUrl: String? = null,
    val autoUpdate: Boolean = true,
    val showLog: Boolean = true,
    val language: String = "ru",
    val downloadSource: String = "auto",
    val mirrorBase: String = "",
) {
    fun toJson(): String {
        val o = JSONObject()
            .put("ram_mb", ramMb)
            .put("min_ram_mb", minRamMb)
            .put("renderer", renderer)
            .put("resolution_scale", resolutionScale.toDouble())
            .put("custom_resolution", customResolution)
            .put("width", width)
            .put("height", height)
            .put("jvm_args", jvmArgs)
            .put("auto_update", autoUpdate)
            .put("show_log", showLog)
            .put("language", language)
            .put("download_source", downloadSource)
            .put("mirror_base", mirrorBase)
        if (javaMajorOverride != null) o.put("java_major_override", javaMajorOverride)
        if (!runtimeManifestUrl.isNullOrBlank()) o.put("runtime_manifest_url", runtimeManifestUrl)
        return o.toString()
    }

    companion object {
        fun parse(raw: String): Settings {
            val o = JSONObject(raw)
            return Settings(
                ramMb = o.optInt("ram_mb", 512),
                minRamMb = o.optInt("min_ram_mb", 256),
                renderer = o.textOrEmpty("renderer").ifEmpty { "auto" },
                resolutionScale = o.optDouble("resolution_scale", 0.85).toFloat(),
                customResolution = o.optBoolean("custom_resolution", false),
                width = o.optInt("width", 1280),
                height = o.optInt("height", 720),
                jvmArgs = o.textOrEmpty("jvm_args"),
                javaMajorOverride = if (o.has("java_major_override")) o.optInt("java_major_override") else null,
                runtimeManifestUrl = o.textOrNull("runtime_manifest_url"),
                autoUpdate = o.optBoolean("auto_update", true),
                showLog = o.optBoolean("show_log", true),
                language = o.textOrEmpty("language").ifEmpty { "ru" },
                downloadSource = o.textOrEmpty("download_source").ifEmpty { "auto" },
                mirrorBase = o.textOrEmpty("mirror_base"),
            )
        }
    }
}

private fun JSONObject.textOrEmpty(key: String): String =
    if (!has(key) || isNull(key)) "" else optString(key).takeUnless { it == "null" }.orEmpty()

private fun JSONObject.textOrNull(key: String): String? =
    textOrEmpty(key).takeIf { it.isNotBlank() }

data class ProgressInfo(val stage: String, val done: Long, val total: Long) {
    val fraction: Float
        get() = if (total <= 0) 0f else (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
}

data class LaunchInfo(val pid: Int, val log: String, val plan: String = "") {
    companion object {
        fun parse(raw: String): LaunchInfo {
            val o = JSONObject(raw)
            return LaunchInfo(o.optInt("pid"), o.optString("log"))
        }
    }
}

data class ModHit(
    val id: String,
    val title: String,
    val description: String,
    val author: String,
    val downloads: Long,
    val iconUrl: String,
    val categories: List<String>,
) {
    companion object {
        fun fromArray(raw: String): List<ModHit> {
            val root = JSONObject(raw)
            val hits = root.optJSONArray("hits") ?: JSONArray()
            val list = ArrayList<ModHit>(hits.length())
            for (i in 0 until hits.length()) {
                val hit = hits.optJSONObject(i) ?: continue
                val cats = ArrayList<String>()
                val arr = hit.optJSONArray("categories")
                if (arr != null) for (j in 0 until arr.length()) cats += arr.optString(j)
                list += ModHit(
                    id = hit.optString("id"),
                    title = hit.optString("title"),
                    description = hit.optString("description"),
                    author = hit.optString("author"),
                    downloads = hit.optLong("downloads"),
                    iconUrl = hit.optString("icon_url"),
                    categories = cats,
                )
            }
            return list
        }
    }
}

data class AddonFile(
    val name: String,
    val path: String,
    val size: Long,
) {
    companion object {
        fun fromArray(raw: String): List<AddonFile> {
            val arr = JSONArray(raw)
            val list = ArrayList<AddonFile>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                list += AddonFile(
                    name = item.optString("name"),
                    path = item.optString("path"),
                    size = item.optLong("size"),
                )
            }
            return list
        }
    }
}

data class UiState(
    val loading: Boolean = true,
    val busy: Boolean = false,
    val installed: List<InstalledVersion> = emptyList(),
    val versions: List<VersionEntry> = emptyList(),
    val latestRelease: String = "",
    val settings: Settings = Settings(),
    val accounts: List<Account> = emptyList(),
    val account: Account? = null,
    val selectedVersion: String = "",
    val progress: ProgressInfo? = null,
    val stage: String = "",
    val error: String? = null,
    val notice: String? = null,
    val running: Boolean = false,
    val logPath: String = "",
    val logText: String = "",
    val tab: Int = 0,
    val manifestLoaded: Boolean = false,
    val showConsole: Boolean = false,
    val firstRun: Boolean = false,
    val addonKind: String = "mod",
    val searchQuery: String = "",
    val searchResults: List<ModHit> = emptyList(),
    val searching: Boolean = false,
    val addons: List<AddonFile> = emptyList(),
    val loadingAddons: Boolean = false,
    val installTarget: String = "",
    val addonSource: String = "modrinth",
    val launchPlan: String? = null,
    val cfKey: String = "",
    val fabricIds: List<String> = emptyList(),
) {
    fun isInstalled(id: String): Boolean = installed.any { it.id == id }
    fun installedVersion(id: String): InstalledVersion? = installed.firstOrNull { it.id == id }
}

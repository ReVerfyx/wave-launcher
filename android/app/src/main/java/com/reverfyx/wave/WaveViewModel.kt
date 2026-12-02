package com.reverfyx.wave

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reverfyx.wave.core.Account
import com.reverfyx.wave.core.AddonFile
import com.reverfyx.wave.core.InstalledVersion
import com.reverfyx.wave.core.LaunchInfo
import com.reverfyx.wave.core.ModHit
import com.reverfyx.wave.core.ProgressInfo
import com.reverfyx.wave.core.Settings
import com.reverfyx.wave.core.UiState
import com.reverfyx.wave.core.VersionManifest
import com.reverfyx.wave.core.WaveCore
import com.reverfyx.wave.DownloadService
import com.reverfyx.wave.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile

class WaveViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var logJob: Job? = null
    private var startupJob: Job? = null

    init {
        startup()
    }

    private fun root(): String = getApplication<Application>().filesDir.path

    private fun totalRamMb(): Int {
        val manager = getApplication<Application>().getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        return (info.totalMem / (1024L * 1024L)).toInt()
    }

    private fun runtimeJson(): String = runCatching {
        getApplication<Application>().assets.open("runtime.json").bufferedReader().use { it.readText() }
    }.getOrElse { "{\"components\":[]}" }

    private var lastNotify = 0L

    private fun readable(bytes: Long): String = when {
        bytes <= 0 -> ""
        bytes >= 1L shl 30 -> String.format("%.1f ГБ", bytes.toDouble() / (1L shl 30))
        bytes >= 1L shl 20 -> String.format("%.0f МБ", bytes.toDouble() / (1L shl 20))
        else -> String.format("%.0f КБ", bytes.toDouble() / 1024.0)
    }

    private fun progressSink(): WaveCore.Progress = object : WaveCore.Progress {
        override fun onProgress(stage: String, done: Long, total: Long) {
            val info = ProgressInfo(stage, done, total)
            val label = stageLabel(stage)
            _state.update { it.copy(progress = info, stage = label) }
            val now = System.currentTimeMillis()
            if (now - lastNotify > 700) {
                lastNotify = now
                val extra = if (total > 0) "${readable(done)} / ${readable(total)}" else readable(done)
                DownloadService.update(getApplication(), "Wave", "$label · $extra", info.fraction)
            }
        }
    }

    private fun applyMirror(settings: Settings) {
        runCatching { WaveCore.nativeSetMirror(settings.downloadSource, settings.mirrorBase) }
    }

    private fun stageLabel(stage: String): String = when {
        stage == "version" -> "Получение версии"
        stage == "client" -> "Скачивание клиента"
        stage == "libraries" -> "Библиотеки"
        stage == "assets" -> "Ресурсы"
        stage == "assets-index" -> "Индекс ресурсов"
        stage == "done" -> "Готово"
        stage.startsWith("component:") -> "Компонент ${stage.removePrefix("component:")}"
        else -> stage
    }

    private fun startup() {
        startupJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                WaveCore.nativeInit(root())
                val installed = InstalledVersion.parse(WaveCore.nativeInstalled())
                val settings = store.settings() ?: Settings.parse(WaveCore.nativeDefaultSettings(totalRamMb()))
                applyMirror(settings)
                val accounts = store.accounts()
                val selectedName = store.selectedAccount()
                val account = accounts.firstOrNull { it.name == selectedName } ?: accounts.firstOrNull()
                val selected = store.selectedVersion().ifEmpty {
                    installed.firstOrNull()?.id ?: ""
                }
                _state.update {
                    it.copy(
                        installed = installed,
                        settings = settings,
                        accounts = accounts,
                        account = account,
                        selectedVersion = selected,
                        loading = false,
                        firstRun = accounts.isEmpty(),
                        fabricIds = installed.filter { it.type == "fabric" }.map { it.id },
                        cfKey = store.cfKey(),
                    )
                }
                if (account != null) store.selectAccount(account.name)
                val previous = newestLog()
                if (previous.isNotBlank()) {
                    runCatching { WaveCore.nativeUploadLog(previous) }
                }
                refreshManifest(false)
            } catch (t: Throwable) {
                _state.update { it.copy(loading = false, error = t.message ?: "Не удалось запустить ядро") }
            }
        }
    }

    fun refreshManifest(force: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { VersionManifest.parse(WaveCore.nativeManifest(force)) }
                .onSuccess { manifest ->
                    _state.update {
                        it.copy(
                            versions = manifest.versions,
                            latestRelease = manifest.latestRelease,
                            manifestLoaded = true,
                            selectedVersion = it.selectedVersion.ifEmpty { manifest.latestRelease },
                        )
                    }
                }
                .onFailure { t ->
                    _state.update { it.copy(error = "Список версий недоступен: ${t.message}") }
                }
        }
    }

    fun openTab(index: Int) {
        _state.update { it.copy(tab = index) }
    }

    fun setConsole(open: Boolean) {
        _state.update { it.copy(showConsole = open) }
        if (open) refreshLog()
    }

    fun selectVersion(id: String) {
        store.selectVersion(id)
        _state.update { it.copy(selectedVersion = id) }
    }

    fun updateSettings(settings: Settings) {
        store.saveSettings(settings)
        _state.update { it.copy(settings = settings) }
        viewModelScope.launch(Dispatchers.IO) { applyMirror(settings) }
    }

    fun addAccount(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { Account.parse(WaveCore.nativeOfflineAccount(name)) }
                .onSuccess { account ->
                    val accounts = _state.value.accounts.filterNot { it.name.equals(account.name, true) } + account
                    store.saveAccounts(accounts)
                    store.selectAccount(account.name)
                    _state.update { it.copy(accounts = accounts, account = account, notice = "Аккаунт ${account.name} добавлен") }
                }
                .onFailure { t -> _state.update { it.copy(error = t.message ?: "Некорректный ник") } }
        }
    }

    fun selectAccount(name: String) {
        val account = _state.value.accounts.firstOrNull { it.name == name } ?: return
        store.selectAccount(account.name)
        _state.update { it.copy(account = account) }
    }

    fun removeAccount(name: String) {
        val accounts = _state.value.accounts.filterNot { it.name == name }
        store.saveAccounts(accounts)
        val current = _state.value.account
        val next = if (current?.name == name) accounts.firstOrNull() else current
        if (next != null) store.selectAccount(next.name)
        _state.update { it.copy(accounts = accounts, account = next) }
    }

    fun install(id: String = _state.value.selectedVersion) {
        if (id.isBlank() || _state.value.busy) return
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(busy = true, progress = null, stage = "Подготовка") }
            DownloadService.start(getApplication())
            runCatching {
                WaveCore.nativeInstall(id, progressSink())
                InstalledVersion.parse(WaveCore.nativeInstalled())
            }.onSuccess { installed ->
                DownloadService.stop(getApplication())
                store.selectVersion(id)
                _state.update {
                    it.copy(
                        busy = false,
                        installed = installed,
                        selectedVersion = id,
                        progress = null,
                        stage = "",
                        notice = "Версия $id установлена",
                    )
                }
            }.onFailure { t ->
                DownloadService.stop(getApplication())
                _state.update { it.copy(busy = false, progress = null, stage = "", error = t.message ?: "Ошибка установки") }
            }
        }
    }

    fun uninstall(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                WaveCore.nativeUninstall(id)
                InstalledVersion.parse(WaveCore.nativeInstalled())
            }.onSuccess { installed ->
                _state.update { it.copy(installed = installed, notice = "Версия $id удалена") }
            }.onFailure { t ->
                _state.update { it.copy(error = t.message ?: "Ошибка удаления") }
            }
        }
    }

    fun installRuntime(javaMajor: Int = 17) {
        if (_state.value.busy) return
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(busy = true, progress = null, stage = "Компоненты") }
            DownloadService.start(getApplication())
            runCatching {
                WaveCore.nativeInstallRuntime(
                    runtimeJson(),
                    javaMajor,
                    _state.value.settings.renderer,
                    progressSink(),
                )
            }.onSuccess {
                DownloadService.stop(getApplication())
                _state.update { it.copy(busy = false, progress = null, stage = "", notice = "Компоненты готовы") }
            }.onFailure { t ->
                DownloadService.stop(getApplication())
                _state.update { it.copy(busy = false, progress = null, stage = "", error = t.message ?: "Ошибка загрузки компонентов") }
            }
        }
    }

    fun launch() {
        val snapshot = _state.value
        val id = snapshot.selectedVersion
        if (id.isBlank()) {
            _state.update { it.copy(error = "Выбери версию") }
            return
        }
        if (snapshot.account == null) {
            _state.update { it.copy(error = "Сначала добавь аккаунт", tab = 3) }
            return
        }
        if (snapshot.busy) return
        if (!snapshot.isInstalled(id)) {
            install(id)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(busy = true, progress = null, stage = "Запуск") }
            DownloadService.start(getApplication())
            val major = snapshot.installedVersion(id)?.javaMajor ?: 17
            breadcrumb("launch requested id=$id java=$major renderer=${snapshot.settings.renderer}")
            runCatching {
                WaveCore.nativeInstallRuntime(runtimeJson(), major, snapshot.settings.renderer, progressSink())
                breadcrumb("runtime ready")
                val planJson = WaveCore.nativeLaunchArgv(
                    id,
                    snapshot.account.toJson(),
                    snapshot.settings.toJson(),
                    runtimeJson(),
                )
                val log = runCatching { org.json.JSONObject(planJson).optString("log") }.getOrDefault("")
                breadcrumb("plan ready log=$log")
                store.selectVersion(id)
                LaunchInfo(0, log, planJson)
            }.onSuccess { info ->
                DownloadService.stop(getApplication())
                _state.update {
                    it.copy(
                        busy = false,
                        running = true,
                        logPath = info.log,
                        launchPlan = info.plan,
                        progress = null,
                        stage = "",
                        logText = "",
                    )
                }
                startLogPolling(info.log)
            }.onFailure { t ->
                breadcrumb("launch error: ${t.message}")
                DownloadService.stop(getApplication())
                _state.update { it.copy(busy = false, progress = null, stage = "", error = t.message ?: "Ошибка запуска") }
            }
        }
    }

    private fun breadcrumb(text: String) {
        runCatching {
            val dir = File(root(), "logs").apply { mkdirs() }
            val file = File(dir, "launch.log")
            file.appendText("Wave: $text\n")
            WaveCore.nativeUploadLog(file.path)
        }
    }

    private fun startLogPolling(logPath: String) {
        logJob?.cancel()
        logJob = viewModelScope.launch(Dispatchers.IO) {
            val exitFile = File(logPath).parentFile?.resolve(".last_exit")
            exitFile?.delete()
            _state.update { it.copy(logPath = logPath) }
            while (isActive) {
                val text = tail(logPath)
                _state.update { it.copy(logText = text) }
                if (exitFile != null && exitFile.exists()) {
                    val code = runCatching { exitFile.readText().trim() }.getOrDefault("")
                    _state.update {
                        it.copy(
                            running = false,
                            launchPlan = null,
                            notice = "Игра завершилась${if (code.isNotBlank()) " (код $code)" else ""}",
                        )
                    }
                    break
                }
                delay(1000)
            }
        }
    }

    fun newestLogPath(): String = newestLog()

    fun uploadLog() {
        viewModelScope.launch(Dispatchers.IO) {
            val path = newestLog()
            if (path.isBlank()) {
                _state.update { it.copy(notice = "Логов пока нет") }
                return@launch
            }
            val result = runCatching { WaveCore.nativeUploadLog(path) }
                .getOrElse { "ERR: ${it.message}" }
            _state.update {
                it.copy(
                    notice = if (result.startsWith("ERR")) "Не отправлено: ${result.removePrefix("ERR: ")}"
                    else "Лог отправлен: $result",
                )
            }
        }
    }

    fun gameExited(code: Int) {
        _state.update {
            it.copy(
                running = false,
                launchPlan = null,
                notice = if (code == 0) "Игра закрыта" else "Игра завершилась (код $code)",
            )
        }
    }

    fun refreshLog() {
        val path = _state.value.logPath.ifEmpty { newestLog() }
        if (path.isBlank()) return
        _state.update { it.copy(logPath = path, logText = tail(path)) }
    }

    private fun newestLog(): String {
        val dir = File(root(), "logs")
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".log") }
            ?.maxByOrNull { it.lastModified() }
            ?.path
            .orEmpty()
    }

    private fun tail(path: String, max: Int = 300_000): String = runCatching {
        val file = File(path)
        if (!file.exists()) return@runCatching ""
        RandomAccessFile(file, "r").use { raf ->
            val length = raf.length()
            val start = (length - max).coerceAtLeast(0)
            raf.seek(start)
            val bytes = ByteArray((length - start).toInt())
            raf.readFully(bytes)
            String(bytes, Charsets.UTF_8)
        }
    }.getOrDefault("")

    fun gameDirectory(): String = File(root(), "game").path

    fun skipOnboarding() {
        _state.update { it.copy(firstRun = false) }
    }

    private fun currentLoader(): String =
        if (_state.value.selectedVersion.startsWith("fabric-loader")) "fabric" else ""

    fun addAccountAndPlay(name: String) {
        if (name.isBlank()) return
        addAccount(name)
        _state.update { it.copy(firstRun = false, tab = 0) }
    }

    fun setAddonSource(source: String) {
        _state.update { it.copy(addonSource = source, searchResults = emptyList()) }
    }

    fun setCfKey(value: String) {
        store.saveCfKey(value)
        _state.update { it.copy(cfKey = value.trim()) }
    }

    fun setAddonKind(kind: String) {
        _state.update { it.copy(addonKind = kind, searchResults = emptyList(), searchQuery = "") }
        refreshAddons(kind)
    }

    fun refreshAddons(kind: String = _state.value.addonKind) {
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(loadingAddons = true) }
            runCatching { AddonFile.fromArray(WaveCore.nativeModList(kind, gameDirectory())) }
                .onSuccess { files -> _state.update { it.copy(addons = files, loadingAddons = false) } }
                .onFailure { t -> _state.update { it.copy(loadingAddons = false, error = t.message ?: "Не удалось прочитать папку") } }
        }
    }

    fun searchAddons(query: String, kind: String = _state.value.addonKind) {
        _state.update { it.copy(searchQuery = query, searching = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val game = stripFabric(_state.value.selectedVersion)
            val loader = if (kind == "mod") currentLoader() else ""
            val state = _state.value
            runCatching {
                ModHit.fromArray(
                    WaveCore.nativeModSearch(
                        query, kind, state.addonSource, state.cfKey, loader, game, 0, 30,
                    )
                )
            }
                .onSuccess { hits -> _state.update { it.copy(searchResults = hits, searching = false) } }
                .onFailure { t -> _state.update { it.copy(searching = false, error = "Поиск: ${t.message}") } }
        }
    }

    private fun stripFabric(id: String): String {
        if (!id.startsWith("fabric-loader-")) return id
        return id.substringAfterLast('-')
    }

    fun installAddon(project: String) {
        val state = _state.value
        if (project.isBlank() || state.busy) return
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(busy = true, installTarget = project, stage = "Установка") }
            DownloadService.start(getApplication())
            runCatching {
                WaveCore.nativeModInstall(
                    project,
                    state.addonKind,
                    state.addonSource,
                    state.cfKey,
                    gameDirectory(),
                    stripFabric(state.selectedVersion),
                    if (state.addonKind == "mod") currentLoader() else "",
                )
            }.onSuccess { raw ->
                val name = runCatching { org.json.JSONObject(raw).optString("name") }.getOrDefault("")
                DownloadService.stop(getApplication())
                _state.update {
                    it.copy(
                        busy = false,
                        installTarget = "",
                        stage = "",
                        notice = if (name.isBlank()) "Установлено" else "Установлено: $name",
                    )
                }
                refreshAddons(state.addonKind)
            }.onFailure { t ->
                DownloadService.stop(getApplication())
                _state.update { it.copy(busy = false, installTarget = "", stage = "", error = t.message ?: "Ошибка установки") }
            }
        }
    }

    fun installZip(url: String, kind: String, name: String = "") {
        if (url.isBlank() || _state.value.busy) return
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(busy = true, stage = "Загрузка файла") }
            DownloadService.start(getApplication())
            runCatching { WaveCore.nativeZipInstall(url, kind, gameDirectory(), name) }
                .onSuccess {
                    DownloadService.stop(getApplication())
                    _state.update { it.copy(busy = false, stage = "", notice = "Файл добавлен") }
                    refreshAddons(kind)
                }
                .onFailure { t ->
                    DownloadService.stop(getApplication())
                    _state.update { it.copy(busy = false, stage = "", error = t.message ?: "Ошибка загрузки") }
                }
        }
    }

    fun deleteAddon(path: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { WaveCore.nativeAddonDelete(path) }
                .onSuccess {
                    _state.update { it.copy(notice = "Удалено") }
                    refreshAddons(_state.value.addonKind)
                }
                .onFailure { t -> _state.update { it.copy(error = t.message ?: "Ошибка удаления") } }
        }
    }

    fun installFabric(game: String = _state.value.selectedVersion) {
        if (game.isBlank() || _state.value.busy) return
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(busy = true, stage = "Fabric", progress = null) }
            DownloadService.start(getApplication())
            runCatching {
                if (!_state.value.isInstalled(game)) {
                    WaveCore.nativeInstall(game, progressSink())
                }
                WaveCore.nativeFabricInstall(game)
            }.onSuccess { raw ->
                val id = runCatching { org.json.JSONObject(raw).optString("id") }.getOrDefault("")
                val installed = InstalledVersion.parse(WaveCore.nativeInstalled())
                if (id.isNotBlank()) store.selectVersion(id)
                DownloadService.stop(getApplication())
                _state.update {
                    it.copy(
                        busy = false,
                        stage = "",
                        progress = null,
                        installed = installed,
                        selectedVersion = id.ifBlank { it.selectedVersion },
                        fabricIds = installed.filter { v -> v.type == "fabric" }.map { v -> v.id },
                        notice = if (id.isBlank()) "Fabric установлен" else "Установлено: $id",
                    )
                }
            }.onFailure { t ->
                DownloadService.stop(getApplication())
                _state.update { it.copy(busy = false, stage = "", progress = null, error = t.message ?: "Ошибка Fabric") }
            }
        }
    }

    fun clearMessages() {
        _state.update { it.copy(error = null, notice = null) }
    }

    override fun onCleared() {
        logJob?.cancel()
        startupJob?.cancel()
        super.onCleared()
    }
}

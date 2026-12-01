package com.reverfyx.wave

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.reverfyx.wave.core.Account
import com.reverfyx.wave.core.InstalledVersion
import com.reverfyx.wave.core.LaunchInfo
import com.reverfyx.wave.core.ProgressInfo
import com.reverfyx.wave.core.Settings
import com.reverfyx.wave.core.UiState
import com.reverfyx.wave.core.VersionManifest
import com.reverfyx.wave.core.WaveCore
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

    private fun progressSink(): WaveCore.Progress = object : WaveCore.Progress {
        override fun onProgress(stage: String, done: Long, total: Long) {
            _state.update { it.copy(progress = ProgressInfo(stage, done, total), stage = stageLabel(stage)) }
        }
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
                    )
                }
                if (account != null) store.selectAccount(account.name)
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
            runCatching {
                WaveCore.nativeInstall(id, progressSink())
                InstalledVersion.parse(WaveCore.nativeInstalled())
            }.onSuccess { installed ->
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
            runCatching {
                WaveCore.nativeInstallRuntime(
                    runtimeJson(),
                    javaMajor,
                    _state.value.settings.renderer,
                    progressSink(),
                )
            }.onSuccess {
                _state.update { it.copy(busy = false, progress = null, stage = "", notice = "Компоненты готовы") }
            }.onFailure { t ->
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
            runCatching {
                val major = snapshot.installedVersion(id)?.javaMajor ?: 17
                WaveCore.nativeInstallRuntime(runtimeJson(), major, snapshot.settings.renderer, progressSink())
                val info = LaunchInfo.parse(
                    WaveCore.nativeLaunch(
                        id,
                        snapshot.account.toJson(),
                        snapshot.settings.toJson(),
                        runtimeJson(),
                    ),
                )
                store.selectVersion(id)
                info
            }.onSuccess { info ->
                _state.update {
                    it.copy(
                        busy = false,
                        running = true,
                        logPath = info.log,
                        progress = null,
                        stage = "",
                        logText = "",
                    )
                }
                startLogPolling(info.log)
            }.onFailure { t ->
                _state.update { it.copy(busy = false, progress = null, stage = "", error = t.message ?: "Ошибка запуска") }
            }
        }
    }

    private fun startLogPolling(logPath: String) {
        logJob?.cancel()
        logJob = viewModelScope.launch(Dispatchers.IO) {
            val exitFile = File(logPath).parentFile?.resolve(".last_exit")
            _state.update { it.copy(logPath = logPath) }
            while (isActive) {
                val text = tail(logPath)
                _state.update { it.copy(logText = text) }
                if (exitFile != null && exitFile.exists()) {
                    val code = runCatching { exitFile.readText().trim() }.getOrDefault("")
                    _state.update { it.copy(running = false, notice = "Игра завершилась${if (code.isNotBlank()) " (код $code)" else ""}") }
                    break
                }
                delay(1000)
            }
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

    fun clearMessages() {
        _state.update { it.copy(error = null, notice = null) }
    }

    override fun onCleared() {
        logJob?.cancel()
        startupJob?.cancel()
        super.onCleared()
    }
}

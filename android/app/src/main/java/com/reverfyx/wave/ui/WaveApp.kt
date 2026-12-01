package com.reverfyx.wave.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.reverfyx.wave.WaveViewModel
import com.reverfyx.wave.core.UiState

private val tabs = listOf(
    Triple("Играть", Icons.Filled.PlayArrow, 0),
    Triple("Версии", Icons.Filled.List, 1),
    Triple("Настройки", Icons.Filled.Settings, 2),
    Triple("Аккаунт", Icons.Filled.Person, 3),
)

@Composable
fun WaveApp(vm: WaveViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        snackbar.showSnackbar(notice)
        vm.clearMessages()
    }
    LaunchedEffect(state.error) {
        if (state.error != null) {
            val error = state.error ?: return@LaunchedEffect
            snackbar.showSnackbar("Ошибка: $error")
            vm.clearMessages()
        }
    }

    WaveTheme {
        if (state.showConsole) {
            ConsoleScreen(state, onBack = { vm.setConsole(false) }, onRefresh = vm::refreshLog)
            return@WaveTheme
        }
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = { WaveBottomBar(state.tab, vm::openTab) },
        ) { padding ->
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(0xFF0A1526), WaveBg, WaveDeep))),
            ) {
                Box(
                    Modifier
                        .size(520.dp)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(WavePrimary.copy(alpha = 0.10f), Color.Transparent),
                                center = Offset(40f, 60f),
                                radius = 700f,
                            ),
                        ),
                )
                Box(Modifier.padding(padding).fillMaxSize()) {
                    Crossfade(targetState = state.tab, label = "tab") { tab ->
                        when (tab) {
                            0 -> HomeScreen(state, vm, onOpenConsole = { vm.setConsole(true) })
                            1 -> VersionsScreen(state, vm)
                            2 -> SettingsScreen(state, vm, onOpenConsole = { vm.setConsole(true) })
                            else -> AccountScreen(state, vm)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WaveBottomBar(selected: Int, onSelect: (Int) -> Unit) {
    Surface(color = Color(0xF20A0F19), tonalElevation = 0.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { (label, icon, index) ->
                val active = index == selected
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (active) WavePrimary.copy(alpha = 0.12f) else Color.Transparent)
                        .clickable { onSelect(index) }
                        .padding(vertical = 8.dp),
                ) {
                    Icon(
                        icon,
                        contentDescription = label,
                        tint = if (active) WavePrimary else WaveMuted,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        label,
                        color = if (active) WavePrimary else WaveMuted,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
fun HomeScreen(state: UiState, vm: WaveViewModel, onOpenConsole: () -> Unit) {
    val id = state.selectedVersion
    val installed = state.isInstalled(id)
    val installedInfo = state.installedVersion(id)
    val canPlay = id.isNotBlank() && state.account != null && !state.busy

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 18.dp),
    ) {
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Wave", color = WaveText, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                Text("Minecraft launcher", color = WaveMuted, fontSize = 12.sp, letterSpacing = 1.2.sp)
            }
            IconButton(onClick = onOpenConsole) {
                Icon(Icons.Filled.List, contentDescription = "Логи", tint = WaveMuted)
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = WaveSurfaceHi,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { vm.openTab(3) },
            ) {
                Row(
                    Modifier.padding(start = 6.dp, end = 14.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(state.account?.name ?: "?", 32.dp)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(state.account?.name ?: "Добавить", color = WaveText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("оффлайн", color = WaveMuted, fontSize = 10.sp)
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("ВЫБРАННАЯ ВЕРСИЯ", color = WaveMuted, fontSize = 10.sp, letterSpacing = 1.2.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (id.isBlank()) "Не выбрана" else id,
                        color = WaveText,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TypeBadge(installedInfo?.type ?: if (id.contains("snapshot") || id.contains("pre") || id.contains("rc")) "snapshot" else "release")
                        Spacer(Modifier.width(8.dp))
                        if (installed) {
                            Text("Установлена", color = WavePrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        } else {
                            Text("Не установлена", color = WaveMuted, fontSize = 12.sp)
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = WaveSurfaceHi,
                    modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable { vm.openTab(1) },
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Сменить", color = WaveText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = WaveMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }

            if (state.busy) {
                Spacer(Modifier.height(16.dp))
                val progress = state.progress
                LinearProgressIndicator(
                    progress = { progress?.fraction ?: 0f },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = WavePrimary,
                    trackColor = WaveSurfaceHi,
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(state.stage.ifBlank { "Работаю" }, color = WaveMuted, fontSize = 12.sp)
                    if (progress != null && progress.total > 0) {
                        Text("${(progress.fraction * 100).toInt()}%", color = WavePrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        GradientButton(
            text = when {
                state.running -> "Игра запущена"
                state.busy -> state.stage.ifBlank { "Подожди" }
                !installed -> "Скачать версию"
                else -> "Играть"
            },
            enabled = canPlay && id.isNotBlank(),
            icon = Icons.Filled.PlayArrow,
            onClick = { if (installed) vm.launch() else vm.install() },
        )
        if (state.account == null) {
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = WaveViolet.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth().clickable { vm.openTab(3) },
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Person, contentDescription = null, tint = WaveViolet, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Добавь оффлайн-аккаунт, чтобы играть", color = WaveText, fontSize = 12.sp)
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Память", String.format("%.1f ГБ", state.settings.ramMb / 1024f), Modifier.weight(1f)) { vm.openTab(2) }
            StatCard("Рендер", state.settings.renderer.uppercase(), Modifier.weight(1f)) { vm.openTab(2) }
            StatCard("Java", "${installedInfo?.javaMajor ?: 17}", Modifier.weight(1f)) { vm.openTab(2) }
        }

        Spacer(Modifier.height(22.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionHeader("УСТАНОВЛЕННЫЕ", Modifier.weight(1f))
            IconButton(onClick = { vm.refreshManifest(true) }) {
                Icon(Icons.Filled.Refresh, contentDescription = "Обновить", tint = WaveMuted, modifier = Modifier.size(18.dp))
            }
        }
        if (state.installed.isEmpty()) {
            EmptyHint(if (state.manifestLoaded) "Пока ничего не скачано. Выбери версию во вкладке «Версии»." else "Загружаю список версий…")
        } else {
            state.installed.take(6).forEach { version ->
                InstalledRow(version.id, version.javaMajor, selected = version.id == id, onPlay = {
                    vm.selectVersion(version.id)
                    vm.launch()
                }, onSelect = { vm.selectVersion(version.id) }, onDelete = { vm.uninstall(version.id) })
                Spacer(Modifier.height(8.dp))
            }
        }

        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Info, contentDescription = null, tint = WaveMuted, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text("Wave 0.1.0 • arm64 • Android 8.0+", color = WaveMuted, fontSize = 11.sp)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun InstalledRow(id: String, javaMajor: Int, selected: Boolean, onPlay: () -> Unit, onSelect: () -> Unit, onDelete: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) WavePrimary.copy(alpha = 0.08f) else WaveSurface.copy(alpha = 0.7f),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (selected) WavePrimary.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.05f),
        ),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onSelect),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(id, color = WaveText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("Java $javaMajor", color = WaveMuted, fontSize = 11.sp)
            }
            IconButton(onClick = onPlay) {
                Icon(Icons.Filled.PlayArrow, contentDescription = "Играть", tint = WavePrimary)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = WaveMuted, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
fun ErrorDialog(message: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ошибка") },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Ок") } },
    )
}

@Composable
fun StatusBanner(text: String) {
    Surface(color = WaveSurfaceHi, shape = RoundedCornerShape(14.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = WaveDanger, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(text, color = WaveText, fontSize = 12.sp)
        }
    }
}

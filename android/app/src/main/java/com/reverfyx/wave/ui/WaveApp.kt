package com.reverfyx.wave.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reverfyx.wave.WaveViewModel
import com.reverfyx.wave.core.UiState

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
        BackHandler(enabled = state.showConsole || state.tab != 0) {
            if (state.showConsole) vm.setConsole(false) else vm.openTab(0)
        }
        if (state.running) {
            GameScreen(state, vm)
            return@WaveTheme
        }
        if (state.showConsole) {
            ConsoleScreen(state, onBack = { vm.setConsole(false) }, onRefresh = vm::refreshLog)
            return@WaveTheme
        }
        if (state.loading) {
            LoadingScreen()
            return@WaveTheme
        }
        if (state.firstRun) {
            OnboardingScreen(vm)
            return@WaveTheme
        }
        Scaffold(containerColor = Color.Transparent, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
            WaveBackground {
                Crossfade(targetState = state.tab, label = "tab") { tab ->
                    Box(Modifier.padding(padding)) {
                        when (tab) {
                            0 -> MainMenu(state, vm)
                            1 -> VersionsScreen(state, vm, onBack = { vm.openTab(0) })
                            2 -> ModsScreen(state, vm, onBack = { vm.openTab(0) })
                            3 -> SettingsScreen(state, vm, onOpenConsole = { vm.setConsole(true) }, onBack = { vm.openTab(0) })
                            else -> AccountsScreen(state, vm, onBack = { vm.openTab(0) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LoadingScreen() {
    Box(
        Modifier.fillMaxSize().background(Color(0xFF1E1E1E)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("WAVE", color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.height(12.dp))
            CircularProgressIndicator(color = WavePrimary, strokeWidth = 3.dp, modifier = Modifier.size(26.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainMenu(state: UiState, vm: WaveViewModel) {
    var picker by remember { mutableStateOf(false) }
    val installed = state.isInstalled(state.selectedVersion)
    val selected = state.installedVersion(state.selectedVersion)

    Box(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 22.dp)) {
            Spacer(Modifier.height(18.dp))
            Text(
                "WAVE",
                color = Color.White,
                fontSize = 52.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp,
                style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, offset = androidx.compose.ui.geometry.Offset(3f, 4f), blurRadius = 0f)),
            )
            Text("JAVA EDITION", color = WaveMuted, fontSize = 11.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(26.dp))

            Column(Modifier.widthIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                McButton(
                    text = if (installed) "Играть" else "Скачать",
                    primary = true,
                    enabled = state.account != null && !state.busy && !state.running,
                    loading = state.busy,
                ) { if (installed) vm.launch() else vm.install() }
                McButton("Версии") { vm.openTab(1) }
                McButton("Моды и шейдеры") { vm.openTab(2) }
                McButton("Настройки") { vm.openTab(3) }
            }

            if (state.busy) {
                Spacer(Modifier.height(14.dp))
                Text(state.stage.ifEmpty { "Загрузка" }, color = WaveMuted, fontSize = 11.sp)
                Spacer(Modifier.height(5.dp))
                LinearProgressIndicator(
                    progress = { state.progress?.fraction ?: 0f },
                    modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth().height(6.dp),
                    color = WavePrimary,
                    trackColor = Color(0xFF3A3A3A),
                )
            }

            Spacer(Modifier.weight(1f))
        }

        Row(
            Modifier.align(Alignment.TopEnd).padding(top = 18.dp, end = 18.dp),
        ) {
            AccountChip(name = state.account?.name ?: "Гость", onClick = { vm.openTab(4) })
        }

        Row(
            Modifier.align(Alignment.BottomStart).padding(start = 22.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.clickable { picker = true }) {
                Text(
                    state.selectedVersion.ifEmpty { "выбрать версию" },
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (installed) "Java ${selected?.javaMajor ?: 17} · нажми, чтобы сменить" else "не установлена · нажми, чтобы сменить",
                    color = WaveMuted,
                    fontSize = 10.sp,
                )
            }
        }
        Text(
            "0.4.14",
            color = Color(0xFF6E6E6E),
            fontSize = 10.sp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 16.dp),
        )
    }

    if (picker) {
        VersionPickerSheet(state, onDismiss = { picker = false }, onRefresh = { vm.refreshManifest(true) }) { id ->
            vm.selectVersion(id)
            picker = false
        }
    }
}

@Composable
fun McButton(text: String, primary: Boolean = false, enabled: Boolean = true, loading: Boolean = false, onClick: () -> Unit) {
    val fill = when {
        !enabled -> Color(0xFF4A4A4A)
        primary -> Color(0xFF3C8527)
        else -> Color(0xFF484848)
    }
    val border = when {
        !enabled -> Color(0xFF303030)
        primary -> Color(0xFF2A5E1B)
        else -> Color(0xFF1C1C1C)
    }
    val scale by animateFloatAsState(if (enabled) 1f else 0.99f, label = "mc")
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = fill,
        border = BorderStroke(2.dp, border),
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(52.dp).scale(scale),
    ) {
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(20.dp))
            } else if (primary) {
                Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
            if (primary || loading) Spacer(Modifier.width(8.dp))
            Text(
                text,
                color = if (enabled) Color.White else Color(0xFF9A9A9A),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0x66000000), offset = androidx.compose.ui.geometry.Offset(1.5f, 2f))),
            )
        }
    }
}

@Composable
fun AccountChip(name: String, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(6.dp), color = Color(0xFF333333), border = BorderStroke(2.dp, Color(0xFF151515)), onClick = onClick) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(28.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF5BBE4C)),
                contentAlignment = Alignment.Center,
            ) {
                Text(name.take(1).uppercase(), color = Color(0xFF0C1507), fontSize = 14.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.width(8.dp))
            Column {
                Text(name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text("Offline", color = WaveMuted, fontSize = 9.sp)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VersionPickerSheet(
    state: UiState,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var search by remember { mutableStateOf("") }
    var releasesOnly by remember { mutableStateOf(false) }
    LaunchedEffect(state.versions.isEmpty()) {
        if (state.versions.isEmpty() && !state.manifestLoaded) onRefresh()
    }
    val filtered = remember(state.versions, search, releasesOnly) {
        state.versions.filter { v ->
            (search.isBlank() || v.id.contains(search.trim(), true)) &&
                (!releasesOnly || v.type == "release")
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = Color(0xFF2B2B2B)) {
        Column(Modifier.padding(horizontal = 18.dp)) {
            Text("Выбор версии", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Поиск: 1.12.2, 1.21, fabric…", color = WaveMuted, fontSize = 13.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = WavePrimary,
                    unfocusedBorderColor = Color(0xFF3A3A3A),
                    cursorColor = WavePrimary,
                ),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Все", !releasesOnly) { releasesOnly = false }
                PillButton("Релизы", releasesOnly) { releasesOnly = true }
                Text(
                    "${filtered.size} шт.",
                    color = WaveMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
            Spacer(Modifier.height(6.dp))
            if (state.versions.isEmpty()) {
                Text(
                    if (state.manifestLoaded) "Список пуст" else "Загружаю список версий…",
                    color = WaveMuted,
                    fontSize = 13.sp,
                )
                TextButton(onClick = onRefresh) { Text("Обновить", color = WavePrimary) }
            }
            androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().height(480.dp)) {
                items(filtered.size) { index ->
                    val version = filtered[index]
                    val active = version.id == state.selectedVersion
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(version.id) }
                            .background(if (active) Color(0xFF3C8527) else Color.Transparent)
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(version.id, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(
                            if (state.isInstalled(version.id)) "установлена" else version.type,
                            color = if (state.isInstalled(version.id)) WavePrimary else WaveMuted,
                            fontSize = 10.sp,
                        )
                    }
                }
                item { Spacer(Modifier.height(18.dp)) }
            }
        }
    }
}

@Composable
fun Alert(title: String, text: String, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("Ок") } },
        title = { Text(title) },
        text = { Text(text) },
    )
}

package com.reverfyx.wave.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.geometry.Offset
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

private data class TabItem(val label: String, val icon: ImageVector, val index: Int)

private val tabs = listOf(
    TabItem("Играть", Icons.Filled.PlayArrow, 0),
    TabItem("Версии", Icons.Filled.List, 1),
    TabItem("Моды", Icons.Filled.Star, 2),
    TabItem("Настройки", Icons.Filled.Settings, 3),
    TabItem("Аккаунт", Icons.Filled.AccountCircle, 4),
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
        if (state.loading) {
            LoadingScreen()
            return@WaveTheme
        }
        if (state.firstRun) {
            OnboardingScreen(vm)
            return@WaveTheme
        }
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = { WaveBottomBar(state.tab, vm::openTab) },
        ) { padding ->
            WaveBackground {
                Crossfade(targetState = state.tab, label = "tab") { tab ->
                    Box(Modifier.padding(padding)) {
                        when (tab) {
                            0 -> HomeScreen(state, vm)
                            1 -> VersionsScreen(state, vm)
                            2 -> ModsScreen(state, vm)
                            3 -> SettingsScreen(state, vm, onOpenConsole = { vm.setConsole(true) })
                            else -> AccountsScreen(state, vm)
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
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0C2030), WaveBg, WaveDeep))),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Wave", color = WaveText, fontSize = 44.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.height(10.dp))
            CircularProgressIndicator(color = WavePrimary, strokeWidth = 3.dp, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
fun WaveBackground(content: @Composable () -> Unit) {
    val transition = rememberInfiniteTransition(label = "bg")
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9000), RepeatMode.Reverse),
        label = "shift",
    )
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0B1B2B), WaveBg, WaveDeep))),
    ) {
        Box(
            Modifier
                .size(560.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(WavePrimary.copy(alpha = 0.11f + 0.05f * shift), Color.Transparent),
                        center = Offset(120f + 80f * shift, 40f),
                        radius = 760f,
                    ),
                ),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(WaveAccent.copy(alpha = 0.10f), Color.Transparent),
                        center = Offset(900f, 1500f),
                        radius = 900f,
                    ),
                ),
        )
        content()
    }
}

@Composable
fun WaveBottomBar(current: Int, onSelect: (Int) -> Unit) {
    Surface(
        color = Color(0xFF0A1220).copy(alpha = 0.95f),
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier
                .navigationBarsPadding()
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { tab ->
                val active = current == tab.index
                val tint by animateColorAsState(if (active) WavePrimary else WaveMuted, label = "tint")
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelect(tab.index) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) WavePrimary.copy(alpha = 0.14f) else Color.Transparent)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Icon(tab.icon, contentDescription = tab.label, tint = tint, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(tab.label, color = tint, fontSize = 10.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(state: UiState, vm: WaveViewModel) {
    var picker by remember { mutableStateOf(false) }
    val installed = state.isInstalled(state.selectedVersion)
    val selected = state.installedVersion(state.selectedVersion)
    val fabric = state.selectedVersion.startsWith("fabric-loader")

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 18.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Wave", color = WaveText, fontSize = 34.sp, fontWeight = FontWeight.Black, letterSpacing = (-1).sp)
                Text("Minecraft Bedrock style", color = WaveMuted, fontSize = 12.sp)
            }
            AccountChip(name = state.account?.name ?: "Гость", onClick = { vm.openTab(4) })
        }
        Spacer(Modifier.height(26.dp))

        Surface(
            shape = RoundedCornerShape(28.dp),
            color = WaveSurface.copy(alpha = 0.78f),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(20.dp)) {
                Text("ВЫБРАННАЯ ВЕРСИЯ", color = WaveMuted, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        state.selectedVersion.ifEmpty { "Не выбрана" },
                        color = WaveText,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = WaveSurfaceHi,
                        onClick = { picker = true },
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Сменить", color = WaveText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Filled.KeyboardArrowDown, null, tint = WaveMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TypeBadge(if (fabric) "fabric" else selected?.type ?: "release", if (fabric) WaveViolet else WavePrimary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (installed) "Установлена" + if (selected != null) " · Java ${selected.javaMajor}" else "Не установлена",
                        color = WaveMuted,
                        fontSize = 12.sp,
                    )
                }
                Spacer(Modifier.height(6.dp))
                if (state.accounts.isEmpty()) {
                    Text("Создай аккаунт на вкладке «Аккаунт»", color = WaveDanger, fontSize = 12.sp)
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        if (!installed) {
            BigButton(
                text = "Скачать версию",
                icon = Icons.Filled.PlayArrow,
                enabled = state.selectedVersion.isNotBlank() && !state.busy,
                loading = state.busy,
            ) { vm.install() }
            Spacer(Modifier.height(10.dp))
            OutlinedAction("Установить Fabric для модов", enabled = state.selectedVersion.isNotBlank() && !state.busy) {
                vm.installFabric()
            }
        } else {
            BigButton(
                text = if (state.running) "Игра запущена" else "Играть",
                icon = Icons.Filled.PlayArrow,
                enabled = state.account != null && !state.busy && !state.running,
                loading = state.busy && state.stage == "Подготовка",
            ) { vm.launch() }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallAction("Моды", Modifier.weight(1f)) { vm.openTab(2) }
                SmallAction("Консоль", Modifier.weight(1f)) { vm.setConsole(true) }
                SmallAction("Обновить", Modifier.weight(1f)) { vm.install(state.selectedVersion) }
            }
        }

        if (state.progress != null && state.busy) {
            Spacer(Modifier.height(16.dp))
            val fraction = state.progress.fraction
            Column(Modifier.fillMaxWidth()) {
                Text(
                    state.stage.ifEmpty { "Загрузка" },
                    color = WaveText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                    color = WavePrimary,
                    trackColor = WaveSurfaceHi,
                )
            }
        }

        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Память", "${state.settings.ramMb} МБ", Modifier.weight(1f))
            StatCard("Рендер", state.settings.renderer.uppercase(), Modifier.weight(1f))
            StatCard("Java", "${selected?.javaMajor ?: 21}", Modifier.weight(1f))
        }
        Spacer(Modifier.weight(1f))
        Text(
            "Wave ${com.reverfyx.wave.BuildConfig.VERSION_NAME} · зеркало для РФ внутри",
            color = WaveMuted.copy(alpha = 0.7f),
            fontSize = 11.sp,
            modifier = Modifier.padding(bottom = 10.dp),
        )
    }

    if (picker) {
        VersionPickerSheet(
            state = state,
            onDismiss = { picker = false },
            onSelect = { id ->
                vm.selectVersion(id)
                picker = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VersionPickerSheet(state: UiState, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = WaveSurface,
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
            Text("Выбор версии", color = WaveText, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            val list = state.versions.take(80)
            androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().height(520.dp)) {
                items(list.size) { index ->
                    val version = list[index]
                    val active = version.id == state.selectedVersion
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelect(version.id) }
                            .background(if (active) WavePrimary.copy(alpha = 0.10f) else Color.Transparent)
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(version.id, color = WaveText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (state.isInstalled(version.id)) "Установлена" else version.type,
                                color = if (state.isInstalled(version.id)) WavePrimary else WaveMuted,
                                fontSize = 11.sp,
                            )
                        }
                        if (active) Icon(Icons.Filled.Star, null, tint = WavePrimary, modifier = Modifier.size(18.dp))
                    }
                }
                item { Spacer(Modifier.height(18.dp)) }
            }
        }
    }
}

@Composable
private fun BigButton(text: String, icon: ImageVector, enabled: Boolean, loading: Boolean, onClick: () -> Unit) {
    val scale by animateFloatAsState(if (enabled) 1f else 0.98f, label = "scale")
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = if (enabled) WavePrimary else WaveSurfaceHi,
        modifier = Modifier
            .fillMaxWidth()
            .height(66.dp)
            .scale(scale)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) {
                CircularProgressIndicator(color = WaveDeep, strokeWidth = 3.dp, modifier = Modifier.size(24.dp))
            } else {
                Icon(icon, null, tint = if (enabled) WaveDeep else WaveMuted, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text,
                color = if (enabled) WaveDeep else WaveMuted,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
            )
        }
    }
}

@Composable
private fun OutlinedAction(text: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.Transparent,
        border = androidx.compose.foundation.BorderStroke(1.dp, WaveViolet.copy(alpha = if (enabled) 0.5f else 0.2f)),
        modifier = Modifier.fillMaxWidth().height(48.dp).clickable(enabled = enabled, onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text, color = if (enabled) WaveViolet else WaveMuted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SmallAction(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = WaveSurface.copy(alpha = 0.8f),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.05f)),
        modifier = modifier.height(46.dp).clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text, color = WaveText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun AccountChip(name: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = WaveSurface.copy(alpha = 0.85f),
        onClick = onClick,
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(listOf(WaveViolet, WaveAccent))),
                contentAlignment = Alignment.Center,
            ) {
                Text(name.take(1).uppercase(), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.width(8.dp))
            Column {
                Text(name, color = WaveText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("оффлайн", color = WaveMuted, fontSize = 10.sp)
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

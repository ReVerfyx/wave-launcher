package com.reverfyx.wave.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reverfyx.wave.WaveViewModel
import com.reverfyx.wave.core.UiState
import com.reverfyx.wave.core.VersionEntry

@Composable
fun VersionsScreen(state: UiState, vm: WaveViewModel, onBack: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("all") }
    val list = remember(state.versions, query, filter, state.installed) {
        state.versions.filter { version ->
            val queryOk = query.isBlank() || version.id.contains(query, ignoreCase = true)
            val filterOk = when (filter) {
                "release" -> version.type == "release"
                "snapshot" -> version.type != "release"
                "installed" -> state.isInstalled(version.id)
                else -> true
            }
            queryOk && filterOk
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 18.dp),
    ) {
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Назад", tint = WaveText)
            }
            Column(Modifier.weight(1f)) {
                Text("Версии", color = WaveText, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                Text("${state.versions.size} версий · ${state.installed.size} установлено", color = WaveMuted, fontSize = 12.sp)
            }
            IconButton(onClick = { vm.refreshManifest(true) }) {
                Icon(Icons.Filled.Refresh, contentDescription = "Обновить", tint = WaveMuted)
            }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Поиск версии", color = WaveMuted) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = WaveMuted) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = WavePrimary.copy(alpha = 0.5f),
                unfocusedBorderColor = Color.White.copy(alpha = 0.06f),
                focusedContainerColor = WaveSurface.copy(alpha = 0.6f),
                unfocusedContainerColor = WaveSurface.copy(alpha = 0.6f),
                focusedTextColor = WaveText,
                unfocusedTextColor = WaveText,
            ),
        )
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("all" to "Все", "release" to "Релизы", "snapshot" to "Снапшоты", "installed" to "Мои").forEach { (key, label) ->
                PillButton(label, filter == key) { filter = key }
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = { it.id }) { version ->
                VersionRow(
                    version = version,
                    installed = state.isInstalled(version.id),
                    selected = version.id == state.selectedVersion,
                    fabric = state.fabricIds.contains(version.id),
                    busy = state.busy,
                    onSelect = { vm.selectVersion(version.id) },
                    onInstall = { vm.install(version.id) },
                    onPlay = {
                        vm.selectVersion(version.id)
                        vm.launch()
                    },
                    onFabric = { vm.installFabric(version.id) },
                    onDelete = { vm.uninstall(version.id) },
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun VersionRow(
    version: VersionEntry,
    installed: Boolean,
    selected: Boolean,
    fabric: Boolean,
    busy: Boolean,
    onSelect: () -> Unit,
    onInstall: () -> Unit,
    onPlay: () -> Unit,
    onFabric: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) WavePrimary.copy(alpha = 0.08f) else WaveSurface.copy(alpha = 0.72f),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (selected) WavePrimary.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.05f),
        ),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onSelect),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        version.id,
                        color = WaveText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (selected) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Filled.Check, contentDescription = null, tint = WavePrimary, modifier = Modifier.size(14.dp))
                    }
                    if (fabric) {
                        Spacer(Modifier.width(6.dp))
                        TypeBadge("fabric", WaveViolet)
                    }
                }
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(version.releaseTime.take(10), color = WaveMuted, fontSize = 11.sp)
                    Spacer(Modifier.width(8.dp))
                    TypeBadge(
                        version.type,
                        when (version.type) {
                            "release" -> WavePrimary
                            "snapshot" -> WaveAccent
                            else -> WaveViolet
                        },
                    )
                }
            }
            if (installed) {
                TextButton(onClick = onFabric, enabled = !busy) {
                    Text("Fabric", color = WaveViolet, fontSize = 11.sp)
                }
                IconButton(onClick = onPlay, enabled = !busy) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = "Играть", tint = WavePrimary)
                }
                IconButton(onClick = onDelete, enabled = !busy) {
                    Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = WaveMuted, modifier = Modifier.size(18.dp))
                }
            } else {
                TextButton(onClick = onInstall, enabled = !busy) {
                    Text("Скачать", color = WavePrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun ConsoleScreen(state: UiState, onBack: () -> Unit, onRefresh: () -> Unit) {
    val context = LocalContext.current
    Column(
        Modifier
            .fillMaxSize()
            .background(WaveDeep)
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Назад", tint = WaveText)
            }
            Column(Modifier.weight(1f)) {
                Text("Логи", color = WaveText, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (state.logPath.isBlank()) "лог ещё не создан" else state.logPath.substringAfterLast('/'),
                    color = WaveMuted,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Filled.Refresh, contentDescription = "Обновить", tint = WaveMuted)
            }
            IconButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    val path = state.logPath
                    val text = if (path.isNotBlank()) {
                        runCatching { java.io.File(path).readText() }.getOrDefault(state.logText)
                    } else state.logText
                    putExtra(Intent.EXTRA_TEXT, text.take(400_000))
                }
                context.startActivity(Intent.createChooser(send, "Поделиться логом"))
            }) {
                Icon(Icons.Filled.Share, contentDescription = "Поделиться", tint = WaveMuted)
            }
        }
        Spacer(Modifier.height(8.dp))
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF070B13),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
            modifier = Modifier.weight(1f).fillMaxWidth().padding(bottom = 12.dp),
        ) {
            if (state.logText.isBlank()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Здесь появится вывод игры и лаунчера", color = WaveMuted, fontSize = 12.sp)
                }
            } else {
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                ) {
                    Text(
                        state.logText,
                        color = Color(0xFFB8C7DA),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                    )
                }
            }
        }
    }
}

package com.reverfyx.wave.ui

import androidx.compose.material.icons.filled.ArrowBack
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.reverfyx.wave.WaveViewModel
import com.reverfyx.wave.core.AddonFile
import com.reverfyx.wave.core.ModHit
import com.reverfyx.wave.core.UiState
import kotlinx.coroutines.delay

private data class KindTab(val key: String, val label: String)

private val kinds = listOf(
    KindTab("mod", "Моды"),
    KindTab("shader", "Шейдеры"),
    KindTab("resourcepack", "Текстуры"),
)

@Composable
fun ModsScreen(state: UiState, vm: WaveViewModel, onBack: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var zipDialog by remember { mutableStateOf(false) }
    val fabric = state.selectedVersion.startsWith("fabric-loader")

    LaunchedEffect(state.addonKind) { vm.refreshAddons(state.addonKind) }
    LaunchedEffect(query, state.addonKind, state.addonSource) {
        if (query.length >= 2) {
            delay(450)
            vm.searchAddons(query, state.addonKind)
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
                Icon(androidx.compose.material.icons.Icons.Filled.ArrowBack, contentDescription = "Назад", tint = WaveText)
            }
            Column(Modifier.weight(1f)) {
                Text("Моды", color = WaveText, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    (if (state.addonSource == "curseforge") "CurseForge" else "Modrinth") + " · моды, шейдеры, текстуры",
                    color = WaveMuted,
                    fontSize = 12.sp,
                )
            }
            IconButton(onClick = { zipDialog = true }) {
                Icon(Icons.Filled.Add, "Добавить zip по ссылке", tint = WaveMuted)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            kinds.forEach { kind ->
                PillButton(kind.label, state.addonKind == kind.key) { vm.setAddonKind(kind.key) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Modrinth", state.addonSource == "modrinth") { vm.setAddonSource("modrinth") }
            PillButton("CurseForge", state.addonSource == "curseforge") { vm.setAddonSource("curseforge") }
        }
        if (state.addonSource == "curseforge") {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = state.cfKey,
                onValueChange = vm::setCfKey,
                placeholder = { Text("API key CurseForge", color = WaveMuted, fontSize = 13.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                textStyle = androidx.compose.ui.text.TextStyle(color = WaveText, fontSize = 13.sp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = WavePrimary,
                    unfocusedBorderColor = WaveSurfaceHi,
                    cursorColor = WavePrimary,
                ),
            )
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Поиск: sodium, shaders, faithful…", color = WaveMuted) },
            leadingIcon = { Icon(Icons.Filled.Search, null, tint = WaveMuted) },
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
        if (state.addonKind == "mod" && !fabric) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = WaveViolet.copy(alpha = 0.10f),
                border = androidx.compose.foundation.BorderStroke(1.dp, WaveViolet.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Моды требуют Fabric", color = WaveText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Выбрана ванильная версия", color = WaveMuted, fontSize = 11.sp)
                    }
                    TextButton(onClick = { vm.installFabric() }, enabled = !state.busy) {
                        Text("Установить", color = WaveViolet, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.searching) {
                item {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) {
                        CircularProgressIndicator(color = WavePrimary, strokeWidth = 3.dp, modifier = Modifier.size(22.dp))
                    }
                }
            }
            items(state.searchResults, key = { it.id }) { hit ->
                ModRow(
                    hit = hit,
                    installing = state.busy && state.installTarget == hit.id,
                    onInstall = { vm.installAddon(hit.id) },
                )
            }
            if (state.searchResults.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(6.dp))
                    Text("УСТАНОВЛЕНО", color = WaveMuted, fontSize = 10.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (state.addons.isEmpty() && state.searchResults.isEmpty() && !state.searching) {
                item {
                    Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) {
                        Text(
                            if (query.isBlank()) "Пока пусто. Найди мод по поиску." else "Ничего не найдено",
                            color = WaveMuted,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
            items(state.addons, key = { it.path }) { file ->
                AddonRow(file, onDelete = { vm.deleteAddon(file.path) })
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (zipDialog) {
        ZipDialog(
            onDismiss = { zipDialog = false },
            onInstall = { url, name ->
                vm.installZip(url, state.addonKind, name)
                zipDialog = false
            },
        )
    }
}

@Composable
private fun ModRow(hit: ModHit, installing: Boolean, onInstall: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = WaveSurface.copy(alpha = 0.72f),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.05f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(WaveSurfaceHi),
                contentAlignment = Alignment.Center,
            ) {
                if (hit.iconUrl.isNotBlank()) {
                    AsyncImage(
                        model = hit.iconUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(hit.title.take(1).uppercase(), color = WavePrimary, fontWeight = FontWeight.Black)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(hit.title, color = WaveText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(hit.description, color = WaveMuted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    "${formatCount(hit.downloads)} загрузок · ${hit.author}",
                    color = WaveMuted.copy(alpha = 0.7f),
                    fontSize = 10.sp,
                )
            }
            if (installing) {
                CircularProgressIndicator(color = WavePrimary, strokeWidth = 3.dp, modifier = Modifier.size(20.dp))
            } else {
                TextButton(onClick = onInstall) {
                    Text("Ставить", color = WavePrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun AddonRow(file: AddonFile, onDelete: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = WaveSurface.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                file.name,
                color = WaveText,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            )
            Text(formatCount(file.size) + "Б", color = WaveMuted, fontSize = 10.sp)
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, "Удалить", tint = WaveMuted, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun ZipDialog(onDismiss: () -> Unit, onInstall: (String, String) -> Unit) {
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WaveSurface,
        title = { Text("Добавить файл по ссылке", color = WaveText) },
        text = {
            Column {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    singleLine = true,
                    label = { Text("URL .zip / .jar") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = WavePrimary,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.1f),
                        focusedTextColor = WaveText,
                        unfocusedTextColor = WaveText,
                    ),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Имя файла (необязательно)") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = WavePrimary,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.1f),
                        focusedTextColor = WaveText,
                        unfocusedTextColor = WaveText,
                    ),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (url.isNotBlank()) onInstall(url.trim(), name.trim()) }) {
                Text("Скачать", color = WavePrimary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена", color = WaveMuted) } },
    )
}

private fun formatCount(value: Long): String = when {
    value >= 1_000_000 -> String.format("%.1fM", value / 1_000_000.0)
    value >= 1_000 -> String.format("%.0fK", value / 1_000.0)
    else -> value.toString()
}

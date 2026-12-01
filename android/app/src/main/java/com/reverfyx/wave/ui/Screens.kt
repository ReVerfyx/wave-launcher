package com.reverfyx.wave.ui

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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import android.content.Intent

@Composable
fun VersionsScreen(state: UiState, vm: WaveViewModel) {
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
            Column(Modifier.weight(1f)) {
                Text("Версии", color = WaveText, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                Text("${state.versions.size} версий из манифеста Mojang", color = WaveMuted, fontSize = 12.sp)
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
            placeholder = { Text("Поиск версии, например 1.21", color = WaveMuted) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = WaveMuted) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = WavePrimary.copy(alpha = 0.6f),
                unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                focusedContainerColor = WaveSurface.copy(alpha = 0.6f),
                unfocusedContainerColor = WaveSurface.copy(alpha = 0.6f),
                focusedTextColor = WaveText,
                unfocusedTextColor = WaveText,
            ),
        )
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("all" to "Все", "release" to "Релизы", "snapshot" to "Снапшоты", "installed" to "Установленные")
                .forEach { (key, label) ->
                    PillButton(label, filter == key) { filter = key }
                }
        }
        Spacer(Modifier.height(12.dp))
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (state.manifestLoaded) "Ничего не найдено" else "Загружаю манифест…", color = WaveMuted)
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.id }) { version ->
                    VersionRow(
                        version = version,
                        installed = state.isInstalled(version.id),
                        selected = version.id == state.selectedVersion,
                        busy = state.busy,
                        onSelect = { vm.selectVersion(version.id) },
                        onInstall = { vm.install(version.id) },
                        onPlay = { vm.selectVersion(version.id); vm.launch() },
                        onDelete = { vm.uninstall(version.id) },
                    )
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun VersionRow(
    version: VersionEntry,
    installed: Boolean,
    selected: Boolean,
    busy: Boolean,
    onSelect: () -> Unit,
    onInstall: () -> Unit,
    onPlay: () -> Unit,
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
                }
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        version.releaseTime.take(10),
                        color = WaveMuted,
                        fontSize = 11.sp,
                    )
                    Spacer(Modifier.width(8.dp))
                    TypeBadge(version.type, when (version.type) {
                        "release" -> WavePrimary
                        "snapshot" -> WaveAccent
                        else -> WaveViolet
                    })
                }
            }
            if (installed) {
                IconButton(onClick = onPlay) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = "Играть", tint = WavePrimary)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = WaveMuted, modifier = Modifier.size(18.dp))
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = WaveSurfaceHi,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable(enabled = !busy, onClick = onInstall),
                ) {
                    Text(
                        "Скачать",
                        color = if (busy) WaveMuted else WaveText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun AccountScreen(state: UiState, vm: WaveViewModel) {
    var name by rememberSaveable { mutableStateOf("") }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 18.dp),
    ) {
        Spacer(Modifier.height(10.dp))
        Text("Аккаунт", color = WaveText, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text("Оффлайн-режим работает без интернета и без Microsoft", color = WaveMuted, fontSize = 12.sp)
        Spacer(Modifier.height(16.dp))

        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(state.account?.name ?: "?", 54.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(state.account?.name ?: "Нет аккаунта", color = WaveText, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (state.account != null) state.account.uuid else "Добавь ник ниже",
                        color = WaveMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TypeBadge("offline", WaveViolet)
            }
        }

        Spacer(Modifier.height(16.dp))
        GlassCard {
            SectionHeader("НОВЫЙ АККАУНТ")
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 16) name = it },
                singleLine = true,
                label = { Text("Никнейм") },
                supportingText = { Text("3–16 символов: латиница, цифры, _", color = WaveMuted, fontSize = 11.sp) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = WavePrimary,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.1f),
                    focusedTextColor = WaveText,
                    unfocusedTextColor = WaveText,
                ),
            )
            Spacer(Modifier.height(12.dp))
            GradientButton(
                text = "Добавить аккаунт",
                icon = Icons.Filled.Add,
                enabled = name.trim().length in 3..16,
                onClick = {
                    vm.addAccount(name.trim())
                    name = ""
                },
            )
        }

        Spacer(Modifier.height(18.dp))
        SectionHeader("СОХРАНЁННЫЕ")
        Spacer(Modifier.height(8.dp))
        if (state.accounts.isEmpty()) {
            EmptyHint("Аккаунтов пока нет")
        } else {
            state.accounts.forEach { account ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (account.name == state.account?.name) WavePrimary.copy(alpha = 0.08f) else WaveSurface.copy(alpha = 0.7f),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (account.name == state.account?.name) WavePrimary.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.05f),
                    ),
                    modifier = Modifier.fillMaxWidth().clickable { vm.selectAccount(account.name) },
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Person, contentDescription = null, tint = WaveMuted, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(account.name, color = WaveText, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        if (account.name == state.account?.name) {
                            TypeBadge("активен", WavePrimary)
                        }
                        IconButton(onClick = { vm.removeAccount(account.name) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = WaveMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        Spacer(Modifier.height(16.dp))
        GlassCard {
            Text("О лицензии", color = WaveText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Оффлайн-аккаунт не требует покупки игры и подходит для одиночной игры и серверов с offline-mode. " +
                    "Для официальных серверов нужен вход Microsoft — он появится в следующих версиях.",
                color = WaveMuted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }
        Spacer(Modifier.height(24.dp))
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
                    putExtra(Intent.EXTRA_TEXT, state.logText.take(100_000))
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

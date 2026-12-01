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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextFieldColors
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reverfyx.wave.WaveViewModel
import com.reverfyx.wave.core.Settings
import com.reverfyx.wave.core.UiState

@Composable
fun SettingsScreen(
    state: UiState,
    vm: WaveViewModel,
    onOpenConsole: () -> Unit,
    onBack: () -> Unit,
) {
    val settings = state.settings
    var jvmArgs by remember(settings.jvmArgs) { mutableStateOf(settings.jvmArgs) }
    var runtimeUrl by remember(settings.runtimeManifestUrl) { mutableStateOf(settings.runtimeManifestUrl.orEmpty()) }
    var widthText by remember(settings.width) { mutableStateOf(settings.width.toString()) }
    var heightText by remember(settings.height) { mutableStateOf(settings.height.toString()) }
    var mirrorText by remember(settings.mirrorBase) { mutableStateOf(settings.mirrorBase) }
    val update: ((Settings) -> Settings) -> Unit = { block -> vm.updateSettings(block(settings)) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 18.dp),
    ) {
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(androidx.compose.material.icons.Icons.Filled.ArrowBack, contentDescription = "Назад", tint = WaveText)
            }
            Column {
                Text("Настройки", color = WaveText, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                Text("Память, рендер, Java и загрузки", color = WaveMuted, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(16.dp))

        GlassCard {
            SectionHeader("ПРОИЗВОДИТЕЛЬНОСТЬ")
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Оперативная память", color = WaveText, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text(String.format("%.1f ГБ", settings.ramMb / 1024f), color = WavePrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = settings.ramMb.toFloat(),
                onValueChange = { value -> update { it.copy(ramMb = value.toInt()) } },
                valueRange = 512f..8192f,
                steps = 29,
                colors = SliderDefaults.colors(
                    thumbColor = WavePrimary,
                    activeTrackColor = WavePrimary,
                    inactiveTrackColor = WaveSurfaceHi,
                ),
            )
            Text(
                "Выделено для Java. Эконом-режим (512 МБ) подходит для слабых телефонов, но 1.21+ может подтормаживать.",
                color = WaveMuted,
                fontSize = 11.sp,
                lineHeight = 16.sp,
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    512 to "512 МБ",
                    768 to "768 МБ",
                    1024 to "1 ГБ",
                    1536 to "1.5 ГБ",
                    2048 to "2 ГБ",
                    3072 to "3 ГБ",
                ).forEach { (mb, label) ->
                    PillButton(label, settings.ramMb == mb) {
                        update { it.copy(ramMb = mb, minRamMb = minOf(256, mb / 2)) }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Рендер", color = WaveText, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("auto" to "Авто", "gl4es" to "GL4ES", "zink" to "Zink").forEach { (key, label) ->
                    PillButton(label, settings.renderer == key) {
                        update { it.copy(renderer = key) }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Масштаб разрешения", color = WaveText, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text("${(settings.resolutionScale * 100).toInt()}%", color = WavePrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = settings.resolutionScale,
                onValueChange = { value -> update { it.copy(resolutionScale = (Math.round(value * 10f) / 10f)) } },
                valueRange = 0.5f..1f,
                steps = 4,
                colors = SliderDefaults.colors(
                    thumbColor = WavePrimary,
                    activeTrackColor = WavePrimary,
                    inactiveTrackColor = WaveSurfaceHi,
                ),
            )
            SettingSwitch(
                title = "Своё разрешение",
                subtitle = "Задать ширину и высоту окна игры",
                checked = settings.customResolution,
                onCheckedChange = { value -> update { it.copy(customResolution = value) } },
            )
            if (settings.customResolution) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NumberField(
                        label = "Ширина",
                        value = widthText,
                        modifier = Modifier.weight(1f),
                        onChange = { text ->
                            widthText = text
                            text.toIntOrNull()?.let { value -> if (value in 320..4000) update { it.copy(width = value) } }
                        },
                    )
                    NumberField(
                        label = "Высота",
                        value = heightText,
                        modifier = Modifier.weight(1f),
                        onChange = { text ->
                            heightText = text
                            text.toIntOrNull()?.let { value -> if (value in 240..4000) update { it.copy(height = value) } }
                        },
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        GlassCard {
            SectionHeader("JAVA")
            Spacer(Modifier.height(12.dp))
            Text("Версия Java", color = WaveText, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            Text(
                "Авто подбирает Java под версию. Для Forge и версий до 1.17 всегда используется Java 8.",
                color = WaveMuted,
                fontSize = 11.sp,
                lineHeight = 16.sp,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PillButton("Авто", settings.javaMajorOverride == null) { update { it.copy(javaMajorOverride = null) } }
                listOf(8, 17, 21).forEach { major ->
                    PillButton("Java $major", settings.javaMajorOverride == major) {
                        update { it.copy(javaMajorOverride = major) }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = jvmArgs,
                onValueChange = {
                    jvmArgs = it
                    update { s -> s.copy(jvmArgs = it) }
                },
                label = { Text("Дополнительные JVM-аргументы") },
                placeholder = { Text("-XX:+UseG1GC", color = WaveMuted) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors(),
            )
            Text(
                "Например: -XX:+UseG1GC -XX:MaxGCPauseMillis=50",
                color = WaveMuted,
                fontSize = 11.sp,
            )
        }

        Spacer(Modifier.height(14.dp))
        GlassCard {
            SectionHeader("ЗАГРУЗКИ")
            Spacer(Modifier.height(12.dp))
            Text("Откуда качать файлы", color = WaveText, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("auto" to "Авто", "mirror" to "Зеркало РФ", "official" to "Официально").forEach { (key, label) ->
                    PillButton(label, settings.downloadSource == key) {
                        update { it.copy(downloadSource = key) }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Авто: сначала официальные серверы, при недоступности — зеркало. Для РФ рекомендуется «Зеркало РФ».",
                color = WaveMuted,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = mirrorText,
                onValueChange = {
                    mirrorText = it
                    update { s -> s.copy(mirrorBase = it.trim()) }
                },
                label = { Text("Адрес зеркала") },
                placeholder = { Text("https://2.26.85.86/mc", color = WaveMuted) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors(),
            )
        }

        Spacer(Modifier.height(14.dp))
        GlassCard {
            SectionHeader("КОМПОНЕНТЫ")
            Spacer(Modifier.height(10.dp))
            Text(
                "Java-рантайм и GL-мост скачиваются один раз и проверяются по SHA1.",
                color = WaveMuted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = runtimeUrl,
                onValueChange = {
                    runtimeUrl = it
                    update { s -> s.copy(runtimeManifestUrl = it.ifBlank { null }) }
                },
                label = { Text("Свой манифест компонентов (URL)") },
                placeholder = { Text("https://…/runtime.json", color = WaveMuted) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors(),
            )
            Spacer(Modifier.height(12.dp))
            GradientButton(
                text = if (state.busy) "Скачиваю…" else "Скачать компоненты",
                enabled = !state.busy,
                onClick = { vm.installRuntime(17) },
            )
        }

        Spacer(Modifier.height(14.dp))
        GlassCard {
            SectionHeader("ПРОЧЕЕ")
            SettingSwitch("Автообновление списка версий", "Обновлять манифест при запуске", settings.autoUpdate) { value ->
                update { it.copy(autoUpdate = value) }
            }
            SettingSwitch("Показывать лог", "Открывать консоль после запуска", settings.showLog) { value ->
                update { it.copy(showLog = value) }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onOpenConsole).padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.List, contentDescription = null, tint = WaveMuted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text("Открыть логи", color = WaveText, fontSize = 15.sp, modifier = Modifier.weight(1f))
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                    val settings = Settings()
                    vm.updateSettings(settings)
                }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Info, contentDescription = null, tint = WaveMuted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text("Сбросить настройки", color = WaveText, fontSize = 15.sp)
            }
        }

        Spacer(Modifier.height(14.dp))
        GlassCard {
            Text("Wave Launcher 0.1.0", color = WaveText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Rust-ядро, Kotlin/Compose UI. Лицензия MIT. Minecraft — торговая марка Mojang Studios; проект не связан с Mojang.",
                color = WaveMuted,
                fontSize = 11.sp,
                lineHeight = 16.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text("Хранилище: ${state.installed.size} установленных версий", color = WaveMuted, fontSize = 11.sp)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun fieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = WavePrimary,
    unfocusedBorderColor = Color.White.copy(alpha = 0.1f),
    focusedTextColor = WaveText,
    unfocusedTextColor = WaveText,
)

@Composable
private fun NumberField(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { text -> if (text.all { it.isDigit() } && text.length <= 4) onChange(text) },
        label = { Text(label) },
        singleLine = true,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = fieldColors(),
    )
}

@Composable
private fun SettingSwitch(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = WaveText, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = WaveMuted, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF04120F),
                checkedTrackColor = WavePrimary,
                uncheckedThumbColor = WaveMuted,
                uncheckedTrackColor = WaveSurfaceHi,
            ),
        )
    }
}

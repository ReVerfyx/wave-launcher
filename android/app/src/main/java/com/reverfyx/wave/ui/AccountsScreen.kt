package com.reverfyx.wave.ui

import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.foundation.background

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reverfyx.wave.WaveViewModel
import com.reverfyx.wave.core.Account
import com.reverfyx.wave.core.UiState

@Composable
fun AccountsScreen(state: UiState, vm: WaveViewModel, onBack: () -> Unit) {
    var name by remember { mutableStateOf("") }
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 18.dp),
    ) {
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.IconButton(onClick = onBack) {
                Icon(androidx.compose.material.icons.Icons.Filled.ArrowBack, contentDescription = "Назад", tint = WaveText)
            }
            Column {
                Text("Профиль", color = WaveText, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                Text("Оффлайн-аккаунты", color = WaveMuted, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(16.dp))
        GlassCard {
            Text("Новый профиль", color = WaveText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 16) name = it },
                    singleLine = true,
                    placeholder = { Text("Ник", color = WaveMuted) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = WavePrimary.copy(alpha = 0.6f),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                        focusedContainerColor = WaveSurfaceHi,
                        unfocusedContainerColor = WaveSurfaceHi,
                        focusedTextColor = WaveText,
                        unfocusedTextColor = WaveText,
                    ),
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (name.isNotBlank()) WavePrimary else WaveSurfaceHi,
                    onClick = {
                        vm.addAccount(name.trim())
                        name = ""
                    },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.height(52.dp),
                ) {
                    Text(
                        "Добавить",
                        color = if (name.isNotBlank()) WaveDeep else WaveMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 15.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "Профили (${state.accounts.size})",
            color = WaveText,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.accounts, key = { it.name }) { account ->
                AccountRow(
                    account = account,
                    selected = account.name == state.account?.name,
                    onSelect = { vm.selectAccount(account.name) },
                    onDelete = { vm.removeAccount(account.name) },
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun AccountRow(account: Account, selected: Boolean, onSelect: () -> Unit, onDelete: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) WavePrimary.copy(alpha = 0.08f) else WaveSurface.copy(alpha = 0.72f),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (selected) WavePrimary.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.05f),
        ),
        onClick = onSelect,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.linearGradient(listOf(WaveViolet, WaveAccent))),
                contentAlignment = Alignment.Center,
            ) {
                Text(account.name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Black, fontSize = 16.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(account.name, color = WaveText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(account.uuid.take(13), color = WaveMuted, fontSize = 10.sp)
            }
            if (selected) {
                Icon(Icons.Filled.Check, null, tint = WavePrimary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, "Удалить", tint = WaveMuted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

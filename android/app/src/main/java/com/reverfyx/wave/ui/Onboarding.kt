package com.reverfyx.wave.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reverfyx.wave.WaveViewModel

private val coolNames = listOf("Steve", "Alex", "Ari", "Efe", "Kai", "Makena", "Noor", "Sunny", "Zuri")

@Composable
fun OnboardingScreen(vm: WaveViewModel) {
    var name by remember { mutableStateOf("") }
    WaveBackground {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 22.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Brush.linearGradient(listOf(WaveViolet, WaveAccent, WavePrimary))),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    name.take(1).ifBlank { "W" }.uppercase(),
                    color = Color.White,
                    fontSize = 44.sp,
                    fontWeight = FontWeight.Black,
                )
            }
            Spacer(Modifier.height(18.dp))
            Text("Wave", color = WaveText, fontSize = 40.sp, fontWeight = FontWeight.Black)
            Text(
                "Minecraft с интерфейсом как в Bedrock",
                color = WaveMuted,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(30.dp))
            GlassCard {
                Text("Придумай ник", color = WaveText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 16) name = it },
                    singleLine = true,
                    placeholder = { Text("Например, ReVerfyx", color = WaveMuted) },
                    modifier = Modifier.fillMaxWidth(),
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
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { name = coolNames.random() }) {
                        Text("Случайный ник", color = WaveAccent, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (name.isNotBlank()) WavePrimary else WaveSurfaceHi,
                    onClick = { vm.addAccountAndPlay(name.trim()) },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "Создать аккаунт",
                            color = if (name.isNotBlank()) WaveDeep else WaveMuted,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Оффлайн-аккаунт: без пароля и входа в Microsoft.",
                    color = WaveMuted,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = { vm.skipOnboarding() }) {
                Text("Позже", color = WaveMuted, fontSize = 12.sp)
            }
        }
    }
}

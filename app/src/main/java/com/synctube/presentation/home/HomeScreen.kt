package com.synctube.presentation.home

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.synctube.presentation.room.RoomViewModel

@Composable
fun HomeScreen(
    onRoomCreated: (String) -> Unit,
    onRoomJoined: (String) -> Unit,
    viewModel: RoomViewModel = hiltViewModel()
) {
    var joinCode by remember { mutableStateOf("") }
    var showJoinDialog by remember { mutableStateOf(false) }

    // Пульсуюча анімація для логотипу
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val scale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            tween(1500, easing = EaseInOutSine),
            RepeatMode.Reverse
        ),
        label = "scale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0F0F0F), Color(0xFF1A0000), Color(0xFF0F0F0F))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier.padding(32.dp)
        ) {
            // ── Логотип ────────────────────────────────────────────────
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.scale(scale)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayCircleFilled,
                    contentDescription = "SyncTube",
                    tint = Color.Red,
                    modifier = Modifier.size(72.dp)
                )
                Text(
                    text = "SyncTube",
                    color = Color.White,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "Дивіться YouTube разом",
                    color = Color.Gray,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(16.dp))

            // ── Створити кімнату ───────────────────────────────────────
            Button(
                onClick = {
                    val roomId = viewModel.createRoom()
                    onRoomCreated(roomId)
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.Red),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.AddCircle, "Створити", tint = Color.White)
                Spacer(Modifier.width(8.dp))
                Text("Створити кімнату", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }

            // ── Розділювач ─────────────────────────────────────────────
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                HorizontalDivider(modifier = Modifier.weight(1f), color = Color.Gray.copy(alpha = 0.3f))
                Text(" або ", color = Color.Gray, fontSize = 13.sp)
                HorizontalDivider(modifier = Modifier.weight(1f), color = Color.Gray.copy(alpha = 0.3f))
            }

            // ── Приєднатись ────────────────────────────────────────────
            OutlinedButton(
                onClick = { showJoinDialog = true },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                border = BorderStroke(1.dp, Brush.horizontalGradient(listOf(Color.Red.copy(0.6f), Color.Red))),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.GroupAdd, "Приєднатись", tint = Color.Red)
                Spacer(Modifier.width(8.dp))
                Text("Приєднатись до кімнати", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }

            // ── Фічі ───────────────────────────────────────────────────
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FeatureChip("🛡️ AdBlock", Modifier.weight(1f))
                FeatureChip("⏭ SponsorBlock", Modifier.weight(1f))
                FeatureChip("🔗 P2P", Modifier.weight(1f))
            }
        }
    }

    // ── Діалог введення коду ───────────────────────────────────────────────
    if (showJoinDialog) {
        AlertDialog(
            onDismissRequest = { showJoinDialog = false },
            containerColor = Color(0xFF1E1E1E),
            title = { Text("Введіть код кімнати", color = Color.White) },
            text = {
                OutlinedTextField(
                    value = joinCode,
                    onValueChange = { joinCode = it.uppercase().take(6) },
                    placeholder = { Text("XXXXXX", color = Color.Gray, letterSpacing = 4.sp) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Red,
                        unfocusedBorderColor = Color.Gray,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (joinCode.length == 6) {
                            showJoinDialog = false
                            onRoomJoined(joinCode)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Red),
                    enabled = joinCode.length == 6
                ) { Text("Приєднатись") }
            },
            dismissButton = {
                TextButton(onClick = { showJoinDialog = false }) {
                    Text("Скасувати", color = Color.Gray)
                }
            }
        )
    }
}

@Composable
fun FeatureChip(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = Color.White.copy(alpha = 0.05f),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = text,
            color = Color.Gray,
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(8.dp)
        )
    }
}

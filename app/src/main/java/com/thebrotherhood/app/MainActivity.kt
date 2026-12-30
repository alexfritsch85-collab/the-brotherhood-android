package com.thebrotherhood.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFF090909)
private val Panel = Color(0xFF171717)
private val Gold = Color(0xFFD4AF37)
private val Blood = Color(0xFF8F1720)
private val Muted = Color(0xFF9A9690)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { BrotherhoodApp() }
    }
}

@Composable
private fun BrotherhoodApp() {
    var message by remember { mutableStateOf("") }
    val previews = listOf(
        PreviewMessage("THE BROTHERHOOD", "Dein privater Bereich ist bereit.", "JETZT", true),
        PreviewMessage("SYSTEM", "Ende-zu-Ende-Verschlüsselung ist für die spätere Chat-Integration vorgesehen.", "INFO", false)
    )
    MaterialTheme(colorScheme = darkColorScheme(
        background = Ink, surface = Panel, primary = Gold, secondary = Blood,
        onBackground = Color(0xFFF4F0E8), onSurface = Color(0xFFF4F0E8)
    )) {
        Column(Modifier.fillMaxSize().background(Ink)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(48.dp).border(1.dp, Gold, RoundedCornerShape(12.dp))
                        .background(Panel, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) { Text("♛", color = Gold, fontSize = 27.sp) }
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text("THE", color = Muted, fontSize = 11.sp, letterSpacing = 4.sp, fontWeight = FontWeight.Bold)
                    Text("BROTHERHOOD", color = Gold, fontSize = 20.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)
                }
                Icon(Icons.Default.Lock, contentDescription = "Sicherheit geplant", tint = Gold)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Gold.copy(alpha = .35f)))
            Column(Modifier.padding(20.dp)) {
                Text("DEIN KREIS. DEINE REGELN.", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(6.dp))
                Text("Ein exklusiver Ort für deine Gespräche.", color = Muted, fontSize = 14.sp)
                Spacer(Modifier.height(22.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("NACHRICHTEN", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Default.Groups, contentDescription = null, tint = Muted, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("DEIN KREIS", color = Muted, fontSize = 10.sp, letterSpacing = 1.sp)
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(previews) { item ->
                    Row(
                        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp))
                            .border(1.dp, Color.White.copy(alpha = .07f), RoundedCornerShape(14.dp))
                            .padding(15.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(42.dp).background(Blood, CircleShape), contentAlignment = Alignment.Center) {
                            Text(if (item.system) "♛" else "🔒", color = Gold, fontSize = 20.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.name, color = Gold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(item.text, color = Muted, fontSize = 12.sp)
                        }
                        Text(item.time, color = Muted, fontSize = 9.sp)
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("VORSCHAU – NOCH KEIN LIVE-CHAT", color = Blood, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = message, onValueChange = { message = it },
                        modifier = Modifier.weight(1f), placeholder = { Text("Nachricht schreiben …", color = Muted) },
                        shape = RoundedCornerShape(14.dp), singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Gold, unfocusedBorderColor = Muted.copy(alpha = .35f),
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White
                        )
                    )
                    Spacer(Modifier.width(8.dp))
                    IconButton(onClick = { /* Live messaging will be connected after backend and E2EE setup. */ }) {
                        Icon(Icons.Default.Send, contentDescription = "Senden – Vorschau", tint = Gold)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("BROTHERHOOD • 0.1.0", color = Muted, fontSize = 10.sp)
                    Icon(Icons.Default.Settings, contentDescription = "Einstellungen", tint = Muted, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

private data class PreviewMessage(val name: String, val text: String, val time: String, val system: Boolean)

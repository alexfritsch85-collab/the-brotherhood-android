package com.thebrotherhood.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Ink = Color(0xFF090909)
private val Panel = Color(0xFF171717)
private val Gold = Color(0xFFD4AF37)
private val Blood = Color(0xFF8F1720)
private val Muted = Color(0xFF9A9690)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { BrotherhoodApp(this) }
    }
}

private data class ChatMessage(val text: String, val mine: Boolean, val time: String)

@Composable
private fun BrotherhoodApp(context: Context) {
    val authPrefs = remember { context.getSharedPreferences("brotherhood_auth", Context.MODE_PRIVATE) }
    var accessToken by remember { mutableStateOf(authPrefs.getString("access_token", null)) }
    if (accessToken.isNullOrBlank()) {
        LoginScreen(
            onSignedIn = { token ->
                authPrefs.edit().putString("access_token", token).apply()
                accessToken = token
            }
        )
        return
    }
    var inChat by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    val prefs = remember { context.getSharedPreferences("brotherhood_chat", Context.MODE_PRIVATE) }
    val messages = remember {
        mutableStateListOf<ChatMessage>().apply {
            val raw = prefs.getString("messages", "[]") ?: "[]"
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(ChatMessage(o.getString("text"), o.getBoolean("mine"), o.getString("time")))
                }
            }
        }
    }
    fun persist() {
        val arr = JSONArray()
        messages.forEach { m ->
            arr.put(JSONObject().put("text", m.text).put("mine", m.mine).put("time", m.time))
        }
        prefs.edit().putString("messages", arr.toString()).apply()
    }
    BackHandler(inChat) { inChat = false }

    MaterialTheme(colorScheme = darkColorScheme(
        background = Ink, surface = Panel, primary = Gold, secondary = Blood,
        onBackground = Color(0xFFF4F0E8), onSurface = Color(0xFFF4F0E8)
    )) {
        if (inChat) {
            CloudChatScreen(
                token = accessToken!!,
                onBack = { inChat = false }
            )
        } else {
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        item {
                            Text("DEIN VERLAUF • NUR AUF DIESEM GERÄT", color = Blood, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        }
                        items(messages) { m ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = if (m.mine) Arrangement.End else Arrangement.Start) {
                                Column(
                                    Modifier.widthIn(max = 290.dp)
                                        .background(if (m.mine) Color(0xFF332719) else Panel, RoundedCornerShape(14.dp))
                                        .border(1.dp, if (m.mine) Gold.copy(alpha = .35f) else Color.White.copy(alpha = .07f), RoundedCornerShape(14.dp))
                                        .padding(horizontal = 13.dp, vertical = 9.dp)
                                ) {
                                    Text(m.text, color = Color(0xFFF4F0E8), fontSize = 14.sp)
                                    Text(m.time, color = Muted, fontSize = 9.sp, modifier = Modifier.align(Alignment.End))
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = draft, onValueChange = { draft = it },
                        modifier = Modifier.weight(1f), placeholder = { Text("Nachricht schreiben …", color = Muted) },
                        shape = RoundedCornerShape(14.dp), maxLines = 4,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Gold, unfocusedBorderColor = Muted.copy(alpha = .35f),
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White
                        )
                    )
                    Spacer(Modifier.width(8.dp))
                    IconButton(
                        enabled = draft.isNotBlank(),
                        onClick = {
                            val clean = draft.trim()
                            if (clean.isNotEmpty()) {
                                val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
                                messages.add(ChatMessage(clean, true, time))
                                persist()
                                draft = ""
                            }
                        }
                    ) { Icon(Icons.Default.Send, contentDescription = "Nachricht lokal speichern", tint = if (draft.isBlank()) Muted else Gold) }
                }
                Text("HINWEIS: Noch keine Übertragung an ein anderes Handy.", color = Blood, fontSize = 9.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp))
            }
        } else {
            Column(Modifier.fillMaxSize().background(Ink)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MafiaCrest(Modifier.size(48.dp))
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text("THE", color = Muted, fontSize = 10.sp, letterSpacing = 4.sp, fontWeight = FontWeight.Bold)
                        Text("BROTHERHOOD", color = Gold, fontSize = 20.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                    }
                    Icon(Icons.Default.Lock, contentDescription = "Privater Bereich", tint = Gold)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Gold.copy(alpha = .4f)))
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Spacer(Modifier.height(15.dp))
                    Text("DEIN KREIS. DEINE REGELN.", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.height(5.dp))
                    Text("Ein exklusiver Ort für deine Gespräche.", color = Muted, fontSize = 14.sp)
                    Spacer(Modifier.height(12.dp))
                    Image(
                        painter = painterResource(R.drawable.brotherhood_home),
                        contentDescription = "THE BROTHERHOOD – Löwe mit goldener Krone und Brotherhood-Schriftzug",
                        modifier = Modifier.fillMaxWidth().height(270.dp).clip(RoundedCornerShape(18.dp)),
                        contentScale = ContentScale.Fit
                    )
                    Spacer(Modifier.height(13.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("NACHRICHTEN", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Spacer(Modifier.weight(1f))
                        Icon(Icons.Default.Groups, contentDescription = null, tint = Muted, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("DEIN KREIS", color = Muted, fontSize = 10.sp, letterSpacing = 1.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .background(Panel).border(1.dp, Gold.copy(alpha = .25f), RoundedCornerShape(16.dp))
                            .clickable { inChat = true }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(48.dp).background(Blood, CircleShape), contentAlignment = Alignment.Center) {
                            Text("♛", color = Gold, fontSize = 25.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("DEIN BRUDER", color = Gold, fontWeight = FontWeight.Black, fontSize = 14.sp)
                            Text(if (messages.isEmpty()) "Tippen, um den Chat zu öffnen" else messages.last().text, color = Muted, fontSize = 11.sp, maxLines = 1)
                        }
                        Text("ÖFFNEN  ›", color = Gold, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).padding(13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = Blood)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("SICHERHEIT IM AUFBAU", color = Gold, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            Text("Noch keine Ende-zu-Ende-Verschlüsselung oder Online-Übertragung.", color = Muted, fontSize = 10.sp)
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("BROTHERHOOD • 0.2.0", color = Muted, fontSize = 10.sp)
                    Icon(Icons.Default.Settings, contentDescription = "Einstellungen folgen", tint = Muted, modifier = Modifier.size(17.dp))
                }
            }
        }
    }
}


@Composable
private fun CloudChatScreen(token: String, onBack: () -> Unit) {
    var myUserId by remember { mutableStateOf<String?>(null) }
    var members by remember { mutableStateOf<List<BrotherhoodMember>>(emptyList()) }
    var selected by remember { mutableStateOf<BrotherhoodMember?>(null) }
    var conversationId by remember { mutableStateOf<String?>(null) }
    var messages by remember { mutableStateOf<List<RemoteMessage>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(token) {
        busy = true
        try {
            val result = withContext(Dispatchers.IO) {
                val me = BrotherhoodApi.currentUserId(token)
                me to BrotherhoodApi.listMembers(token)
            }
            myUserId = result.first
            members = result.second
        } catch (e: Exception) {
            error = e.message ?: "Mitglieder konnten nicht geladen werden."
        } finally {
            busy = false
        }
    }

    LaunchedEffect(conversationId, token) {
        val id = conversationId ?: return@LaunchedEffect
        while (isActive) {
            try {
                val latest = withContext(Dispatchers.IO) { BrotherhoodApi.loadMessages(token, id) }
                messages = latest
                error = null
            } catch (e: Exception) {
                error = e.message ?: "Nachrichten konnten nicht geladen werden."
            }
            delay(4000)
        }
    }

    Column(Modifier.fillMaxSize().background(Ink)) {
        Row(
            Modifier.fillMaxWidth().background(Panel).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { if (conversationId != null) { conversationId = null; selected = null; messages = emptyList() } else onBack() }) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Zurück", tint = Gold)
            }
            MafiaCrest(Modifier.size(40.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(selected?.email ?: "DEIN KREIS", color = Gold, fontWeight = FontWeight.Black, fontSize = 14.sp)
                Text(if (conversationId == null) "PRIVATER MITGLIEDERCHAT" else "VERSCHLÜSSELT? NEIN • TLS-VERBINDUNG", color = Muted, fontSize = 8.sp, letterSpacing = .5.sp)
            }
            Icon(Icons.Default.Lock, contentDescription = "TLS-geschützte Verbindung", tint = Gold)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Gold.copy(alpha = .4f)))
        if (conversationId == null) {
            Column(Modifier.fillMaxSize().padding(18.dp)) {
                Text("MITGLIED AUSWÄHLEN", color = Gold, fontSize = 18.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(6.dp))
                Text("Wähle einen bestätigten Brotherhood-Account für einen privaten Einzelchat.", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(14.dp))
                if (busy) {
                    CircularProgressIndicator(color = Gold, modifier = Modifier.size(26.dp))
                } else if (members.isEmpty() && error == null) {
                    Text("Noch keine weiteren bestätigten Mitglieder gefunden.", color = Muted, fontSize = 13.sp)
                }
                members.forEach { member ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 5.dp)
                            .clip(RoundedCornerShape(14.dp)).background(Panel)
                            .border(1.dp, Gold.copy(alpha = .22f), RoundedCornerShape(14.dp))
                            .clickable {
                                selected = member
                                busy = true
                                error = null
                                scope.launch {
                                    try {
                                        conversationId = withContext(Dispatchers.IO) {
                                            BrotherhoodApi.getOrCreateConversation(token, member.id)
                                        }
                                    } catch (e: Exception) {
                                        error = e.message ?: "Chat konnte nicht geöffnet werden."
                                    } finally {
                                        busy = false
                                    }
                                }
                            }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(42.dp).background(Blood, CircleShape), contentAlignment = Alignment.Center) {
                            Text("♛", color = Gold, fontSize = 22.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(member.email, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Spacer(Modifier.weight(1f))
                        Text("ÖFFNEN ›", color = Gold, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                if (messages.isEmpty()) {
                    item { Text("DER KREIS IST KLEIN. Schreib die erste Nachricht.", color = Muted, fontSize = 12.sp) }
                }
                items(messages) { message ->
                    val mine = message.senderId == myUserId
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                        Column(
                            Modifier.widthIn(max = 300.dp)
                                .background(if (mine) Color(0xFF332719) else Panel, RoundedCornerShape(14.dp))
                                .border(1.dp, if (mine) Gold.copy(alpha = .35f) else Color.White.copy(alpha = .07f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 13.dp, vertical = 9.dp)
                        ) {
                            Text(message.body, color = Color(0xFFF4F0E8), fontSize = 14.sp)
                            Text(message.createdAt.replace("T", " ").take(16), color = Muted, fontSize = 9.sp, modifier = Modifier.align(Alignment.End))
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = draft, onValueChange = { draft = it },
                    modifier = Modifier.weight(1f), placeholder = { Text("Nachricht schreiben …", color = Muted) },
                    shape = RoundedCornerShape(14.dp), maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Gold, unfocusedBorderColor = Muted.copy(alpha = .35f),
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White
                    )
                )
                Spacer(Modifier.width(8.dp))
                IconButton(enabled = draft.isNotBlank() && !busy, onClick = {
                    val clean = draft.trim()
                    if (clean.isNotEmpty()) {
                        busy = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { BrotherhoodApi.sendMessage(token, conversationId!!, clean) }
                                draft = ""
                                messages = withContext(Dispatchers.IO) { BrotherhoodApi.loadMessages(token, conversationId!!) }
                                error = null
                            } catch (e: Exception) {
                                error = e.message ?: "Nachricht konnte nicht gesendet werden."
                            } finally {
                                busy = false
                            }
                        }
                    }
                }) {
                    Icon(Icons.Default.Send, contentDescription = "Nachricht senden", tint = if (draft.isBlank()) Muted else Gold)
                }
            }
        }
        error?.let { Text(it, color = Blood, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)) }
        Text(
            "VERBINDUNG ÜBER TLS • KEINE ENDE-ZU-ENDE-VERSCHLÜSSELUNG",
            color = Blood, fontSize = 8.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp)
        )
    }
}

@Composable
private fun MafiaCrest(modifier: Modifier = Modifier) {
    Box(modifier.border(1.5.dp, Gold, RoundedCornerShape(13.dp)).background(Panel, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
        Text("♛", color = Gold, fontSize = 29.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MafiaArtwork(modifier: Modifier = Modifier) {
    Canvas(modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xFF11100F))) {
        val w = size.width
        val h = size.height
        drawRect(Color(0xFF211A14), topLeft = Offset(0f, h * .72f), size = Size(w, h * .28f))
        // Art-deco gold frame and subtle red halo
        drawCircle(Blood.copy(alpha = .18f), radius = h * .46f, center = Offset(w * .5f, h * .52f))
        drawCircle(Gold.copy(alpha = .65f), radius = h * .40f, center = Offset(w * .5f, h * .5f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
        drawCircle(Color(0xFF0B0B0B), radius = h * .37f, center = Offset(w * .5f, h * .5f))
        // Three stylized suited silhouettes
        val centers = listOf(w * .31f, w * .5f, w * .69f)
        centers.forEachIndexed { index, x ->
            val headR = if (index == 1) h * .105f else h * .085f
            val headY = h * (if (index == 1) .34f else .39f)
            drawCircle(Color(0xFF050505), headR, Offset(x, headY))
            val p = Path().apply {
                moveTo(x - h * .19f, h * .82f)
                quadraticTo(x - h * .17f, h * .52f, x, headY + headR)
                quadraticTo(x + h * .17f, h * .52f, x + h * .19f, h * .82f)
                close()
            }
            drawPath(p, if (index == 1) Color(0xFF29221A) else Color(0xFF181818))
            val tie = Path().apply {
                moveTo(x - h * .035f, h * .54f); lineTo(x + h * .035f, h * .54f)
                lineTo(x, h * .75f); close()
            }
            drawPath(tie, Blood)
        }
        // Crown above the central figure
        val crown = Path().apply {
            moveTo(w * .43f, h * .18f); lineTo(w * .45f, h * .08f)
            lineTo(w * .5f, h * .15f); lineTo(w * .55f, h * .08f)
            lineTo(w * .57f, h * .18f); close()
        }
        drawPath(crown, Gold)
        drawRect(Gold, Offset(w * .43f, h * .19f), Size(w * .14f, h * .025f))
        drawRect(Gold.copy(alpha = .5f), Offset(w * .08f, h * .91f), Size(w * .84f, 1.dp.toPx()))
    }
}


@Composable
private fun LoginScreen(onSignedIn: (String) -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Melde dich mit deinem Brotherhood-Konto an.") }
    val executor = remember { java.util.concurrent.Executors.newSingleThreadExecutor() }

    Column(
        Modifier.fillMaxSize().background(Ink).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        MafiaCrest(Modifier.size(76.dp))
        Spacer(Modifier.height(18.dp))
        Text("THE BROTHERHOOD", color = Gold, fontWeight = FontWeight.Black, fontSize = 23.sp)
        Text("MITGLIEDERZUGANG", color = Muted, fontSize = 11.sp, letterSpacing = 2.sp)
        Spacer(Modifier.height(28.dp))
        OutlinedTextField(
            value = email, onValueChange = { email = it },
            label = { Text("E-Mail") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Gold, unfocusedBorderColor = Muted,
                focusedTextColor = Color.White, unfocusedTextColor = Color.White
            )
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = password, onValueChange = { password = it },
            label = { Text("Passwort") }, singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Gold, unfocusedBorderColor = Muted,
                focusedTextColor = Color.White, unfocusedTextColor = Color.White
            )
        )
        Spacer(Modifier.height(18.dp))
        Button(
            enabled = !busy && email.isNotBlank() && password.isNotBlank(),
            onClick = {
                busy = true
                message = "Anmeldung wird geprüft …"
                executor.execute {
                    var resultToken: String? = null
                    var errorText = "Anmeldung fehlgeschlagen."
                    try {
                        val url = java.net.URL("${BuildConfig.SUPABASE_URL}/auth/v1/token?grant_type=password")
                        val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
                            requestMethod = "POST"
                            connectTimeout = 15000
                            readTimeout = 15000
                            doOutput = true
                            setRequestProperty("Content-Type", "application/json")
                            setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                        }
                        val payload = JSONObject().put("email", email.trim()).put("password", password).toString()
                        conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                        val status = conn.responseCode
                        val stream = if (status in 200..299) conn.inputStream else conn.errorStream
                        val response = stream.bufferedReader().use { it.readText() }
                        if (status in 200..299) {
                            resultToken = JSONObject(response).optString("access_token").takeIf { it.isNotBlank() }
                            if (resultToken == null) errorText = "Keine Sitzung vom Server erhalten."
                        } else {
                            errorText = when (status) {
                                400, 401 -> "E-Mail oder Passwort ist falsch. Prüfe auch die E-Mail-Bestätigung."
                                else -> "Supabase-Fehler ($status): Anmeldung nicht möglich."
                            }
                        }
                        conn.disconnect()
                    } catch (_: Exception) {
                        errorText = "Verbindung fehlgeschlagen. Bitte Internet und Projekt-URL prüfen."
                    }
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        busy = false
                        if (resultToken != null) onSignedIn(resultToken!!)
                        else message = errorText
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Blood, contentColor = Color.White)
        ) {
            Text(if (busy) "BITTE WARTEN …" else "ANMELDEN", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(14.dp))
        Text(message, color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(22.dp))
        Text("Zugang nur für eingeladene Mitglieder.", color = Gold, fontSize = 11.sp)
    }
}

package com.thebrotherhood.app

import android.content.Context
import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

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
    var userId by remember { mutableStateOf(authPrefs.getString("user_id", null)) }

    if (accessToken.isNullOrBlank() || userId.isNullOrBlank()) {
        LoginScreen(
            onSignedIn = { session ->
                authPrefs.edit()
                    .putString("access_token", session.accessToken)
                    .putString("user_id", session.userId)
                    .apply()
                accessToken = session.accessToken
                userId = session.userId
            }
        )
    } else {
        OnlineBrotherhoodScreen(
            context = context,
            token = accessToken!!,
            userId = userId!!,
            onSignOut = {
                authPrefs.edit().clear().apply()
                accessToken = null
                userId = null
            }
        )
    }
}

@Composable
private fun OnlineBrotherhoodScreen(
    context: Context,
    token: String,
    userId: String,
    onSignOut: () -> Unit
) {
    var accessStatus by remember { mutableStateOf<String?>(null) }
    var inviteInput by remember { mutableStateOf("") }
    var inviteCode by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var inChat by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val messages = remember { mutableStateListOf<OnlineBrotherhoodApi.Message>() }
    val executor = remember { java.util.concurrent.Executors.newSingleThreadScheduledExecutor() }
    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    var isRecording by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recordingFile by remember { mutableStateOf<java.io.File?>(null) }

    fun startVoiceRecording() {
        val file = java.io.File(context.cacheDir, "brotherhood_voice_${System.currentTimeMillis()}.m4a")
        try {
            val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mediaRecorder.setOutputFile(file.absolutePath)
            mediaRecorder.prepare()
            mediaRecorder.start()
            recorder = mediaRecorder
            recordingFile = file
            isRecording = true
            error = ""
        } catch (e: Exception) {
            recorder?.release()
            recorder = null
            isRecording = false
            error = e.message ?: "Sprachaufnahme konnte nicht gestartet werden."
        }
    }

    fun stopVoiceRecording() {
        val activeRecorder = recorder
        val file = recordingFile
        try {
            activeRecorder?.stop()
        } catch (_: Exception) {
            error = "Die Aufnahme war zu kurz. Bitte mindestens eine Sekunde aufnehmen."
        } finally {
            activeRecorder?.release()
            recorder = null
            recordingFile = null
            isRecording = false
        }
        if (file != null && file.exists() && file.length() > 0) {
            busy = true
            executor.execute {
                try {
                    OnlineBrotherhoodApi.uploadAttachment(
                        context, token, android.net.Uri.fromFile(file)
                    )
                    val result = OnlineBrotherhoodApi.loadMessages(token)
                    mainHandler.post { messages.clear(); messages.addAll(result); busy = false }
                } catch (e: Exception) {
                    mainHandler.post { error = e.message ?: "Sprachnachricht konnte nicht gesendet werden."; busy = false }
                } finally {
                    file.delete()
                }
            }
        }
    }

    val voicePermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startVoiceRecording()
        else error = "Mikrofonberechtigung wurde nicht erteilt."
    }
    val attachmentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            error = ""
            executor.execute {
                try {
                    OnlineBrotherhoodApi.uploadAttachment(context, token, uri)
                    val result = OnlineBrotherhoodApi.loadMessages(token)
                    mainHandler.post {
                        messages.clear()
                        messages.addAll(result)
                        busy = false
                    }
                } catch (e: Exception) {
                    mainHandler.post {
                        error = e.message ?: "Datei konnte nicht gesendet werden."
                        busy = false
                    }
                }
            }
        }
    }

    fun loadMessages() {
        executor.execute {
            try {
                val result = OnlineBrotherhoodApi.loadMessages(token)
                mainHandler.post {
                    messages.clear()
                    messages.addAll(result)
                    error = ""
                }
            } catch (e: Exception) {
                mainHandler.post { error = e.message ?: "Nachrichten konnten nicht geladen werden." }
            }
        }
    }

    LaunchedEffect(token) {
        executor.execute {
            try {
                val status = OnlineBrotherhoodApi.profileStatus(token)
                mainHandler.post {
                    accessStatus = status
                    if (status == "active") loadMessages()
                }
            } catch (e: Exception) {
                mainHandler.post { error = e.message ?: "Verbindung zu Supabase fehlgeschlagen." }
            }
        }
    }
    DisposableEffect(inChat, accessStatus) {
        val poll = if (inChat && accessStatus == "active") {
            executor.scheduleAtFixedRate({
                try {
                    val result = OnlineBrotherhoodApi.loadMessages(token)
                    mainHandler.post {
                        messages.clear()
                        messages.addAll(result)
                    }
                } catch (e: Exception) {
                    mainHandler.post { error = e.message ?: "Chat-Synchronisierung fehlgeschlagen." }
                }
            }, 4, 4, java.util.concurrent.TimeUnit.SECONDS)
        } else null
        onDispose { poll?.cancel(false) }
    }
    DisposableEffect(Unit) {
        onDispose { executor.shutdown() }
    }
    BackHandler(inChat) { inChat = false }

    MaterialTheme(colorScheme = darkColorScheme(
        background = Ink, surface = Panel, primary = Gold, secondary = Blood,
        onBackground = Color(0xFFF4F0E8), onSurface = Color(0xFFF4F0E8)
    )) {
        Column(Modifier.fillMaxSize().background(Ink)) {
            Row(
                Modifier.fillMaxWidth().background(Panel).padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MafiaCrest(Modifier.size(44.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("THE BROTHERHOOD", color = Gold, fontWeight = FontWeight.Black, fontSize = 16.sp)
                    Text(
                        when (accessStatus) {
                            "active" -> "ONLINE • MITGLIEDERBEREICH"
                            "pending" -> "EINLADUNG ERFORDERLICH"
                            else -> "VERBINDUNG WIRD HERGESTELLT"
                        },
                        color = Muted, fontSize = 9.sp, letterSpacing = 1.sp
                    )
                }
                TextButton(onClick = onSignOut) { Text("ABMELDEN", color = Gold, fontSize = 10.sp) }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Gold.copy(alpha = .4f)))

            when (accessStatus) {
                null -> {
                    Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = Gold)
                        Spacer(Modifier.height(16.dp))
                        Text("BROTHERHOOD VERBINDUNG …", color = Gold, fontWeight = FontWeight.Bold)
                        if (error.isNotBlank()) {
                            Spacer(Modifier.height(12.dp))
                            Text(error, color = Blood, fontSize = 12.sp)
                            TextButton(onClick = { error = ""; accessStatus = null }) {
                                Text("ERNEUT VERSUCHEN", color = Gold)
                            }
                        }
                    }
                }
                "pending" -> {
                    Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        MafiaArtwork(Modifier.fillMaxWidth().height(170.dp))
                        Spacer(Modifier.height(24.dp))
                        Text("DU BIST FAST DRIN.", color = Gold, fontSize = 21.sp, fontWeight = FontWeight.Black)
                        Spacer(Modifier.height(8.dp))
                        Text("Gib den Einladungscode eines Bruders ein, um dem Kreis beizutreten.", color = Muted, fontSize = 13.sp)
                        Spacer(Modifier.height(20.dp))
                        OutlinedTextField(
                            value = inviteInput, onValueChange = { inviteInput = it },
                            modifier = Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("Einladungscode") },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Gold, unfocusedBorderColor = Muted,
                                focusedTextColor = Color.White, unfocusedTextColor = Color.White
                            )
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            enabled = !busy && inviteInput.isNotBlank(),
                            onClick = {
                                busy = true
                                error = ""
                                executor.execute {
                                    try {
                                        OnlineBrotherhoodApi.acceptInvite(token, inviteInput)
                                        val status = OnlineBrotherhoodApi.profileStatus(token)
                                        mainHandler.post { accessStatus = status; busy = false; if (status == "active") loadMessages() }
                                    } catch (e: Exception) {
                                        mainHandler.post { error = e.message ?: "Einladung konnte nicht angenommen werden."; busy = false }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Blood, contentColor = Color.White)
                        ) { Text(if (busy) "WIRD GEPRÜFT …" else "DEM KREIS BEITRETEN") }
                        if (error.isNotBlank()) {
                            Spacer(Modifier.height(12.dp))
                            Text(error, color = Blood, fontSize = 12.sp)
                        }
                    }
                }
                "active" -> {
                    if (inChat) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = { inChat = false }) { Text("‹ ZURÜCK", color = Gold) }
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { loadMessages() }) { Text("AKTUALISIEREN", color = Gold) }
                        }
                        LazyColumn(
                            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            items(messages, key = { it.id }) { message ->
                                val mine = message.senderId == userId
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                                    Column(
                                        Modifier.widthIn(max = 300.dp)
                                            .background(if (mine) Color(0xFF332719) else Panel, RoundedCornerShape(14.dp))
                                            .border(1.dp, if (mine) Gold.copy(alpha = .4f) else Color.White.copy(alpha = .08f), RoundedCornerShape(14.dp))
                                            .padding(horizontal = 13.dp, vertical = 9.dp)
                                    ) {
                                        if (message.attachmentPath != null) {
                                            TextButton(onClick = {
                                                executor.execute {
                                                    try {
                                                        val url = OnlineBrotherhoodApi.signedAttachmentUrl(token, message.attachmentPath)
                                                        mainHandler.post {
                                                            context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                                                        }
                                                    } catch (e: Exception) {
                                                        mainHandler.post { error = e.message ?: "Datei konnte nicht geöffnet werden." }
                                                    }
                                                }
                                            }) {
                                                Text("ANHANG: ${message.attachmentName ?: "Datei"}", color = Gold, fontSize = 13.sp)
                                            }
                                        } else {
                                            Text(message.body ?: "Mediennachricht", color = Color(0xFFF4F0E8), fontSize = 14.sp)
                                        }
                                        Text(message.createdAt.take(16).replace("T", " "), color = Muted, fontSize = 9.sp, modifier = Modifier.align(Alignment.End))
                                    }
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                enabled = !busy,
                                onClick = { attachmentPicker.launch(arrayOf("*/*")) }
                            ) { Text("+", color = Gold, fontSize = 24.sp) }
                            TextButton(
                                enabled = !busy,
                                onClick = {
                                    if (isRecording) {
                                        stopVoiceRecording()
                                    } else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                        startVoiceRecording()
                                    } else {
                                        voicePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            ) { Text(if (isRecording) "STOP" else "🎙", color = if (isRecording) Blood else Gold, fontSize = 14.sp) }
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
                                val textToSend = draft.trim()
                                busy = true
                                executor.execute {
                                    try {
                                        OnlineBrotherhoodApi.sendText(token, textToSend)
                                        val result = OnlineBrotherhoodApi.loadMessages(token)
                                        mainHandler.post { messages.clear(); messages.addAll(result); draft = ""; busy = false; error = "" }
                                    } catch (e: Exception) {
                                        mainHandler.post { error = e.message ?: "Nachricht konnte nicht gesendet werden."; busy = false }
                                    }
                                }
                            }) { Icon(Icons.Default.Send, contentDescription = "Senden", tint = if (draft.isBlank()) Muted else Gold) }
                        }
                        if (error.isNotBlank()) Text(error, color = Blood, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
                    } else {
                        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                            Spacer(Modifier.height(22.dp))
                            Text("DEIN KREIS. DEINE REGELN.", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                            Spacer(Modifier.height(8.dp))
                            Text("Du bist online mit dem Brotherhood-Server verbunden.", color = Muted, fontSize = 13.sp)
                            Spacer(Modifier.height(16.dp))
                            MafiaArtwork(Modifier.fillMaxWidth().height(170.dp))
                            Spacer(Modifier.height(20.dp))
                            Text("DEIN GEMEINSAMER CHAT", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            Spacer(Modifier.height(10.dp))
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                    .background(Panel).border(1.dp, Gold.copy(alpha = .3f), RoundedCornerShape(16.dp))
                                    .clickable { inChat = true; loadMessages() }.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("♛", color = Gold, fontSize = 28.sp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("BROTHERHOOD CHAT", color = Gold, fontWeight = FontWeight.Black)
                                    Text("Gemeinsame Nachrichten öffnen", color = Muted, fontSize = 11.sp)
                                }
                                Text("ÖFFNEN ›", color = Gold, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.height(18.dp))
                            Text("BRÜDER EINLADEN", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            Spacer(Modifier.height(8.dp))
                            Button(
                                enabled = !busy,
                                onClick = {
                                    busy = true
                                    error = ""
                                    executor.execute {
                                        try {
                                            val code = OnlineBrotherhoodApi.createInvite(token)
                                            mainHandler.post { inviteCode = code; busy = false }
                                        } catch (e: Exception) {
                                            mainHandler.post { error = e.message ?: "Einladung konnte nicht erstellt werden."; busy = false }
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = Blood, contentColor = Color.White)
                            ) { Text(if (busy) "BITTE WARTEN …" else "EINLADUNGSCODE ERSTELLEN") }
                            inviteCode?.let { code ->
                                Spacer(Modifier.height(10.dp))
                                Text("Dein Code (7 Tage gültig, einmal nutzbar):", color = Muted, fontSize = 11.sp)
                                Text(code, color = Gold, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                OutlinedButton(onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Brotherhood Einladung", code))
                                    val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(android.content.Intent.EXTRA_TEXT, "Du bist zu THE BROTHERHOOD eingeladen. Installiere die App und gib diesen Einladungscode ein: $code")
                                    }
                                    context.startActivity(android.content.Intent.createChooser(share, "Einladung teilen"))
                                }, modifier = Modifier.fillMaxWidth()) { Text("CODE TEILEN", color = Gold) }
                            }
                            if (error.isNotBlank()) {
                                Spacer(Modifier.height(10.dp))
                                Text(error, color = Blood, fontSize = 12.sp)
                            }
                            Spacer(Modifier.weight(1f))
                            Text("BROTHERHOOD • ONLINE", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(bottom = 14.dp))
                        }
                    }
                }
                else -> {
                    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
                        Text("ZUGANG GESPERRT", color = Blood, fontWeight = FontWeight.Black, fontSize = 20.sp)
                        Text("Dein Mitgliedsstatus lautet: $accessStatus", color = Muted)
                    }
                }
            }
        }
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
private fun LoginScreen(onSignedIn: (OnlineBrotherhoodApi.Session) -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var registering by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Melde dich an oder erstelle ein neues Konto.") }
    val executor = remember { java.util.concurrent.Executors.newSingleThreadExecutor() }

    Column(
        Modifier.fillMaxSize().background(Ink).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        MafiaCrest(Modifier.size(76.dp))
        Spacer(Modifier.height(18.dp))
        Text("THE BROTHERHOOD", color = Gold, fontWeight = FontWeight.Black, fontSize = 23.sp)
        Text(if (registering) "NEUES MITGLIED" else "MITGLIEDERZUGANG", color = Muted, fontSize = 11.sp, letterSpacing = 2.sp)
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
            label = { Text("Passwort (mindestens 6 Zeichen)") }, singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Gold, unfocusedBorderColor = Muted,
                focusedTextColor = Color.White, unfocusedTextColor = Color.White
            )
        )
        Spacer(Modifier.height(18.dp))
        Button(
            enabled = !busy && email.contains("@") && password.length >= 6,
            onClick = {
                busy = true
                message = if (registering) "Konto wird erstellt …" else "Anmeldung wird geprüft …"
                executor.execute {
                    var session: OnlineBrotherhoodApi.Session? = null
                    var resultMessage = ""
                    try {
                        if (registering) {
                            val response = OnlineBrotherhoodApi.signUp(email, password)
                            val token = response.optString("access_token")
                            val id = response.optJSONObject("user")?.optString("id").orEmpty()
                            if (token.isNotBlank() && id.isNotBlank()) {
                                session = OnlineBrotherhoodApi.Session(token, id)
                            } else {
                                resultMessage = "Konto erstellt. Bitte bestätige zuerst deine E-Mail und melde dich danach an."
                            }
                        } else {
                            session = OnlineBrotherhoodApi.signIn(email, password)
                        }
                    } catch (e: Exception) {
                        resultMessage = e.message ?: "Anmeldung fehlgeschlagen."
                    }
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        busy = false
                        if (session != null) onSignedIn(session!!)
                        else message = resultMessage
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Blood, contentColor = Color.White)
        ) {
            Text(
                when {
                    busy -> "BITTE WARTEN …"
                    registering -> "KONTO ERSTELLEN"
                    else -> "ANMELDEN"
                },
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(10.dp))
        TextButton(onClick = {
            registering = !registering
            message = if (registering) "Erstelle dein Brotherhood-Konto. Danach brauchst du einen Einladungscode." else "Melde dich mit deinem bestehenden Konto an."
        }) {
            Text(if (registering) "ICH HABE SCHON EIN KONTO" else "NEUES KONTO ERSTELLEN", color = Gold, fontSize = 11.sp)
        }
        Spacer(Modifier.height(10.dp))
        Text(message, color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(18.dp))
        Text("Neue Konten benötigen einen Einladungscode.", color = Gold, fontSize = 11.sp)
    }
}

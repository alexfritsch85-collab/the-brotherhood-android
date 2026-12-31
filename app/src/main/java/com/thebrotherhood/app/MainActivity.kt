package com.thebrotherhood.app

import android.content.Context
import android.content.Intent
import android.media.MediaRecorder
import android.media.MediaPlayer
import android.graphics.BitmapFactory
import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import android.os.Bundle
import android.os.Build
import com.google.firebase.messaging.FirebaseMessaging
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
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
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 4101)
        }
    }
}

private data class ChatMessage(val text: String, val mine: Boolean, val time: String)

@Composable
private fun BrotherhoodApp(context: Context) {
    val authPrefs = remember { context.getSharedPreferences("brotherhood_auth", Context.MODE_PRIVATE) }
    var accessToken by remember { mutableStateOf(authPrefs.getString("access_token", null)) }
    var inChat by remember { mutableStateOf(false) }
    var showInvite by remember { mutableStateOf(false) }
    var showProfile by remember { mutableStateOf(false) }

    LaunchedEffect(accessToken) {
        val token = accessToken
        if (!token.isNullOrBlank()) {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { fcmToken ->
                kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                    runCatching { BrotherhoodApi.registerPushToken(token, fcmToken) }
                }
            }
        }
    }

    if (accessToken.isNullOrBlank()) {
        LoginScreen(
            context = context,
            onSignedIn = { token ->
                authPrefs.edit().putString("access_token", token).apply()
                accessToken = token
            }
        )
        return
    }

    BackHandler(inChat || showInvite || showProfile) { if (showProfile) showProfile = false else if (showInvite) showInvite = false else inChat = false }

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Ink,
            surface = Panel,
            primary = Gold,
            secondary = Blood,
            onBackground = Color(0xFFF4F0E8),
            onSurface = Color(0xFFF4F0E8)
        )
    ) {
        if (showProfile) {
            ProfileScreen(token = accessToken!!, onBack = { showProfile = false })
        } else if (showInvite) {
            InviteScreen(token = accessToken!!, onBack = { showInvite = false })
        } else if (inChat) {
            CloudChatScreen(
                token = accessToken!!,
                onBack = { inChat = false }
            )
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
                Column(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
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
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF211B10))
                            .border(1.dp, Gold.copy(alpha = .55f), RoundedCornerShape(16.dp))
                            .clickable { showInvite = true }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("✉", color = Gold, fontSize = 25.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("BRUDER EINLADEN", color = Gold, fontWeight = FontWeight.Black, fontSize = 14.sp)
                            Text("Einmaligen Zugangscode erstellen", color = Muted, fontSize = 11.sp)
                        }
                        Text("CODE ERSTELLEN ›", color = Gold, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Panel)
                            .border(1.dp, Gold.copy(alpha = .25f), RoundedCornerShape(16.dp))
                            .clickable { inChat = true }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(48.dp).background(Blood, CircleShape), contentAlignment = Alignment.Center) {
                            Text("♛", color = Gold, fontSize = 25.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("DEIN BRUDER", color = Gold, fontWeight = FontWeight.Black, fontSize = 14.sp)
                            Text("Tippen, um den Chat zu öffnen", color = Muted, fontSize = 11.sp, maxLines = 1)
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
                            Text("ENDE-ZU-ENDE-SCHUTZ FÜR NEUE TEXTE", color = Gold, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            Text("Neue Texte, Bilder und Sprachnachrichten werden vor dem Upload auf dem Gerät verschlüsselt. Der sichere Empfang wird noch getestet.", color = Muted, fontSize = 10.sp)
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("BROTHERHOOD • 0.2.0", color = Muted, fontSize = 10.sp)
                    Row(Modifier.clickable { showProfile = true }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Settings, contentDescription = "Profil öffnen", tint = Gold, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("PROFIL", color = Gold, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun CloudChatScreen(token: String, onBack: () -> Unit) {
    val context = LocalContext.current
    var myPublicKey by remember { mutableStateOf<String?>(null) }
    var peerPublicKey by remember { mutableStateOf<String?>(null) }
    var myUserId by remember { mutableStateOf<String?>(null) }
    var members by remember { mutableStateOf<List<BrotherhoodMember>>(emptyList()) }
    var selected by remember { mutableStateOf<BrotherhoodMember?>(null) }
    var conversationId by remember { mutableStateOf<String?>(null) }
    var messages by remember { mutableStateOf<List<RemoteMessage>>(emptyList()) }
    var mediaItems by remember { mutableStateOf<List<RemoteMedia>>(emptyList()) }
    var decryptedImages by remember { mutableStateOf<Map<String, androidx.compose.ui.graphics.ImageBitmap>>(emptyMap()) }
    var playingMediaId by remember { mutableStateOf<String?>(null) }
    var audioPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var draft by remember { mutableStateOf("") }
    var showEmojiPicker by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var voiceRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var voiceFile by remember { mutableStateOf<java.io.File?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    fun beginVoiceRecording() {
        try {
            val file = java.io.File(context.cacheDir, "voice-${System.currentTimeMillis()}.m4a")
            val recorder = MediaRecorder()
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioEncodingBitRate(96000)
            recorder.setAudioSamplingRate(44100)
            recorder.setOutputFile(file.absolutePath)
            recorder.prepare()
            recorder.start()
            voiceRecorder = recorder
            voiceFile = file
            isRecording = true
            error = null
        } catch (e: Exception) {
            voiceRecorder?.release()
            voiceRecorder = null
            isRecording = false
            error = e.message ?: "Sprachaufnahme konnte nicht gestartet werden."
        }
    }
    val microphonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) beginVoiceRecording() else error = "Mikrofonberechtigung wurde nicht erteilt."
    }
    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && conversationId != null) {
            busy = true
            scope.launch {
                try {
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: throw IllegalStateException("Datei konnte nicht gelesen werden.")
                    }
                    val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                    val isImage = mime.startsWith("image/")
                    if (!isImage && !mime.startsWith("audio/")) throw IllegalArgumentException("Nur Bilder und Audiodateien sind erlaubt.")
                    withContext(Dispatchers.IO) {
                        BrotherhoodMediaApi.upload(token, conversationId!!, myUserId!!, selected!!.id,
                            bytes, if (isImage) "image" else "audio", mime,
                            "brotherhood-${if (isImage) "bild" else "audio"}.bin",
                            myPublicKey!!, peerPublicKey!!)
                    }
                    mediaItems = withContext(Dispatchers.IO) { BrotherhoodMediaApi.list(token, conversationId!!) }
                    Toast.makeText(context, "Verschlüsselt hochgeladen 🔒", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    error = e.message ?: "Medien konnten nicht verschlüsselt gesendet werden."
                } finally { busy = false }
            }
        }
    }

    LaunchedEffect(token) {
        busy = true
        try {
            val result = withContext(Dispatchers.IO) {
                val publicKey = BrotherhoodCrypto.publicKeyBase64(context)
                BrotherhoodApi.registerDeviceKey(token, publicKey)
                val me = BrotherhoodApi.currentUserId(token)
                Triple(me, BrotherhoodApi.listMembers(token), publicKey)
            }
            myUserId = result.first
            members = result.second
            myPublicKey = result.third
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
                val latest = withContext(Dispatchers.IO) { BrotherhoodApi.loadMessages(token, id, myUserId ?: throw IllegalStateException("Benutzer-ID fehlt.")) }
                val latestMedia = withContext(Dispatchers.IO) { BrotherhoodMediaApi.list(token, id) }
                messages = latest
                mediaItems = latestMedia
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
            IconButton(onClick = { if (conversationId != null) { conversationId = null; selected = null; peerPublicKey = null; messages = emptyList(); mediaItems = emptyList() } else onBack() }) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Zurück", tint = Gold)
            }
            MafiaCrest(Modifier.size(40.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(selected?.email ?: "DEIN KREIS", color = Gold, fontWeight = FontWeight.Black, fontSize = 14.sp)
                Text(if (conversationId == null) "PRIVATER MITGLIEDERCHAT" else "TEXTE & MEDIEN VERSCHLÜSSELT • AES-256-GCM", color = Muted, fontSize = 8.sp, letterSpacing = .5.sp)
                if (conversationId != null && peerPublicKey != null) {
                    Text("Fingerprint prüfen: ${BrotherhoodCrypto.fingerprint(peerPublicKey!!)}", color = Gold, fontSize = 7.sp)
                }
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
                                        val result = withContext(Dispatchers.IO) {
                                            val peerKey = BrotherhoodApi.getDevicePublicKey(token, member.id)
                                            val chatId = BrotherhoodApi.getOrCreateConversation(token, member.id)
                                            peerKey to chatId
                                        }
                                        peerPublicKey = result.first
                                        conversationId = result.second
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
                items(mediaItems) { media ->
                    val mine = media.senderId == myUserId
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                        Text(
                            if (media.kind == "image") "🔒  Bild • ${media.name}" else "🔒  Sprachnachricht • ${media.name}",
                            color = Gold, fontSize = 12.sp,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Panel)
                                .clickable {
                                    busy = true
                                    scope.launch {
                                        try {
                                            val bytes = withContext(Dispatchers.IO) {
                                                BrotherhoodMediaApi.downloadAndDecrypt(token, media, myUserId!!)
                                            }
                                            val ext = if (media.kind == "image") "jpg" else "m4a"
                                            val file = java.io.File(context.cacheDir, "brotherhood-${media.id}.$ext")
                                            withContext(Dispatchers.IO) { file.writeBytes(bytes) }
                                            if (media.kind == "image") {
                                                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                                    ?: throw IllegalStateException("Bildformat konnte nicht geöffnet werden.")
                                                decryptedImages = decryptedImages + (media.id to bitmap.asImageBitmap())
                                                Toast.makeText(context, "Bild sicher entschlüsselt 🔒", Toast.LENGTH_SHORT).show()
                                            } else {
                                                audioPlayer?.release()
                                                val player = MediaPlayer().apply {
                                                    setDataSource(file.absolutePath)
                                                    prepare()
                                                    setOnCompletionListener {
                                                        playingMediaId = null
                                                        it.release()
                                                        audioPlayer = null
                                                    }
                                                }
                                                audioPlayer = player
                                                playingMediaId = media.id
                                                player.start()
                                                Toast.makeText(context, "Sprachnachricht wird abgespielt 🔊", Toast.LENGTH_SHORT).show()
                                            }
                                        } catch (e: Exception) {
                                            error = e.message ?: "Entschlüsselung fehlgeschlagen."
                                        } finally { busy = false }
                                    }
                                }.padding(12.dp)
                        )
                        decryptedImages[media.id]?.let { bitmap ->
                            Image(
                                bitmap = bitmap,
                                contentDescription = "Entschlüsseltes Bild",
                                modifier = Modifier.padding(top = 6.dp).widthIn(max = 280.dp).heightIn(max = 260.dp)
                                    .clip(RoundedCornerShape(12.dp)),
                                contentScale = ContentScale.Fit
                            )
                        }
                        if (media.kind == "audio" && playingMediaId == media.id) {
                            Text("▶ Wird abgespielt …", color = Gold, fontSize = 10.sp, modifier = Modifier.padding(start = 12.dp, top = 3.dp))
                        }
                    }
                }
            }
            Column(Modifier.fillMaxWidth()) {
                if (showEmojiPicker) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(
                            "😈", "🥷", "🕶️", "🐍", "🦂", "🦁", "🐺", "🦅",
                            "👑", "💎", "💰", "🖤", "🤫", "🫡", "🥀", "♠️",
                            "🕴️", "🕴️🖤💎", "♛🦂🖤"
                        ).forEach { emoji ->
                            Text(
                                emoji,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                    .clickable { draft += emoji }
                                    .padding(horizontal = 4.dp, vertical = 7.dp),
                                fontSize = 21.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled = !busy, onClick = { mediaPicker.launch("image/*") }) { Text("＋ BILD", color = Gold, fontSize = 11.sp) }
                    TextButton(enabled = !busy, onClick = {
                        if (!isRecording) {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) beginVoiceRecording()
                            else microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            try {
                                voiceRecorder?.stop()
                                voiceRecorder?.release()
                                voiceRecorder = null
                                isRecording = false
                                val file = voiceFile ?: throw IllegalStateException("Aufnahme fehlt.")
                                busy = true
                                scope.launch {
                                    try {
                                        val bytes = withContext(Dispatchers.IO) { file.readBytes() }
                                        withContext(Dispatchers.IO) {
                                            BrotherhoodMediaApi.upload(token, conversationId!!, myUserId!!, selected!!.id,
                                                bytes, "audio", "audio/mp4", file.name, myPublicKey!!, peerPublicKey!!)
                                        }
                                        mediaItems = withContext(Dispatchers.IO) { BrotherhoodMediaApi.list(token, conversationId!!) }
                                        Toast.makeText(context, "Sprachnachricht verschlüsselt gesendet 🔒", Toast.LENGTH_SHORT).show()
                                    } catch (e: Exception) {
                                        error = e.message ?: "Sprachnachricht konnte nicht gesendet werden."
                                    } finally { busy = false; file.delete() }
                                }
                            } catch (e: Exception) {
                                voiceRecorder?.release()
                                voiceRecorder = null
                                isRecording = false
                                error = e.message ?: "Aufnahme konnte nicht abgeschlossen werden."
                            }
                        }
                    }) { Text(if (isRecording) "■ STOPP & SENDEN" else "🎙 AUFNEHMEN", color = if (isRecording) Blood else Gold, fontSize = 11.sp) }
                    TextButton(enabled = !busy, onClick = { mediaPicker.launch("audio/*") }) { Text("AUDIO", color = Gold, fontSize = 10.sp) }
                }
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { showEmojiPicker = !showEmojiPicker }) {
                        Text("😊", fontSize = 25.sp)
                    }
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
                                withContext(Dispatchers.IO) {
                                    val ownKey = myPublicKey ?: throw IllegalStateException("Eigener Geräteschlüssel fehlt.")
                                    val otherKey = peerPublicKey ?: throw IllegalStateException("Geräteschlüssel des Empfängers fehlt.")
                                    BrotherhoodApi.sendMessage(token, conversationId!!, clean, ownKey, otherKey)
                                }
                                draft = ""
                                messages = withContext(Dispatchers.IO) { BrotherhoodApi.loadMessages(token, conversationId!!, myUserId ?: throw IllegalStateException("Benutzer-ID fehlt.")) }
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
        }
        error?.let { Text(it, color = Blood, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)) }
        Text(
            "NEUE TEXTE E2E-VERSCHLÜSSELT • FINGERPRINT AUSSERHALB VERGLEICHEN",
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
private fun InviteScreen(token: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf<String?>(null) }
    var expiresAt by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().background(Ink).padding(22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Zurück", tint = Gold) }
            Text("BRUDER EINLADEN", color = Gold, fontWeight = FontWeight.Black, fontSize = 18.sp)
        }
        Spacer(Modifier.height(20.dp))
        Text("DEIN KREIS. DEINE ENTSCHEIDUNG.", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Spacer(Modifier.height(8.dp))
        Text("Erstelle einen einmaligen Einladungscode. Jeder, der ihn besitzt, kann ihn innerhalb von 24 Stunden einlösen. Danach ist er verbraucht.", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(24.dp))
        if (code != null) {
            Text("DEIN EINLADUNGSCODE", color = Gold, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.5.sp)
            Spacer(Modifier.height(10.dp))
            Text(code!!, color = Color.White, fontWeight = FontWeight.Black, fontSize = 25.sp, letterSpacing = 2.sp)
            Spacer(Modifier.height(8.dp))
            Text("Gültig bis: ${expiresAt ?: "in 24 Stunden"}", color = Muted, fontSize = 11.sp)
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "Du bist eingeladen zu THE BROTHERHOOD! Installiere die App und gib diesen einmaligen Code bei der Registrierung ein: ${code}. Der Code ist 24 Stunden gültig.")
                    }
                    context.startActivity(Intent.createChooser(send, "Einladung teilen"))
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Blood)
            ) { Text("EINLADUNG TEILEN", color = Color.White, fontWeight = FontWeight.Bold) }
        } else {
            Button(
                enabled = !busy,
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            val created = withContext(Dispatchers.IO) { BrotherhoodApi.createInvitationWithSession(context) }
                            code = created.first
                            expiresAt = created.second
                        } catch (e: Exception) {
                            error = e.message ?: "Einladung konnte nicht erstellt werden."
                        } finally {
                            busy = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Blood)
            ) { Text(if (busy) "CODE WIRD ERSTELLT …" else "EINLADUNGSCODE GENERIEREN", color = Color.White, fontWeight = FontWeight.Bold) }
        }
        error?.let { Spacer(Modifier.height(12.dp)); Text(it, color = Blood, fontSize = 12.sp) }
        Spacer(Modifier.height(20.dp))
        Text("WICHTIG: Behandle den Code wie einen Schlüssel. Wer ihn zuerst einlöst, erhält den Zugang.", color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun LoginScreen(context: Context, onSignedIn: (String) -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var inviteCode by remember { mutableStateOf("") }
    var registering by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Melde dich an oder registriere dich mit Einladungscode.") }
    val executor = remember { java.util.concurrent.Executors.newSingleThreadExecutor() }
    val authPrefs = remember { context.getSharedPreferences("brotherhood_auth", Context.MODE_PRIVATE) }

    var matrixFrame by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (isActive) { delay(85); matrixFrame++ } }
    Box(Modifier.fillMaxSize().background(Ink)) {
        Canvas(Modifier.fillMaxSize()) {
            val paint = android.graphics.Paint().apply { textSize = 13.dp.toPx(); typeface = android.graphics.Typeface.MONOSPACE; isAntiAlias = true }
            val cell = 18.dp.toPx()
            val rows = (size.height / cell).toInt().coerceAtLeast(1)
            val columns = (size.width / cell).toInt().coerceAtLeast(1)
            for (column in 0 until columns) {
                val offset = (matrixFrame * (1 + column % 3) + column * 17) % rows
                for (trail in 0 until 16) {
                    val y = ((offset - trail + rows) % rows) * cell + cell
                    paint.alpha = (155 - trail * 8).coerceAtLeast(20)
                    paint.color = if (trail == 0) android.graphics.Color.rgb(255, 150, 150) else android.graphics.Color.rgb(220, 25, 35)
                    drawContext.canvas.nativeCanvas.drawText(if ((matrixFrame + column + trail) % 2 == 0) "1" else "0", column * cell, y, paint)
                }
            }
        }
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
        MafiaCrest(Modifier.size(76.dp))
        Spacer(Modifier.height(18.dp))
        Text("THE BROTHERHOOD", color = Gold, fontWeight = FontWeight.Black, fontSize = 23.sp)
        Text(if (registering) "REGISTRIERUNG MIT EINLADUNG" else "MITGLIEDERZUGANG", color = Muted, fontSize = 11.sp, letterSpacing = 2.sp)
        Spacer(Modifier.height(22.dp))
        OutlinedTextField(
            value = email, onValueChange = { email = it.trim() },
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
        if (registering) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = inviteCode, onValueChange = { inviteCode = it.uppercase() },
                label = { Text("Einladungscode") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Gold, unfocusedBorderColor = Muted,
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White
                )
            )
        }
        Spacer(Modifier.height(16.dp))
        Button(
            enabled = !busy && email.contains("@") && password.length >= 6 && (!registering || inviteCode.isNotBlank()),
            onClick = {
                busy = true
                if (registering) authPrefs.edit().putString("pending_invite_code", inviteCode.trim().uppercase()).apply()
                message = if (registering) "Konto wird erstellt …" else "Anmeldung wird geprüft …"
                executor.execute {
                    var resultToken: String? = null
                    var errorText = "Anmeldung fehlgeschlagen."
                    try {
                        val endpoint = if (registering) "/auth/v1/signup" else "/auth/v1/token?grant_type=password"
                        val url = java.net.URL("${BuildConfig.SUPABASE_URL}${endpoint}")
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
                        val responseText = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        if (status in 200..299) {
                            val response = JSONObject(responseText)
                            resultToken = response.optString("access_token").takeIf { it.isNotBlank() }
                            if (resultToken != null) {
                                val refreshToken = response.optString("refresh_token").takeIf { it.isNotBlank() }
                                if (refreshToken != null) authPrefs.edit()
                                    .putString("access_token", resultToken)
                                    .putString("refresh_token", refreshToken)
                                    .apply()
                            }
                            if (registering) {
                                if (resultToken != null) {
                                    BrotherhoodApi.redeemInvitation(resultToken!!, inviteCode)
                                    authPrefs.edit().remove("pending_invite_code").apply()
                                } else {
                                    errorText = "Konto erstellt. Bitte bestätige zuerst deine E-Mail. Melde dich danach hier an; dein Einladungscode wird dann eingelöst."
                                }
                            } else if (resultToken != null) {
                                val pending = authPrefs.getString("pending_invite_code", null)
                                if (!pending.isNullOrBlank()) {
                                    BrotherhoodApi.redeemInvitation(resultToken!!, pending)
                                    authPrefs.edit().remove("pending_invite_code").apply()
                                }
                            }
                            if (resultToken == null && !registering) errorText = "Keine Sitzung vom Server erhalten."
                        } else {
                            val serverMessage = runCatching { JSONObject(responseText).optString("msg").ifBlank { JSONObject(responseText).optString("message") } }.getOrDefault("")
                            errorText = when {
                                registering && status == 400 -> serverMessage.ifBlank { "Registrierung nicht möglich. Prüfe Einladungscode und Kontodaten." }
                                status == 400 || status == 401 -> "E-Mail oder Passwort ist falsch. Prüfe auch die E-Mail-Bestätigung."
                                else -> "Supabase-Fehler ($status): ${serverMessage.ifBlank { "Vorgang nicht möglich." }}"
                            }
                        }
                        conn.disconnect()
                    } catch (e: Exception) {
                        resultToken = null
                        errorText = e.message ?: "Verbindung fehlgeschlagen."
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
            Text(if (busy) "BITTE WARTEN …" else if (registering) "MIT CODE REGISTRIEREN" else "ANMELDEN", fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = {
            registering = !registering
            message = if (registering) "Gib deinen einmaligen Einladungscode ein." else "Melde dich mit deinem Brotherhood-Konto an."
        }) {
            Text(if (registering) "Ich habe bereits ein Konto – anmelden" else "Ich habe einen Einladungscode – registrieren", color = Gold)
        }
        Spacer(Modifier.height(8.dp))
        Text(message, color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(18.dp))
        Text("Zugang nur mit gültigem Einladungscode.", color = Gold, fontSize = 11.sp)
        }
    }
}

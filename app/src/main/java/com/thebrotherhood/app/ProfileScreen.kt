package com.thebrotherhood.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ProfileScreen(token: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var avatarUrl by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        scope.launch {
            busy = true
            try {
                avatarUrl = withContext(Dispatchers.IO) { ProfileApi.getAvatarUrl(token) }
                error = null
            } catch (e: Exception) {
                error = e.message ?: "Profil konnte nicht geladen werden."
            } finally {
                busy = false
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                error = null
                info = null
                try {
                    val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: throw IllegalStateException("Bilddatei konnte nicht geöffnet werden.")
                    }
                    avatarUrl = withContext(Dispatchers.IO) { ProfileApi.uploadAvatar(token, mime, bytes) }
                    info = "Dein Profilbild wurde gespeichert."
                } catch (e: Exception) {
                    error = e.message ?: "Profilbild konnte nicht hochgeladen werden."
                } finally {
                    busy = false
                }
            }
        }
    }

    LaunchedEffect(token) { refresh() }

    Column(Modifier.fillMaxSize().background(Color(0xFF090909)).padding(22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Zurück", tint = Color(0xFFD4AF37)) }
            Text("DEIN PROFIL", color = Color(0xFFD4AF37), style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.height(28.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(150.dp).clip(CircleShape)
                    .background(Color(0xFF241C13), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (avatarUrl != null) {
                    AsyncImage(
                        model = avatarUrl,
                        contentDescription = "Dein Profilbild",
                        modifier = Modifier.fillMaxSize().clip(CircleShape),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(Icons.Default.Person, contentDescription = null, tint = Color(0xFFD4AF37), modifier = Modifier.size(72.dp))
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("PROFILBILD", color = Color(0xFFD4AF37), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            "Du kannst freiwillig ein eigenes Bild hochladen. Ohne Bild bleibt dein Brotherhood-Profil mit dem Standard-Symbol sichtbar.",
            color = Color(0xFF9A9690),
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(18.dp))
        Button(
            enabled = !busy,
            onClick = { picker.launch("image/*") },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8F1720))
        ) {
            Icon(Icons.Default.PhotoCamera, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (avatarUrl == null) "PROFILBILD HOCHLADEN" else "BILD ÄNDERN")
        }
        if (avatarUrl != null) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                enabled = !busy,
                onClick = {
                    scope.launch {
                        busy = true
                        error = null
                        info = null
                        try {
                            withContext(Dispatchers.IO) { ProfileApi.removeAvatar(token) }
                            avatarUrl = null
                            info = "Profilbild entfernt."
                        } catch (e: Exception) {
                            error = e.message ?: "Profilbild konnte nicht entfernt werden."
                        } finally {
                            busy = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFD4AF37))
            ) {
                Icon(Icons.Default.Delete, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("PROFILBILD ENTFERNEN")
            }
        }
        if (busy) {
            Spacer(Modifier.height(14.dp))
            CircularProgressIndicator(color = Color(0xFFD4AF37), modifier = Modifier.size(24.dp))
        }
        error?.let { Spacer(Modifier.height(12.dp)); Text(it, color = Color(0xFFEF6C6C)) }
        info?.let { Spacer(Modifier.height(12.dp)); Text(it, color = Color(0xFFD4AF37)) }
        Spacer(Modifier.height(22.dp))
        Text("JPG, PNG oder WebP · maximal 5 MB", color = Color(0xFF9A9690), style = MaterialTheme.typography.bodySmall)
    }
}

package com.thebrotherhood.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Small dependency-free Supabase REST client. Uses only the public publishable
 * key and the signed-in user's access token; never place a service-role key here.
 */
internal object OnlineBrotherhoodApi {
    private val baseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val apiKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY

    data class Session(val accessToken: String, val userId: String)
    data class Message(
        val id: String,
        val senderId: String,
        val body: String?,
        val messageType: String,
        val attachmentPath: String?,
        val attachmentName: String?,
        val createdAt: String
    )

    fun signIn(email: String, password: String): Session {
        val json = request(
            "POST", "/auth/v1/token?grant_type=password",
            JSONObject().put("email", email.trim()).put("password", password)
        )
        return sessionFrom(json)
    }

    fun signUp(email: String, password: String): JSONObject =
        request(
            "POST", "/auth/v1/signup",
            JSONObject().put("email", email.trim()).put("password", password)
        )

    fun profileStatus(token: String): String =
        request("POST", "/rest/v1/rpc/get_brotherhood_access_status", JSONObject(), token)
            .optString("value")
            .ifBlank { throw ApiException("Dein Profilstatus konnte nicht geladen werden.") }

    fun createInvite(token: String): String =
        request("POST", "/rest/v1/rpc/create_brotherhood_invite", JSONObject(), token).optString("value")

    fun acceptInvite(token: String, code: String) {
        request(
            "POST", "/rest/v1/rpc/accept_brotherhood_invite",
            JSONObject().put("invite_code", code.trim().lowercase()), token
        )
    }

    fun loadMessages(token: String): List<Message> {
        val path = "/rest/v1/brotherhood_messages?select=id,sender_id,body,message_type,attachment_path,attachment_name,created_at&order=created_at.asc&limit=250"
        val rows = JSONArray(request("GET", path, null, token).optString("value"))
        return (0 until rows.length()).map { i ->
            val row = rows.getJSONObject(i)
            Message(
                id = row.getString("id"),
                senderId = row.getString("sender_id"),
                body = row.optString("body").takeIf { !row.isNull("body") && it.isNotBlank() },
                messageType = row.optString("message_type", "text"),
                attachmentPath = row.optString("attachment_path").takeIf { !row.isNull("attachment_path") && it.isNotBlank() },
                attachmentName = row.optString("attachment_name").takeIf { !row.isNull("attachment_name") && it.isNotBlank() },
                createdAt = row.optString("created_at")
            )
        }
    }

    fun sendText(token: String, text: String) {
        request(
            "POST", "/rest/v1/brotherhood_messages",
            JSONObject().put("sender_id", userId(token)).put("body", text.trim()).put("message_type", "text"),
            token,
            mapOf("Prefer" to "return=minimal")
        )
    }

    fun uploadAttachment(context: android.content.Context, token: String, uri: android.net.Uri): String {
        val detectedMime = context.contentResolver.getType(uri)
        val displayName = runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "attachment"
        val extension = displayName.substringAfterLast('.', "").lowercase()
        val mime = detectedMime ?: android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            ?: "application/octet-stream"
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw ApiException("Die ausgewählte Datei konnte nicht gelesen werden.")
        if (bytes.size > 100 * 1024 * 1024) throw ApiException("Dateien dürfen höchstens 100 MB groß sein.")
        val type = when {
            mime.startsWith("image/") -> "image"
            mime.startsWith("audio/") -> "audio"
            mime.startsWith("video/") -> "video"
            else -> "file"
        }
        val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100)
        val objectPath = userId(token) + "/" + java.util.UUID.randomUUID().toString() + "_" + safeName
        val encodedPath = objectPath.split("/").joinToString("/") {
            URLEncoder.encode(it, "UTF-8").replace("+", "%20")
        }
        val connection = (URL("$baseUrl/storage/v1/object/brotherhood-chat/$encodedPath").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("apikey", apiKey)
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", mime)
            setRequestProperty("x-upsert", "false")
        }
        try {
            connection.outputStream.use { it.write(bytes) }
            val status = connection.responseCode
            if (status !in 200..299) {
                val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw ApiException("Upload fehlgeschlagen (HTTP $status): $detail", status)
            }
        } finally {
            connection.disconnect()
        }
        request(
            "POST", "/rest/v1/brotherhood_messages",
            JSONObject()
                .put("sender_id", userId(token))
                .put("message_type", type)
                .put("attachment_path", objectPath)
                .put("attachment_name", displayName)
                .put("attachment_mime", mime),
            token,
            mapOf("Prefer" to "return=minimal")
        )
        return objectPath
    }

    fun signedAttachmentUrl(token: String, objectPath: String): String {
        val encodedPath = objectPath.split("/").joinToString("/") {
            URLEncoder.encode(it, "UTF-8").replace("+", "%20")
        }
        val result = request(
            "POST", "/storage/v1/object/sign/brotherhood-chat/$encodedPath",
            JSONObject().put("expiresIn", 3600), token
        )
        val signed = result.optString("signedURL").ifBlank { result.optString("value") }
        if (signed.isBlank()) throw ApiException("Download-Link konnte nicht erstellt werden.")
        return if (signed.startsWith("http")) signed else "$baseUrl/storage/v1$signed"
    }

    fun userId(token: String): String {
        val json = request("GET", "/auth/v1/user", null, token)
        return json.getString("id")
    }

    private fun sessionFrom(json: JSONObject): Session {
        val token = json.optString("access_token")
        val userId = json.optJSONObject("user")?.optString("id").orEmpty()
        if (token.isBlank() || userId.isBlank()) throw ApiException("Supabase hat keine vollständige Sitzung zurückgegeben.")
        return Session(token, userId)
    }

    private fun request(
        method: String,
        path: String,
        body: JSONObject?,
        token: String? = null,
        extraHeaders: Map<String, String> = emptyMap()
    ): JSONObject {
        val connection = (URL(baseUrl + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("apikey", apiKey)
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json")
            if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
            extraHeaders.forEach { (key, value) -> setRequestProperty(key, value) }
            if (body != null) doOutput = true
        }
        try {
            if (body != null) connection.outputStream.use {
                it.write(body.toString().toByteArray(Charsets.UTF_8))
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = runCatching {
                    JSONObject(response).optString("message").ifBlank {
                        JSONObject(response).optString("msg").ifBlank { response }
                    }
                }.getOrDefault(response)
                throw ApiException(detail.ifBlank { "Supabase-Fehler HTTP $status" }, status)
            }
            return if (response.isBlank()) JSONObject() else {
                if (response.trimStart().startsWith("{")) JSONObject(response)
                else JSONObject().put("value", response.trim().removeSurrounding("\""))
            }
        } finally {
            connection.disconnect()
        }
    }

    class ApiException(message: String, val statusCode: Int? = null) : Exception(message)
}

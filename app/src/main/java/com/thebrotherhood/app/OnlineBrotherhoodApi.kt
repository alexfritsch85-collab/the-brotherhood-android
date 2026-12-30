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

    fun profileStatus(token: String): String {
        val path = "/rest/v1/profiles?select=access_status&id=eq." +
            URLEncoder.encode(userId(token), "UTF-8")
        val rows = JSONArray(request("GET", path, null, token).optString("value"))
        if (rows.length() == 0) throw ApiException("Dein Profil wurde noch nicht angelegt. Bitte später erneut versuchen.")
        return rows.getJSONObject(0).optString("access_status", "pending")
    }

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

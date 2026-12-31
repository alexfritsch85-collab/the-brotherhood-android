package com.thebrotherhood.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

internal data class BrotherhoodMember(val id: String, val email: String)
internal data class RemoteMessage(val id: String, val senderId: String, val body: String, val createdAt: String)

internal object BrotherhoodApi {
    private const val BASE = BuildConfig.SUPABASE_URL
    private const val KEY = BuildConfig.SUPABASE_PUBLISHABLE_KEY

    private fun request(path: String, token: String, method: String = "GET", body: String? = null, prefer: String? = null): String {
        val connection = (URL("$BASE$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("apikey", KEY)
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "application/json")
            if (prefer != null) setRequestProperty("Prefer", prefer)
            if (body != null) doOutput = true
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = runCatching { JSONObject(response).optString("message").ifBlank { response } }.getOrDefault(response)
                throw IllegalStateException("Serverfehler ($status): $detail")
            }
            return response
        } finally {
            connection.disconnect()
        }
    }

    fun currentUserId(token: String): String =
        JSONObject(request("/auth/v1/user", token)).getString("id")

    fun listMembers(token: String): List<BrotherhoodMember> {
        val rows = JSONArray(request("/rest/v1/rpc/brotherhood_list_members", token, "POST", "{}"))
        return (0 until rows.length()).map { i ->
            val row = rows.getJSONObject(i)
            BrotherhoodMember(row.getString("user_id"), row.optString("email", "Mitglied"))
        }
    }

    fun getOrCreateConversation(token: String, otherUserId: String): String {
        val result = request(
            "/rest/v1/rpc/brotherhood_get_or_create_dm",
            token,
            "POST",
            JSONObject().put("other_user", otherUserId).toString()
        ).trim()
        return result.removeSurrounding("\"")
    }

    fun registerDeviceKey(token: String, publicKey: String) {
        val userId = currentUserId(token)
        request("/rest/v1/brotherhood_device_keys?on_conflict=user_id", token, "POST",
            JSONObject().put("user_id", userId).put("public_key", publicKey).toString(),
            "resolution=merge-duplicates,return=minimal")
    }

    fun getDevicePublicKey(token: String, userId: String): String {
        val id = URLEncoder.encode(userId, "UTF-8")
        val rows = JSONArray(request("/rest/v1/brotherhood_device_keys?user_id=eq.$id&select=public_key&limit=1", token))
        if (rows.length() == 0) throw IllegalStateException("Das Mitglied hat die neue App-Version noch nicht geöffnet und keinen Geräteschlüssel registriert.")
        return rows.getJSONObject(0).getString("public_key")
    }

    fun loadMessages(token: String, conversationId: String, myUserId: String): List<RemoteMessage> {
        val id = URLEncoder.encode(conversationId, "UTF-8")
        val rows = JSONArray(request(
            "/rest/v1/brotherhood_messages?conversation_id=eq.$id&select=id,sender_id,body,created_at,encryption_nonce,sender_wrapped_key,recipient_wrapped_key&order=created_at.asc&limit=300",
            token
        ))
        return (0 until rows.length()).map { i ->
            val row = rows.getJSONObject(i)
            val senderId = row.getString("sender_id")
            val body = row.getString("body")
            val nonce = row.optString("encryption_nonce")
            val displayBody = if (nonce.isBlank() || nonce == "null") body else {
                val wrapped = if (senderId == myUserId) row.optString("sender_wrapped_key") else row.optString("recipient_wrapped_key")
                runCatching { BrotherhoodCrypto.decrypt(body, nonce, wrapped) }
                    .getOrElse { "🔒 Entschlüsselung fehlgeschlagen: ${it.message ?: "Geräteschlüssel nicht verfügbar"}" }
            }
            RemoteMessage(row.getString("id"), senderId, displayBody, row.getString("created_at"))
        }
    }

    fun sendMessage(token: String, conversationId: String, body: String, senderPublicKey: String, recipientPublicKey: String) {
        val senderId = currentUserId(token)
        val encrypted = BrotherhoodCrypto.encrypt(body, senderPublicKey, recipientPublicKey)
        request(
            "/rest/v1/brotherhood_messages", token, "POST",
            JSONObject()
                .put("conversation_id", conversationId)
                .put("sender_id", senderId)
                .put("message_type", "text")
                .put("body", encrypted.ciphertext)
                .put("encryption_nonce", encrypted.nonce)
                .put("sender_wrapped_key", encrypted.senderWrappedKey)
                .put("recipient_wrapped_key", encrypted.recipientWrappedKey)
                .toString(),
            "return=minimal"
        )
    }

    fun registerPushToken(token: String, fcmToken: String) {
        val userId = currentUserId(token)
        request("/rest/v1/brotherhood_push_tokens?on_conflict=user_id", token, "POST",
            JSONObject().put("user_id", userId).put("fcm_token", fcmToken).put("updated_at", java.time.Instant.now().toString()).toString(),
            "resolution=merge-duplicates,return=minimal")
    }

    fun refreshSession(refreshToken: String): JSONObject {
        val connection = (URL("$BASE/auth/v1/token?grant_type=refresh_token").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("apikey", KEY)
            setRequestProperty("Content-Type", "application/json")
            doOutput = true
        }
        try {
            val payload = JSONObject().put("refresh_token", refreshToken).toString()
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) throw IllegalStateException("Sitzung konnte nicht erneuert werden ($status). Bitte erneut anmelden.")
            return JSONObject(response)
        } finally { connection.disconnect() }
    }

    fun createInvitationWithSession(context: android.content.Context): Pair<String, String> {
        val prefs = context.getSharedPreferences("brotherhood_auth", android.content.Context.MODE_PRIVATE)
        var access = prefs.getString("access_token", null)
            ?: throw IllegalStateException("Bitte melde dich erneut an.")
        try {
            return createInvitation(access)
        } catch (e: Exception) {
            if (!e.message.orEmpty().contains("(401)")) throw e
            val refresh = prefs.getString("refresh_token", null)
                ?: throw IllegalStateException("Deine Sitzung ist abgelaufen. Bitte einmal abmelden und erneut anmelden.")
            val renewed = refreshSession(refresh)
            access = renewed.optString("access_token").takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Supabase hat kein neues Sitzungstoken geliefert.")
            val newRefresh = renewed.optString("refresh_token").ifBlank { refresh }
            prefs.edit().putString("access_token", access).putString("refresh_token", newRefresh).apply()
            return createInvitation(access)
        }
    }

    fun createInvitation(token: String): Pair<String, String> {
        val response = JSONObject(request(
            "/functions/v1/Invitation",
            token,
            "POST",
            JSONObject().put("action", "create").toString()
        ))
        return response.getString("code") to response.getString("expires_at")
    }

    fun redeemInvitation(token: String, code: String) {
        request(
            "/functions/v1/Invitation",
            token,
            "POST",
            JSONObject().put("action", "redeem").put("code", code.trim().uppercase()).toString()
        )
    }
}

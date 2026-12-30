package com.thebrotherhood.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

internal data class RemoteMedia(
    val id: String,
    val senderId: String,
    val objectPath: String,
    val kind: String,
    val mime: String,
    val name: String,
    val nonce: String,
    val senderWrappedKey: String,
    val recipientWrappedKey: String,
    val createdAt: String
)

internal object BrotherhoodMediaApi {
    private const val BASE = BuildConfig.SUPABASE_URL
    private const val BUCKET = "brotherhood-encrypted-media"

    private fun connection(path: String, token: String, method: String): HttpURLConnection =
        (URL("$BASE$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20000
            readTimeout = 30000
            setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            setRequestProperty("Authorization", "Bearer $token")
        }

    fun upload(token: String, conversationId: String, senderId: String, peerId: String,
               bytes: ByteArray, kind: String, mime: String, name: String,
               senderKey: String, recipientKey: String) {
        require(bytes.isNotEmpty() && bytes.size <= 20 * 1024 * 1024) { "Datei muss zwischen 1 Byte und 20 MB groß sein." }
        val encrypted = BrotherhoodCrypto.encryptBytes(bytes, senderKey, recipientKey)
        val ciphertext = android.util.Base64.decode(encrypted.ciphertext, android.util.Base64.DEFAULT)
        val objectPath = "$senderId/${UUID.randomUUID()}.bin"
        val upload = connection("/storage/v1/object/$BUCKET/$objectPath", token, "POST")
        upload.setRequestProperty("Content-Type", "application/octet-stream")
        upload.setRequestProperty("x-upsert", "false")
        upload.doOutput = true
        try {
            upload.outputStream.use { it.write(ciphertext) }
            if (upload.responseCode !in 200..299) {
                val detail = upload.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IllegalStateException("Medien-Upload fehlgeschlagen (${upload.responseCode}): $detail")
            }
        } finally { upload.disconnect() }

        val metadata = JSONObject()
            .put("conversation_id", conversationId)
            .put("sender_id", senderId)
            .put("object_path", objectPath)
            .put("media_kind", kind)
            .put("original_mime", mime)
            .put("original_name", name.take(180))
            .put("encryption_nonce", encrypted.nonce)
            .put("sender_wrapped_key", encrypted.senderWrappedKey)
            .put("recipient_wrapped_key", encrypted.recipientWrappedKey)
        val insert = connection("/rest/v1/brotherhood_media", token, "POST")
        insert.setRequestProperty("Content-Type", "application/json")
        insert.setRequestProperty("Prefer", "return=minimal")
        insert.doOutput = true
        try {
            insert.outputStream.use { it.write(metadata.toString().toByteArray(Charsets.UTF_8)) }
            if (insert.responseCode !in 200..299) {
                val detail = insert.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IllegalStateException("Medien-Metadaten konnten nicht gespeichert werden (${insert.responseCode}): $detail")
            }
        } finally { insert.disconnect() }
    }

    fun list(token: String, conversationId: String): List<RemoteMedia> {
        val id = URLEncoder.encode(conversationId, "UTF-8")
        val request = connection("/rest/v1/brotherhood_media?conversation_id=eq.$id&select=id,sender_id,object_path,media_kind,original_mime,original_name,encryption_nonce,sender_wrapped_key,recipient_wrapped_key,created_at&order=created_at.asc&limit=200", token, "GET")
        try {
            if (request.responseCode !in 200..299) throw IllegalStateException("Medien konnten nicht geladen werden (${request.responseCode}).")
            val rows = JSONArray(request.inputStream.bufferedReader().use { it.readText() })
            return (0 until rows.length()).map { i ->
                val row = rows.getJSONObject(i)
                RemoteMedia(row.getString("id"), row.getString("sender_id"), row.getString("object_path"),
                    row.getString("media_kind"), row.getString("original_mime"), row.getString("original_name"),
                    row.getString("encryption_nonce"), row.getString("sender_wrapped_key"),
                    row.getString("recipient_wrapped_key"), row.getString("created_at"))
            }
        } finally { request.disconnect() }
    }

    fun downloadAndDecrypt(token: String, media: RemoteMedia, myUserId: String): ByteArray {
        val encodedPath = media.objectPath.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8") }
        val request = connection("/storage/v1/object/$BUCKET/$encodedPath", token, "GET")
        val encrypted: ByteArray
        try {
            if (request.responseCode !in 200..299) throw IllegalStateException("Verschlüsselte Datei konnte nicht geladen werden (${request.responseCode}).")
            encrypted = request.inputStream.use { it.readBytes() }
        } finally { request.disconnect() }
        val wrapped = if (media.senderId == myUserId) media.senderWrappedKey else media.recipientWrappedKey
        return BrotherhoodCrypto.decryptBytes(encrypted, media.nonce, wrapped)
    }
}

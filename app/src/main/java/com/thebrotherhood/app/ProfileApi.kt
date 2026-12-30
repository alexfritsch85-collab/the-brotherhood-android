package com.thebrotherhood.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

internal object ProfileApi {
    private const val BASE = BuildConfig.SUPABASE_URL
    private const val KEY = BuildConfig.SUPABASE_PUBLISHABLE_KEY
    private const val BUCKET = "brotherhood-avatars"

    fun getAvatarUrl(token: String): String? {
        val userId = BrotherhoodApi.currentUserId(token)
        val encoded = URLEncoder.encode(userId, "UTF-8")
        val connection = (URL("$BASE/rest/v1/brotherhood_profiles?user_id=eq.$encoded&select=avatar_url&limit=1").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("apikey", KEY)
            setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) throw IllegalStateException("Profil konnte nicht geladen werden ($status).")
            val rows = JSONArray(body)
            return if (rows.length() == 0) null else rows.getJSONObject(0).optString("avatar_url").takeIf { it.isNotBlank() && it != "null" }
        } finally {
            connection.disconnect()
        }
    }

    fun uploadAvatar(token: String, mimeType: String, bytes: ByteArray): String {
        require(bytes.isNotEmpty()) { "Die Bilddatei ist leer." }
        require(bytes.size <= 5 * 1024 * 1024) { "Das Bild darf maximal 5 MB groß sein." }
        require(mimeType == "image/jpeg" || mimeType == "image/png" || mimeType == "image/webp") {
            "Bitte ein JPG-, PNG- oder WebP-Bild auswählen."
        }
        val userId = BrotherhoodApi.currentUserId(token)
        val objectPath = "$userId/avatar"
        val encodedPath = objectPath.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8") }
        val connection = (URL("$BASE/storage/v1/object/$BUCKET/$encodedPath").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 30000
            doOutput = true
            setRequestProperty("apikey", KEY)
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", mimeType)
            setRequestProperty("x-upsert", "true")
        }
        try {
            connection.outputStream.use { it.write(bytes) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) throw IllegalStateException("Bild-Upload fehlgeschlagen ($status): $response")
        } finally {
            connection.disconnect()
        }
        val publicUrl = "$BASE/storage/v1/object/public/$BUCKET/$encodedPath"
        val profile = JSONObject().put("user_id", userId).put("avatar_url", publicUrl)
        val profileConnection = (URL("$BASE/rest/v1/brotherhood_profiles?on_conflict=user_id").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 15000
            doOutput = true
            setRequestProperty("apikey", KEY)
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Prefer", "resolution=merge-duplicates,return=minimal")
        }
        try {
            profileConnection.outputStream.use { it.write(profile.toString().toByteArray(Charsets.UTF_8)) }
            val status = profileConnection.responseCode
            if (status !in 200..299) {
                val detail = profileConnection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IllegalStateException("Profilbild konnte nicht gespeichert werden ($status): $detail")
            }
        } finally {
            profileConnection.disconnect()
        }
        return publicUrl
    }

    fun removeAvatar(token: String) {
        val userId = BrotherhoodApi.currentUserId(token)
        val encodedPath = "$userId/avatar"
        val deleteObject = (URL("$BASE/storage/v1/object/$BUCKET/$encodedPath").openConnection() as HttpURLConnection).apply {
            requestMethod = "DELETE"
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("apikey", KEY)
            setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            val status = deleteObject.responseCode
            if (status !in 200..299 && status != 404) throw IllegalStateException("Profilbild konnte nicht gelöscht werden ($status).")
        } finally {
            deleteObject.disconnect()
        }
        val encodedId = URLEncoder.encode(userId, "UTF-8")
        val clear = (URL("$BASE/rest/v1/brotherhood_profiles?user_id=eq.$encodedId").openConnection() as HttpURLConnection).apply {
            requestMethod = "PATCH"
            connectTimeout = 15000
            readTimeout = 15000
            doOutput = true
            setRequestProperty("apikey", KEY)
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Prefer", "return=minimal")
        }
        try {
            clear.outputStream.use { it.write(JSONObject().put("avatar_url", JSONObject.NULL).toString().toByteArray(Charsets.UTF_8)) }
            val status = clear.responseCode
            if (status !in 200..299) throw IllegalStateException("Profilbild konnte nicht aus dem Profil entfernt werden ($status).")
        } finally {
            clear.disconnect()
        }
    }
}

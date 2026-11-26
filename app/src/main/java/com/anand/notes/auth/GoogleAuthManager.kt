package com.anand.notes.auth

import android.app.Activity
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.anand.notes.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class GoogleUser(
    val email: String,
    val displayName: String,
    val photoUrl: String?
)

private data class SupabaseSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
    val user: GoogleUser
)

private class SupabaseAuthException(val statusCode: Int, message: String) : Exception(message)

object GoogleAuthManager {
    private const val SESSION_PREFS = "supabase_secure_session"
    private const val SESSION_BLOB = "encrypted_session"
    private const val KEY_ALIAS = "my_notes_supabase_session_key_v1"

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .build()

    private fun supabaseUrl(context: Context): String =
        context.getString(R.string.supabase_url).trim().trimEnd('/')

    private fun supabaseKey(context: Context): String =
        context.getString(R.string.supabase_publishable_key).trim()

    /**
     * Returns the cached user only when a decryptable Supabase session exists.
     * The refresh token and access token are encrypted at rest with Android Keystore.
     */
    fun currentUser(context: Context): GoogleUser? {
        return try {
            readSession(context)?.user
        } catch (_: Exception) {
            clearStoredSession(context)
            null
        }
    }

    /**
     * Requests a Google ID token with a nonce, then exchanges it with Supabase Auth.
     * The Google Web OAuth client ID is intentionally used as the server client ID.
     */
    suspend fun signIn(activity: Activity): GoogleUser {
        val webClientId = activity.getString(R.string.default_web_client_id).trim()
        require(
            webClientId.isNotBlank() &&
                !webClientId.startsWith("YOUR_") &&
                webClientId.endsWith(".apps.googleusercontent.com")
        ) {
            "Google sign-in is not configured. Check the Web OAuth client ID."
        }

        val rawNonce = UUID.randomUUID().toString()
        val hashedNonce = MessageDigest.getInstance("SHA-256")
            .digest(rawNonce.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }

        val googleIdOption = GetGoogleIdOption.Builder()
            .setServerClientId(webClientId)
            .setFilterByAuthorizedAccounts(false)
            .setNonce(hashedNonce)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        val result = CredentialManager.create(activity).getCredential(activity, request)
        val credential = result.credential

        require(
            credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            "Google returned an unsupported credential. Please try again."
        }

        val google = GoogleIdTokenCredential.createFrom(credential.data)
        val idToken = google.idToken
        require(idToken.isNotBlank()) {
            "Google did not return an ID token. Please try signing in again."
        }

        val fallbackUser = GoogleUser(
            email = google.id,
            displayName = google.displayName?.takeIf { it.isNotBlank() } ?: google.id,
            photoUrl = google.profilePictureUri?.toString()
        )

        return withContext(Dispatchers.IO) {
            val payload = JSONObject()
                .put("provider", "google")
                .put("id_token", idToken)
                // Supabase expects the original nonce; Google receives its SHA-256 hash.
                .put("nonce", rawNonce)

            val response = postAuthJson(
                context = activity,
                pathAndQuery = "/auth/v1/token?grant_type=id_token",
                payload = payload
            )

            val session = sessionFromResponse(
                response = response,
                fallbackUser = fallbackUser,
                previousRefreshToken = null
            )
            writeSession(activity, session)
            session.user
        }
    }

    /**
     * Restores a saved session and rotates its refresh token when the access token
     * is close to expiry. A temporary network failure does not erase a valid saved session.
     */
    suspend fun restoreSession(context: Context): GoogleUser? = withContext(Dispatchers.IO) {
        val session = try {
            readSession(context)
        } catch (_: Exception) {
            clearStoredSession(context)
            null
        } ?: return@withContext null

        val now = System.currentTimeMillis() / 1000L
        if (session.expiresAt > now + 120L) {
            return@withContext session.user
        }

        try {
            val payload = JSONObject().put("refresh_token", session.refreshToken)
            val response = postAuthJson(
                context = context,
                pathAndQuery = "/auth/v1/token?grant_type=refresh_token",
                payload = payload
            )
            val refreshed = sessionFromResponse(
                response = response,
                fallbackUser = session.user,
                previousRefreshToken = session.refreshToken
            )
            writeSession(context, refreshed)
            refreshed.user
        } catch (error: SupabaseAuthException) {
            if (error.statusCode == 400 || error.statusCode == 401 || error.statusCode == 403) {
                // An invalid/revoked refresh credential is different from a temporary server failure.
                clearStoredSession(context)
                null
            } else {
                // Rate limits and server errors must not log a user out.
                session.user
            }
        } catch (_: Exception) {
            // Network failures, transient server responses and malformed error bodies keep the
            // encrypted cached session available. A subsequent refresh attempt can recover.
            session.user
        }
    }

    /**
     * Signs out from Supabase when online and always clears the local encrypted session.
     */
    suspend fun signOut(activity: Activity) {
        val session = withContext(Dispatchers.IO) {
            try {
                readSession(activity)
            } catch (_: Exception) {
                null
            }
        }

        try {
            if (session != null) {
                withContext(Dispatchers.IO) {
                    val request = Request.Builder()
                        .url(supabaseUrl(activity) + "/auth/v1/logout")
                        .header("apikey", supabaseKey(activity))
                        .header("Authorization", "Bearer " + session.accessToken)
                        .post("{}".toRequestBody(jsonMediaType))
                        .build()
                    runCatching {
                        httpClient.newCall(request).execute().use { /* response not needed */ }
                    }
                }
            }
        } finally {
            try {
                CredentialManager.create(activity)
                    .clearCredentialState(ClearCredentialStateRequest())
            } finally {
                withContext(Dispatchers.IO) {
                    clearStoredSession(activity)
                }
            }
        }
    }

    private fun postAuthJson(
        context: Context,
        pathAndQuery: String,
        payload: JSONObject
    ): JSONObject {
        val key = supabaseKey(context)
        require(key.isNotBlank() && key.startsWith("sb_publishable_")) {
            "Supabase is not configured. Check the project publishable key."
        }

        val request = Request.Builder()
            .url(supabaseUrl(context) + pathAndQuery)
            .header("apikey", key)
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            val json = if (responseText.isBlank()) JSONObject() else JSONObject(responseText)
            if (!response.isSuccessful) {
                val message = json.optString("msg").takeIf { it.isNotBlank() }
                    ?: json.optString("message").takeIf { it.isNotBlank() }
                    ?: json.optString("error_description").takeIf { it.isNotBlank() }
                    ?: json.optString("error").takeIf { it.isNotBlank() }
                    ?: "Supabase authentication failed (HTTP ${response.code})."
                throw SupabaseAuthException(response.code, message)
            }
            return json
        }
    }

    private fun sessionFromResponse(
        response: JSONObject,
        fallbackUser: GoogleUser,
        previousRefreshToken: String?
    ): SupabaseSession {
        val accessToken = response.optString("access_token")
        val refreshToken = response.optString("refresh_token")
            .takeIf { it.isNotBlank() && it != "null" }
            ?: previousRefreshToken.orEmpty()

        if (accessToken.isBlank() || refreshToken.isBlank()) {
            throw IOException("Supabase returned an incomplete authentication session.")
        }

        val userJson = response.optJSONObject("user")
        val metadata = userJson?.optJSONObject("user_metadata")
        val email = userJson?.optString("email")
            ?.takeIf { !it.isNullOrBlank() && it != "null" }
            ?: fallbackUser.email
        val displayName = metadata?.optString("full_name")
            ?.takeIf { !it.isNullOrBlank() && it != "null" }
            ?: metadata?.optString("name")?.takeIf { !it.isNullOrBlank() && it != "null" }
            ?: fallbackUser.displayName
        val photoUrl = metadata?.optString("avatar_url")
            ?.takeIf { !it.isNullOrBlank() && it != "null" }
            ?: metadata?.optString("picture")?.takeIf { !it.isNullOrBlank() && it != "null" }
            ?: fallbackUser.photoUrl

        val expiresIn = response.optLong("expires_in", 3600L)
        val expiresAt = response.optLong(
            "expires_at",
            (System.currentTimeMillis() / 1000L) + expiresIn
        )

        return SupabaseSession(
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAt = expiresAt,
            user = GoogleUser(email, displayName, photoUrl)
        )
    }

    private fun writeSession(context: Context, session: SupabaseSession) {
        val json = JSONObject()
            .put("access_token", session.accessToken)
            .put("refresh_token", session.refreshToken)
            .put("expires_at", session.expiresAt)
            .put("email", session.user.email)
            .put("display_name", session.user.displayName)
            .put("photo_url", session.user.photoUrl ?: JSONObject.NULL)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateEncryptionKey())
        val encryptedBytes = cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8))
        val combined = cipher.iv + encryptedBytes
        val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)

        val saved = context.getSharedPreferences(SESSION_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(SESSION_BLOB, encoded)
            .commit()
        if (!saved) throw IOException("Could not securely save the Supabase session.")
    }

    private fun readSession(context: Context): SupabaseSession? {
        val encoded = context.getSharedPreferences(SESSION_PREFS, Context.MODE_PRIVATE)
            .getString(SESSION_BLOB, null) ?: return null
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        if (combined.size <= 12) throw IOException("Saved authentication session is invalid.")

        val iv = combined.copyOfRange(0, 12)
        val ciphertext = combined.copyOfRange(12, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            getOrCreateEncryptionKey(),
            GCMParameterSpec(128, iv)
        )
        val plaintext = cipher.doFinal(ciphertext)
        val json = JSONObject(String(plaintext, Charsets.UTF_8))

        val accessToken = json.optString("access_token")
        val refreshToken = json.optString("refresh_token")
        if (accessToken.isBlank() || refreshToken.isBlank()) {
            throw IOException("Saved authentication session is incomplete.")
        }

        val photo = if (json.isNull("photo_url")) null else json.optString("photo_url")
        val user = GoogleUser(
            email = json.optString("email"),
            displayName = json.optString("display_name"),
            photoUrl = photo
        )
        return SupabaseSession(
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAt = json.optLong("expires_at", 0L),
            user = user
        )
    }

    private fun clearStoredSession(context: Context) {
        context.getSharedPreferences(SESSION_PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(SESSION_BLOB)
            .commit()
    }

    private fun getOrCreateEncryptionKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )
        keyGenerator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setKeySize(256)
                .build()
        )
        return keyGenerator.generateKey()
    }
}

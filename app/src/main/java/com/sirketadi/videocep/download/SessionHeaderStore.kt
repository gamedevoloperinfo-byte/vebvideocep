package com.sirketadi.videocep.download

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.sirketadi.videocep.browser.MediaSubtitle
import com.sirketadi.videocep.browser.instagram.InstagramResolutionRecipe
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class DownloadSession(
    val url: String,
    val audioUrl: String? = null,
    val headers: Map<String, String>,
    val audioHeaders: Map<String, String> = emptyMap(),
    val subtitle: MediaSubtitle? = null,
    val sourcePageUrl: String? = null,
    val qualityHeight: Int? = null,
    val qualityBandwidth: Long? = null,
    val instagramRecipe: InstagramResolutionRecipe? = null,
)

class SessionHeaderStore(context: Context) {
    private val preferences = context.getSharedPreferences("download_sessions", Context.MODE_PRIVATE)

    fun put(
        id: String,
        url: String,
        audioUrl: String? = null,
        headers: Map<String, String>,
        audioHeaders: Map<String, String> = emptyMap(),
        subtitle: MediaSubtitle? = null,
        sourcePageUrl: String? = null,
        qualityHeight: Int? = null,
        qualityBandwidth: Long? = null,
        instagramRecipe: InstagramResolutionRecipe? = null,
    ) {
        val payloadJson = JSONObject()
            .put("url", url)
            .put("audioUrl", audioUrl)
            .put("headers", JSONObject(headers))
            .put("audioHeaders", JSONObject(audioHeaders))
            .put("sourcePageUrl", sourcePageUrl)
            .put("qualityHeight", qualityHeight)
            .put("qualityBandwidth", qualityBandwidth)
            .put("instagramRecipe", instagramRecipe?.toJson())
        subtitle?.let {
            payloadJson.put(
                "subtitle",
                JSONObject()
                    .put("url", it.url)
                    .put("label", it.label)
                    .put("language", it.language)
                    .put("mimeType", it.mimeType)
                    .put("headers", JSONObject(it.headers))
                    .put("isDefault", it.isDefault),
            )
        }
        encryptAndPut(id, payloadJson)
    }

    fun get(id: String): DownloadSession? {
        val encoded = preferences.getString(id, null) ?: return null
        return runCatching {
            val json = decrypt(encoded)
            val headerJson = json.getJSONObject("headers")
            val audioHeaderJson = json.optJSONObject("audioHeaders") ?: JSONObject()
            DownloadSession(
                url = json.optString("url"),
                audioUrl = json.optString("audioUrl").takeIf(String::isNotBlank),
                headers = headerJson.keys().asSequence().associateWith(headerJson::getString),
                audioHeaders = audioHeaderJson.keys().asSequence()
                    .associateWith(audioHeaderJson::getString),
                subtitle = json.optJSONObject("subtitle")?.let { subtitleJson ->
                    val subtitleHeaders = subtitleJson.optJSONObject("headers") ?: JSONObject()
                    MediaSubtitle(
                        url = subtitleJson.getString("url"),
                        label = subtitleJson.optString("label").ifBlank { "Altyazı" },
                        language = subtitleJson.optString("language").takeIf(String::isNotBlank),
                        mimeType = subtitleJson.optString("mimeType").ifBlank { "text/vtt" },
                        headers = subtitleHeaders.keys().asSequence()
                            .associateWith(subtitleHeaders::getString),
                        isDefault = subtitleJson.optBoolean("isDefault"),
                    )
                },
                sourcePageUrl = json.optString("sourcePageUrl").takeIf(String::isNotBlank),
                qualityHeight = json.optInt("qualityHeight", -1).takeIf { it > 0 },
                qualityBandwidth = json.optLong("qualityBandwidth", -1).takeIf { it > 0 },
                instagramRecipe = InstagramResolutionRecipe.fromJson(
                    json.optString("instagramRecipe").takeIf(String::isNotBlank),
                ),
            )
        }.getOrElse {
            // Keystore invalidation, corrupted payload or an interrupted write must not
            // leave an unreadable session that fails on every retry. The signed media URL
            // can be resolved again from its non-secret refresh recipe when available.
            preferences.edit().remove(id).apply()
            null
        }
    }

    fun expire(id: String) {
        val session = get(id) ?: return
        put(
            id = id,
            url = "",
            audioUrl = null,
            headers = emptyMap(),
            audioHeaders = emptyMap(),
            subtitle = null,
            sourcePageUrl = session.sourcePageUrl,
            qualityHeight = session.qualityHeight,
            qualityBandwidth = session.qualityBandwidth,
            instagramRecipe = session.instagramRecipe,
        )
    }

    fun refresh(
        id: String,
        url: String,
        audioUrl: String? = null,
        headers: Map<String, String>,
        audioHeaders: Map<String, String> = emptyMap(),
        subtitle: MediaSubtitle? = null,
    ): Boolean {
        val existing = get(id) ?: return false
        put(
            id = id,
            url = url,
            audioUrl = audioUrl ?: existing.audioUrl,
            headers = headers,
            audioHeaders = audioHeaders.ifEmpty { existing.audioHeaders },
            subtitle = subtitle,
            sourcePageUrl = existing.sourcePageUrl,
            qualityHeight = existing.qualityHeight,
            qualityBandwidth = existing.qualityBandwidth,
            instagramRecipe = existing.instagramRecipe,
        )
        return true
    }

    fun remove(id: String) {
        preferences.edit().remove(id).apply()
    }

    private fun encryptAndPut(id: String, json: JSONObject) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val payload = cipher.iv + cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8))
        preferences.edit().putString(
            id,
            Base64.encodeToString(payload, Base64.NO_WRAP),
        ).apply()
    }

    private fun decrypt(encoded: String): JSONObject {
        val payload = Base64.decode(encoded, Base64.NO_WRAP)
        require(payload.size > IV_SIZE)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            getOrCreateKey(),
            GCMParameterSpec(128, payload.copyOfRange(0, IV_SIZE)),
        )
        return JSONObject(
            String(cipher.doFinal(payload.copyOfRange(IV_SIZE, payload.size)), Charsets.UTF_8),
        )
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "videocep_download_headers_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}

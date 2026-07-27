package com.sirketadi.videocep.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/**
 * Stores only host-level compatibility information. Full URLs, query values,
 * cookies and request tokens are never persisted.
 */
class SiteCompatibilityStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "videocep_site_compatibility",
        Context.MODE_PRIVATE,
    )

    data class Record(
        val host: String,
        val profileType: ProfileType,
        val disabledLayers: Set<BrowserCaptureLayer>,
        val enabledLayersOverride: Set<BrowserCaptureLayer>?,
        val adblockEnabledOverride: Boolean?,
        val blankRecoveryEnabledOverride: Boolean?,
        val lastFailure: String?,
        val updatedAt: Long,
    )

    fun preferredProfile(url: String): ProfileType? {
        val record = get(url) ?: return null
        if (System.currentTimeMillis() - record.updatedAt > RECORD_TTL_MS) {
            remove(record.host)
            return null
        }
        return record.profileType
    }

    fun recordSuccess(
        url: String,
        profileType: ProfileType,
        disabledLayers: Set<BrowserCaptureLayer> = emptySet(),
        enabledLayersOverride: Set<BrowserCaptureLayer>? = null,
        adblockEnabledOverride: Boolean? = null,
        blankRecoveryEnabledOverride: Boolean? = null,
    ) {
        val host = hostOf(url) ?: return
        put(
            Record(
                host = host,
                profileType = profileType,
                disabledLayers = disabledLayers,
                enabledLayersOverride = enabledLayersOverride,
                adblockEnabledOverride = adblockEnabledOverride,
                blankRecoveryEnabledOverride = blankRecoveryEnabledOverride,
                lastFailure = null,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    fun recordFailure(url: String, failure: BrowserFailure) {
        val host = hostOf(url) ?: return
        val existing = getByHost(host)
        put(
            Record(
                host = host,
                profileType = existing?.profileType ?: ProfileType.DEFAULT_MOBILE,
                disabledLayers = existing?.disabledLayers.orEmpty(),
                enabledLayersOverride = existing?.enabledLayersOverride,
                adblockEnabledOverride = existing?.adblockEnabledOverride,
                blankRecoveryEnabledOverride = existing?.blankRecoveryEnabledOverride,
                lastFailure = failure.javaClass.simpleName,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    fun get(url: String): Record? = hostOf(url)?.let(::getByHost)

    /** Removes only the host-level learned compatibility record for [url]. */
    fun clearHost(url: String) {
        hostOf(url)?.let(::remove)
    }

    fun clear() = preferences.edit().clear().apply()

    private fun put(record: Record) {
        val json = JSONObject().apply {
            put("profile", record.profileType.name)
            put("disabledLayers", JSONArray(record.disabledLayers.map(BrowserCaptureLayer::name)))
            put(
                "enabledLayersOverride",
                record.enabledLayersOverride
                    ?.let { JSONArray(it.map(BrowserCaptureLayer::name)) }
                    ?: JSONObject.NULL,
            )
            put("adblockEnabledOverride", record.adblockEnabledOverride ?: JSONObject.NULL)
            put("blankRecoveryEnabledOverride", record.blankRecoveryEnabledOverride ?: JSONObject.NULL)
            put("lastFailure", record.lastFailure ?: JSONObject.NULL)
            put("updatedAt", record.updatedAt)
        }
        preferences.edit().putString(record.host, json.toString()).apply()
    }

    private fun getByHost(host: String): Record? {
        val raw = preferences.getString(host, null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val disabled = buildSet {
                val values = json.optJSONArray("disabledLayers") ?: JSONArray()
                for (index in 0 until values.length()) {
                    runCatching {
                        BrowserCaptureLayer.valueOf(values.getString(index))
                    }.getOrNull()?.let(::add)
                }
            }
            val enabledOverride = json.optJSONArray("enabledLayersOverride")?.let { values ->
                buildSet {
                    for (index in 0 until values.length()) {
                        runCatching {
                            BrowserCaptureLayer.valueOf(values.getString(index))
                        }.getOrNull()?.let(::add)
                    }
                }
            }
            Record(
                host = host,
                profileType = runCatching {
                    ProfileType.valueOf(json.getString("profile"))
                }.getOrDefault(ProfileType.DEFAULT_MOBILE),
                disabledLayers = disabled,
                enabledLayersOverride = enabledOverride,
                adblockEnabledOverride = json.optBooleanOrNull("adblockEnabledOverride"),
                blankRecoveryEnabledOverride = json.optBooleanOrNull("blankRecoveryEnabledOverride"),
                lastFailure = json.optString("lastFailure")
                    .takeUnless { it.isBlank() || it == "null" },
                updatedAt = json.optLong("updatedAt", 0L),
            )
        }.getOrNull()
    }

    private fun remove(host: String) {
        preferences.edit().remove(host).apply()
    }

    private fun hostOf(url: String): String? = runCatching {
        URI(url).host?.lowercase()
    }.getOrNull()

    private fun JSONObject.optBooleanOrNull(name: String): Boolean? =
        if (has(name) && !isNull(name)) getBoolean(name) else null

    private companion object {
        const val RECORD_TTL_MS = 30L * 24L * 60L * 60L * 1_000L
    }
}

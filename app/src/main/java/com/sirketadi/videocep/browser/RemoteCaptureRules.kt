package com.sirketadi.videocep.browser

import android.content.Context
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Versioned, declarative capture rules. Remote input can only widen the set of
 * requests that receive the bounded media signature probe; it cannot execute
 * code, inject headers, bypass DRM, or initiate a download.
 */
internal object RemoteCaptureRules {
    private data class ProbeRule(
        val id: String,
        val pageHostSuffixes: List<String>,
        val pageUrlPatterns: List<Regex>,
        val urlPatterns: List<Regex>,
    )

    private data class RuleSet(
        val revision: Int,
        val refreshHours: Int,
        val probeRules: List<ProbeRule>,
        val rejectUrlPatterns: List<Regex>,
    )

    private val active = AtomicReference(RuleSet(0, DEFAULT_REFRESH_HOURS, emptyList(), emptyList()))
    private val bundledRejectPatterns = AtomicReference<List<Regex>>(emptyList())
    private val executor by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "VideoCep-rule-refresh").apply { isDaemon = true }
        }
    }
    private val client by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    fun initialize(context: Context, remoteUrl: String) {
        val appContext = context.applicationContext
        val bundled = runCatching {
            appContext.assets.open(ASSET_NAME).bufferedReader().use { it.readText() }
        }.getOrNull()
        val preferences = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val cached = preferences.getString(KEY_RULES_JSON, null)
        val bundledRules = bundled?.let { parse(it, allowRejectPatterns = true) }
        bundledRejectPatterns.set(bundledRules?.rejectUrlPatterns.orEmpty())
        val selected = listOfNotNull(
            cached?.let { parse(it, allowRejectPatterns = false) },
            bundledRules,
        ).maxByOrNull(RuleSet::revision)
        selected?.copy(rejectUrlPatterns = bundledRejectPatterns.get())?.let(active::set)

        val refreshMs = active.get().refreshHours.coerceIn(1, MAX_REFRESH_HOURS) * 60L * 60L * 1000L
        val lastRefresh = preferences.getLong(KEY_LAST_REFRESH, 0L)
        if (remoteUrl.isBlank() || System.currentTimeMillis() - lastRefresh < refreshMs) return

        executor.execute {
            runCatching {
                require(remoteUrl.startsWith("https://")) { "Rules URL must use HTTPS" }
                val request = Request.Builder()
                    .url(remoteUrl)
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .header("Accept", "application/json")
                    .build()
                client.newCall(request).execute().use { response ->
                    check(response.isSuccessful) { "HTTP ${response.code}" }
                    val body = response.body ?: error("Empty response")
                    val contentLength = body.contentLength()
                    check(contentLength <= MAX_JSON_BYTES) { "Rules response too large" }
                    val source = body.source()
                    source.request((MAX_JSON_BYTES + 1).toLong())
                    check(source.buffer.size <= MAX_JSON_BYTES) { "Rules response too large" }
                    val json = source.buffer.clone().readString(Charsets.UTF_8)
                    val parsed = parse(json, allowRejectPatterns = false)
                        ?: error("Invalid rules schema")
                    check(parsed.revision >= active.get().revision) { "Rules revision rollback" }
                    active.set(parsed.copy(rejectUrlPatterns = bundledRejectPatterns.get()))
                    preferences.edit()
                        .putString(KEY_RULES_JSON, json)
                        .putLong(KEY_LAST_REFRESH, System.currentTimeMillis())
                        .apply()
                    DebugLogger.log(
                        "REMOTE_CAPTURE_RULES_UPDATED",
                        "revision=${parsed.revision} | rules=${parsed.probeRules.size}",
                    )
                }
            }.onFailure { error ->
                DebugLogger.log(
                    "REMOTE_CAPTURE_RULES_FAILED",
                    "type=${error.javaClass.simpleName} | usingRevision=${active.get().revision}",
                )
            }
        }
    }

    fun shouldForceProbe(pageUrl: String, requestUrl: String): Boolean {
        val pageHost = hostOf(pageUrl)
        return active.get().probeRules.any { rule ->
            val pageMatches = rule.pageHostSuffixes.isEmpty() ||
                rule.pageHostSuffixes.any { suffix -> hostMatches(pageHost, suffix) }
            val pageUrlMatches = rule.pageUrlPatterns.isEmpty() ||
                rule.pageUrlPatterns.any { pattern -> pattern.containsMatchIn(pageUrl) }
            pageMatches && pageUrlMatches &&
                rule.urlPatterns.any { pattern -> pattern.containsMatchIn(requestUrl) }
        }
    }

    fun shouldReject(url: String): Boolean =
        active.get().rejectUrlPatterns.any { pattern -> pattern.containsMatchIn(url) }

    internal fun installForTest(json: String): Boolean {
        val parsed = parse(json, allowRejectPatterns = true) ?: return false
        active.set(parsed)
        return true
    }

    internal fun resetForTest() {
        bundledRejectPatterns.set(emptyList())
        active.set(RuleSet(0, DEFAULT_REFRESH_HOURS, emptyList(), emptyList()))
    }

    private fun parse(
        json: String,
        allowRejectPatterns: Boolean,
    ): RuleSet? = runCatching {
        val root = JSONObject(json)
        require(root.getInt("schemaVersion") == SCHEMA_VERSION)
        val revision = root.getInt("revision")
        require(revision >= 0)
        val refreshHours = root.optInt("refreshHours", DEFAULT_REFRESH_HOURS)
            .coerceIn(1, MAX_REFRESH_HOURS)
        val rulesJson = root.getJSONArray("forceProbeRules")
        require(rulesJson.length() <= MAX_RULES)
        val rules = buildList {
            repeat(rulesJson.length()) { index ->
                val item = rulesJson.getJSONObject(index)
                val id = item.getString("id").take(MAX_ID_LENGTH)
                require(id.isNotBlank())
                val hostsJson = item.getJSONArray("pageHostSuffixes")
                require(hostsJson.length() <= MAX_HOSTS_PER_RULE)
                val hosts = buildList {
                    repeat(hostsJson.length()) { hostIndex ->
                        val host = hostsJson.getString(hostIndex).trim().lowercase()
                        require(HOST_PATTERN.matches(host))
                        add(host)
                    }
                }
                val patternsJson = item.getJSONArray("urlPatterns")
                require(patternsJson.length() in 1..MAX_PATTERNS_PER_RULE)
                val patterns = parsePatterns(
                    patternsJson,
                    requireRemoteSafety = !allowRejectPatterns,
                )
                val pagePatternsJson = item.optJSONArray("pageUrlPatterns")
                val pagePatterns = if (pagePatternsJson == null) {
                    emptyList()
                } else {
                    require(pagePatternsJson.length() <= MAX_PAGE_PATTERNS_PER_RULE)
                    parsePatterns(
                        pagePatternsJson,
                        requireRemoteSafety = !allowRejectPatterns,
                    )
                }
                add(ProbeRule(id, hosts, pagePatterns, patterns))
            }
        }
        val rejectJson = root.optJSONArray("rejectUrlPatterns")
        val rejectPatterns = if (!allowRejectPatterns || rejectJson == null) {
            emptyList()
        } else {
            require(rejectJson.length() <= MAX_REJECT_PATTERNS)
            parsePatterns(rejectJson, requireRemoteSafety = false)
        }
        RuleSet(revision, refreshHours, rules, rejectPatterns)
    }.getOrNull()

    private fun parsePatterns(
        array: org.json.JSONArray,
        requireRemoteSafety: Boolean,
    ): List<Regex> = buildList {
        repeat(array.length()) { patternIndex ->
            val source = array.getString(patternIndex)
            require(source.length in 1..MAX_PATTERN_LENGTH)
            require(source.none(Char::isISOControl))
            if (requireRemoteSafety) require(isSafeRemoteRegex(source))
            add(Regex(source))
        }
    }

    /**
     * Remote patterns are evaluated for every intercepted request. Java regexes
     * have no execution timeout, so constructs commonly used for catastrophic
     * backtracking are rejected. Bundled rules remain developer-controlled.
     */
    private fun isSafeRemoteRegex(source: String): Boolean {
        if (source.length > MAX_REMOTE_PATTERN_LENGTH) return false
        if ("(?<=" in source || "(?<!" in source || "(?(" in source) return false
        if (BACK_REFERENCE.containsMatchIn(source)) return false
        if (NESTED_QUANTIFIER.containsMatchIn(source)) return false
        return true
    }

    private fun hostOf(url: String): String = runCatching {
        URI(url).host?.lowercase().orEmpty()
    }.getOrDefault("")

    private fun hostMatches(host: String, suffix: String): Boolean =
        host == suffix || host.endsWith(".$suffix")

    private const val ASSET_NAME = "videocep-rules-v1.json"
    private const val PREFERENCES_NAME = "remote_capture_rules"
    private const val KEY_RULES_JSON = "last_known_good_json"
    private const val KEY_LAST_REFRESH = "last_refresh_ms"
    private const val SCHEMA_VERSION = 1
    private const val DEFAULT_REFRESH_HOURS = 24
    private const val MAX_REFRESH_HOURS = 168
    private const val MAX_JSON_BYTES = 128 * 1024
    private const val MAX_RULES = 64
    private const val MAX_HOSTS_PER_RULE = 16
    private const val MAX_PATTERNS_PER_RULE = 12
    private const val MAX_PAGE_PATTERNS_PER_RULE = 16
    private const val MAX_REJECT_PATTERNS = 64
    private const val MAX_PATTERN_LENGTH = 1_024
    private const val MAX_REMOTE_PATTERN_LENGTH = 256
    private const val MAX_ID_LENGTH = 64
    private val HOST_PATTERN = Regex("""[a-z0-9.-]{1,253}""")
    private val BACK_REFERENCE = Regex("""\\(?:[1-9]|k<)""")
    private val NESTED_QUANTIFIER = Regex("""\([^)]*[+*][^)]*\)[+*{]""")
}

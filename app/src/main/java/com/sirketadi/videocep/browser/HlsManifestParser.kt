package com.sirketadi.videocep.browser

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.nio.charset.StandardCharsets
import java.util.Base64

object HlsManifestParser {
    data class Result(
        val variants: List<MediaVariant>,
        val protectedContent: Boolean,
        val drmType: DrmType = DrmType.NONE,
        val drmReason: String? = null,
        val liveContent: Boolean = false,
    )

    fun parse(
        manifestUrl: String,
        body: String,
        headers: Map<String, String>,
    ): Result {
        if (!body.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().startsWith("#EXTM3U")) {
            return Result(emptyList(), protectedContent = false)
        }

        var protected = false
        var drmType = DrmType.NONE
        var drmReason: String? = null

        body.lineSequence()
            .filter {
                it.startsWith("#EXT-X-KEY", ignoreCase = true) ||
                    it.startsWith("#EXT-X-SESSION-KEY", ignoreCase = true)
            }
            .forEach {
                val value = it.uppercase()
                if (value.contains("METHOD=SAMPLE-AES-CTR")) {
                    protected = true
                    drmType = DrmType.SAMPLE_AES
                    drmReason = "SAMPLE-AES-CTR tespit edildi"
                } else if (value.contains("METHOD=SAMPLE-AES")) {
                    protected = true
                    drmType = DrmType.SAMPLE_AES
                    drmReason = "SAMPLE-AES tespit edildi"
                } else if (value.contains("KEYFORMAT=") && !value.contains("KEYFORMAT=\"IDENTITY\"")) {
                    protected = true
                    drmType = if (value.contains("URN:UUID:EDEF8BA9-79D6-4ACE-A3C8-27DCD51D21ED")) DrmType.WIDEVINE
                              else if (value.contains("URN:UUID:9A04F079-9840-4286-AB92-E65BE0885F95")) DrmType.PLAYREADY
                              else DrmType.UNKNOWN
                    drmReason = "Özel KEYFORMAT tespit edildi"
                }
            }

        if (protected) return Result(emptyList(), protectedContent = true, drmType = drmType, drmReason = drmReason)

        val lines = body.lines()
        val isMasterPlaylist = lines.any {
            it.startsWith("#EXT-X-STREAM-INF", ignoreCase = true)
        }
        val liveContent = !isMasterPlaylist && lines.none {
            it.startsWith("#EXT-X-ENDLIST", ignoreCase = true)
        }
        val variables = parseVariables(manifestUrl, lines)
        val subtitleRenditions = parseSubtitleRenditions(
            manifestUrl,
            lines,
            headers,
            variables,
        )
        val variants = buildList {
            lines.forEachIndexed { index, line ->
                if (!line.startsWith("#EXT-X-STREAM-INF", ignoreCase = true)) return@forEachIndexed
                val attributes = parseAttributes(line.substringAfter(':', ""))
                val relativeUrl = lines.drop(index + 1).firstOrNull {
                    it.isNotBlank() && !it.startsWith('#')
                } ?: return@forEachIndexed
                val resolution = attributes["RESOLUTION"]?.split('x')
                val width = resolution?.getOrNull(0)?.toIntOrNull()
                val height = resolution?.getOrNull(1)?.toIntOrNull()
                val bandwidth = attributes["AVERAGE-BANDWIDTH"]?.toLongOrNull()
                    ?: attributes["BANDWIDTH"]?.toLongOrNull()
                val subtitleGroup = attributes["SUBTITLES"]
                val subtitles = subtitleRenditions.filter {
                    subtitleGroup != null && it.groupId == subtitleGroup
                }.map(SubtitleRendition::subtitle)
                add(
                    MediaVariant(
                        url = createSelectedVariantManifest(
                            manifestUrl = manifestUrl,
                            lines = lines,
                            streamInfo = line,
                            variantUrl = expandVariables(relativeUrl.trim(), variables),
                            variables = variables,
                        ),
                        title = height?.let { it.toString() + "p" }
                            ?: bandwidth?.let { (it / 1_000).toString() + " kbps" }
                            ?: "Otomatik",
                        kind = MediaKind.HLS,
                        headers = headers,
                        width = width,
                        height = height,
                        bandwidth = bandwidth,
                        mimeType = "application/x-mpegURL",
                        subtitles = subtitles,
                    ),
                )
            }
        }

        val result = variants.ifEmpty {
            listOf(
                MediaVariant(
                    url = manifestUrl,
                    title = "Otomatik kalite",
                    kind = MediaKind.HLS,
                    headers = headers,
                    mimeType = "application/x-mpegURL",
                ),
            )
        }
        return Result(
            result.distinctBy(MediaVariant::stableId),
            protectedContent = false,
            liveContent = liveContent,
        )
    }

    private fun parseAttributes(raw: String): Map<String, String> {
        val regex = Regex("([A-Z0-9-]+)=(\"[^\"]*\"|[^,]*)", RegexOption.IGNORE_CASE)
        return regex.findAll(raw).associate { match ->
            match.groupValues[1].uppercase() to match.groupValues[2].trim().trim('"')
        }
    }

    private fun parseSubtitleRenditions(
        manifestUrl: String,
        lines: List<String>,
        headers: Map<String, String>,
        variables: Map<String, String>,
    ): List<SubtitleRendition> = lines.mapNotNull { line ->
        if (!line.startsWith("#EXT-X-MEDIA", ignoreCase = true)) return@mapNotNull null
        val attributes = parseAttributes(line.substringAfter(':', ""))
        if (!attributes["TYPE"].equals("SUBTITLES", ignoreCase = true)) return@mapNotNull null
        val groupId = attributes["GROUP-ID"]?.takeIf(String::isNotBlank) ?: return@mapNotNull null
        val relativeUrl = attributes["URI"]
            ?.takeIf(String::isNotBlank)
            ?.let { expandVariables(it, variables) }
            ?: return@mapNotNull null
        val language = attributes["LANGUAGE"]?.takeIf(String::isNotBlank)
        val label = attributes["NAME"]?.takeIf(String::isNotBlank)
            ?: language
            ?: "Altyazı"
        SubtitleRendition(
            groupId = groupId,
            subtitle = MediaSubtitle(
                url = resolveUrl(manifestUrl, relativeUrl),
                label = label,
                language = language,
                mimeType = subtitleMimeType(relativeUrl),
                headers = headers,
                isDefault = attributes["DEFAULT"].equals("YES", ignoreCase = true),
            ),
        )
    }.distinctBy { it.subtitle.stableId }

    private fun resolveUrl(base: String, relative: String): String =
        base.toHttpUrlOrNull()?.resolve(relative)?.toString() ?: relative

    private fun createSelectedVariantManifest(
        manifestUrl: String,
        lines: List<String>,
        streamInfo: String,
        variantUrl: String,
        variables: Map<String, String>,
    ): String {
        val streamAttributes = parseAttributes(streamInfo.substringAfter(':', ""))
        val selectedManifest = buildList {
            add("#EXTM3U")
            lines.filter(::isGlobalMasterTag).forEach { add(it.trim()) }
            lines.filter {
                isReferencedMediaRendition(it, streamAttributes)
            }
                .forEach {
                    add(resolveAttributeUrl(manifestUrl, it.trim(), variables))
                }
            add(SUBTITLES_ATTRIBUTE.replace(streamInfo.trim(), ""))
            add(resolveUrl(manifestUrl, variantUrl))
        }.joinToString("\n", postfix = "\n")
        val encoded = Base64.getEncoder().encodeToString(
            selectedManifest.toByteArray(StandardCharsets.UTF_8),
        )
        return "data:application/x-mpegURL;base64,$encoded"
    }

    private fun isReferencedMediaRendition(
        line: String,
        streamAttributes: Map<String, String>,
    ): Boolean {
        if (!line.startsWith("#EXT-X-MEDIA", ignoreCase = true)) return false
        val attributes = parseAttributes(line.substringAfter(':', ""))
        val type = attributes["TYPE"]?.uppercase() ?: return false
        if (type == "SUBTITLES") return false
        val referencedGroup = streamAttributes[type] ?: return false
        return attributes["GROUP-ID"] == referencedGroup
    }

    private fun isGlobalMasterTag(line: String): Boolean =
        GLOBAL_MASTER_TAGS.any { line.startsWith(it, ignoreCase = true) }

    private fun resolveAttributeUrl(
        baseUrl: String,
        line: String,
        variables: Map<String, String>,
    ): String =
        URI_ATTRIBUTE.replace(line) { match ->
            val value = match.groupValues[1].ifBlank { match.groupValues[2] }
            "URI=\"${resolveUrl(baseUrl, expandVariables(value, variables))}\""
        }

    private fun parseVariables(
        manifestUrl: String,
        lines: List<String>,
    ): Map<String, String> {
        val queryValues = manifestUrl.toHttpUrlOrNull()
        return lines.mapNotNull { line ->
            if (!line.startsWith("#EXT-X-DEFINE", ignoreCase = true)) return@mapNotNull null
            val attributes = parseAttributes(line.substringAfter(':', ""))
            val name = attributes["NAME"]?.takeIf(String::isNotBlank)
            val value = attributes["VALUE"]?.takeIf(String::isNotBlank)
            if (name != null && value != null) {
                name to value
            } else {
                val queryName = attributes["QUERYPARAM"]?.takeIf(String::isNotBlank)
                    ?: return@mapNotNull null
                queryValues?.queryParameter(queryName)?.let { queryName to it }
            }
        }.toMap()
    }

    private fun expandVariables(value: String, variables: Map<String, String>): String =
        VARIABLE_REFERENCE.replace(value) { match ->
            variables[match.groupValues[1]] ?: match.value
        }

    private val URI_ATTRIBUTE = Regex(
        """URI=(?:"([^"]+)"|([^,]+))""",
        RegexOption.IGNORE_CASE,
    )
    private val SUBTITLES_ATTRIBUTE = Regex(
        """,?SUBTITLES="[^"]*"""",
        RegexOption.IGNORE_CASE,
    )
    // Character classes keep literal braces portable across both OpenJDK and
    // Android ICU regex engines. Android rejects an unescaped closing `}`.
    private val VARIABLE_REFERENCE = Regex("""[{][$]([A-Za-z0-9_-]+)[}]""")
    private val GLOBAL_MASTER_TAGS = listOf(
        "#EXT-X-VERSION",
        "#EXT-X-INDEPENDENT-SEGMENTS",
        "#EXT-X-START",
        "#EXT-X-DEFINE",
    )

    private fun subtitleMimeType(url: String): String = when {
        url.substringBefore('?').endsWith(".srt", ignoreCase = true) -> "application/x-subrip"
        else -> "text/vtt"
    }

    private data class SubtitleRendition(
        val groupId: String,
        val subtitle: MediaSubtitle,
    )
}

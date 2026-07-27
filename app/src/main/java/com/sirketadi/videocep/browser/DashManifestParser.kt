package com.sirketadi.videocep.browser

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.StringWriter
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

object DashManifestParser {
    data class Result(
        val variants: List<MediaVariant>,
        val protectedContent: Boolean,
        val drmType: DrmType = DrmType.NONE,
        val drmReason: String? = null,
        val dynamicContent: Boolean = false,
    )

    fun parse(
        manifestUrl: String,
        body: String,
        headers: Map<String, String>,
    ): Result {
        val document = parseDocument(body)
        val dynamicContent = document.documentElement
            .getAttribute("type").equals("dynamic", ignoreCase = true)
        
        val contentProtectionNodes = document.getElementsByTagNameNS("*", "ContentProtection")
        if (contentProtectionNodes.length > 0) {
            var drmType = DrmType.UNKNOWN
            var drmReason = "ContentProtection etiketi tespit edildi"
            
            for (i in 0 until contentProtectionNodes.length) {
                val element = contentProtectionNodes.item(i) as? Element ?: continue
                val schemeIdUri = element.getAttribute("schemeIdUri").lowercase()
                if (schemeIdUri.contains("edef8ba9-79d6-4ace-a3c8-27dcd51d21ed")) {
                    drmType = DrmType.WIDEVINE
                    drmReason = "Widevine DRM tespit edildi"
                    break
                } else if (schemeIdUri.contains("9a04f079-9840-4286-ab92-e65be0885f95")) {
                    drmType = DrmType.PLAYREADY
                    drmReason = "PlayReady DRM tespit edildi"
                    break
                }
            }
            return Result(emptyList(), protectedContent = true, drmType = drmType, drmReason = drmReason)
        }

        val nodes = document.getElementsByTagNameNS("*", "Representation")
        val variants = buildList {
            for (index in 0 until nodes.length) {
                val element = nodes.item(index) as? Element ?: continue
                val adaptation = element.parentNode as? Element
                if (!isVideoRepresentation(element, adaptation)) continue
                val height = element.getAttribute("height").toIntOrNull()
                val width = element.getAttribute("width").toIntOrNull()
                val bandwidth = element.getAttribute("bandwidth").toLongOrNull()
                add(
                    MediaVariant(
                        url = createSelectedRepresentationManifest(
                            manifestUrl = manifestUrl,
                            body = body,
                            selectedRepresentationIndex = index,
                        ),
                        title = height?.let { it.toString() + "p" }
                            ?: bandwidth?.let { (it / 1_000).toString() + " kbps" }
                            ?: "Otomatik",
                        kind = MediaKind.DASH,
                        headers = headers,
                        width = width,
                        height = height,
                        bandwidth = bandwidth,
                        mimeType = "application/dash+xml",
                    ),
                )
            }
        }.distinctBy { it.height to it.bandwidth }

        return Result(
            variants = variants.ifEmpty {
                listOf(
                    MediaVariant(
                        url = manifestUrl,
                        title = "Otomatik kalite",
                        kind = MediaKind.DASH,
                        headers = headers,
                        mimeType = "application/dash+xml",
                    ),
                )
            },
            protectedContent = false,
            dynamicContent = dynamicContent,
        )
    }

    private fun parseDocument(body: String) = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        setFeature("http://xml.org/sax/features/external-general-entities", false)
        setFeature("http://xml.org/sax/features/external-parameter-entities", false)
    }.newDocumentBuilder().parse(ByteArrayInputStream(body.toByteArray(Charsets.UTF_8)))

    private fun createSelectedRepresentationManifest(
        manifestUrl: String,
        body: String,
        selectedRepresentationIndex: Int,
    ): String {
        val document = parseDocument(body)
        val representations = document.getElementsByTagNameNS("*", "Representation")
        val selected = representations.item(selectedRepresentationIndex) as? Element
            ?: return manifestUrl
        val removable = buildList {
            for (index in 0 until representations.length) {
                val representation = representations.item(index) as? Element ?: continue
                val adaptation = representation.parentNode as? Element
                if (isVideoRepresentation(representation, adaptation) &&
                    !representation.isSameNode(selected)
                ) {
                    add(representation)
                }
            }
        }
        removable.forEach { it.parentNode?.removeChild(it) }
        absolutizeUrls(document.documentElement, manifestUrl)

        val writer = StringWriter()
        TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no")
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
        }.transform(DOMSource(document), StreamResult(writer))
        val encoded = Base64.getEncoder().encodeToString(
            writer.toString().toByteArray(StandardCharsets.UTF_8),
        )
        return "data:application/dash+xml;base64,$encoded"
    }

    private fun absolutizeUrls(element: Element, inheritedBaseUrl: String) {
        val xmlBase = element.getAttributeNS("http://www.w3.org/XML/1998/namespace", "base")
            .takeIf(String::isNotBlank)
        var effectiveBaseUrl = xmlBase?.let { resolveUrl(inheritedBaseUrl, it) }
            ?: inheritedBaseUrl
        if (xmlBase != null) {
            element.setAttributeNS(
                "http://www.w3.org/XML/1998/namespace",
                "xml:base",
                effectiveBaseUrl,
            )
        }

        val children = element.childNodes
        for (index in 0 until children.length) {
            val baseElement = children.item(index) as? Element ?: continue
            if (baseElement.localName.equals("BaseURL", ignoreCase = true)) {
                effectiveBaseUrl = resolveUrl(effectiveBaseUrl, baseElement.textContent.trim())
                baseElement.textContent = effectiveBaseUrl
            }
        }
        URL_ATTRIBUTES.forEach { attribute ->
            if (element.hasAttribute(attribute)) {
                val value = element.getAttribute(attribute)
                if (value.isNotBlank() && !value.startsWith("data:")) {
                    element.setAttribute(attribute, resolveUrl(effectiveBaseUrl, value))
                }
            }
        }
        for (index in 0 until children.length) {
            (children.item(index) as? Element)
                ?.takeUnless { it.localName.equals("BaseURL", ignoreCase = true) }
                ?.let { absolutizeUrls(it, effectiveBaseUrl) }
        }
    }

    private fun isVideoRepresentation(
        representation: Element,
        adaptation: Element?,
    ): Boolean {
        val mime = representationMimeType(representation, adaptation)
        val contentType = representation.getAttribute("contentType")
            .ifBlank { adaptation?.getAttribute("contentType").orEmpty() }
        val codecs = representation.getAttribute("codecs")
            .ifBlank { adaptation?.getAttribute("codecs").orEmpty() }
            .lowercase()
        return when {
            mime.startsWith("video/", ignoreCase = true) -> true
            mime.startsWith("audio/", ignoreCase = true) -> false
            contentType.equals("video", ignoreCase = true) -> true
            contentType.equals("audio", ignoreCase = true) -> false
            representation.hasAttribute("height") || representation.hasAttribute("width") -> true
            representation.hasAttribute("audioSamplingRate") -> false
            AUDIO_CODEC_PREFIXES.any { codecs.startsWith(it) } -> false
            VIDEO_CODEC_PREFIXES.any { codecs.startsWith(it) } -> true
            else -> false
        }
    }

    private fun representationMimeType(
        representation: Element,
        adaptation: Element?,
    ): String = representation.getAttribute("mimeType")
        .ifBlank { adaptation?.getAttribute("mimeType").orEmpty() }

    private fun resolveUrl(base: String, value: String): String = runCatching {
        if (URI(value).isAbsolute) value else URI(base).resolve(value).toString()
    }.getOrDefault(value)

    private val URL_ATTRIBUTES = listOf(
        "media", "initialization", "sourceURL", "index", "href",
    )
    private val AUDIO_CODEC_PREFIXES = listOf("mp4a", "opus", "vorbis", "ac-3", "ec-3")
    private val VIDEO_CODEC_PREFIXES = listOf("avc", "hev", "hvc", "vp8", "vp9", "av01")
}

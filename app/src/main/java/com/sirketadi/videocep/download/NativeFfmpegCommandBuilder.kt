package com.sirketadi.videocep.download

internal object NativeFfmpegCommandBuilder {
    fun remux(
        inputUrl: String,
        headers: Map<String, String>,
        outputPath: String,
    ): Array<String> = buildList {
        addAll(commonArguments())
        addAll(inputArguments(inputUrl, headers))
        addAll(
            listOf(
                "-map", "0:v:0?",
                "-map", "0:a:0?",
                "-map", "0:s:0?",
                "-c", "copy",
                "-movflags", "+faststart",
                "-avoid_negative_ts", "make_non_negative",
                "-f", "mp4",
                outputPath,
            ),
        )
    }.toTypedArray()

    fun merge(
        videoUrl: String,
        videoHeaders: Map<String, String>,
        audioUrl: String,
        audioHeaders: Map<String, String>,
        outputPath: String,
    ): Array<String> = buildList {
        addAll(commonArguments())
        addAll(inputArguments(videoUrl, videoHeaders))
        addAll(inputArguments(audioUrl, audioHeaders))
        addAll(
            listOf(
                "-map", "0:v:0",
                "-map", "1:a:0",
                "-c", "copy",
                "-movflags", "+faststart",
                "-avoid_negative_ts", "make_non_negative",
                "-shortest",
                "-f", "mp4",
                outputPath,
            ),
        )
    }.toTypedArray()

    private fun commonArguments() = listOf(
        "-y",
        "-nostdin",
        "-hide_banner",
        "-loglevel", "warning",
        "-protocol_whitelist", "file,http,https,tcp,tls,crypto,data",
    )

    private fun inputArguments(
        url: String,
        headers: Map<String, String>,
    ): List<String> = buildList {
        val userAgent = headers.header("User-Agent")
        val referer = headers.header("Referer")
        if (!userAgent.isNullOrBlank()) addAll(listOf("-user_agent", userAgent))
        if (!referer.isNullOrBlank()) addAll(listOf("-referer", referer))

        val reusableHeaders = headers.entries
            .filterNot { (name, value) ->
                value.isBlank() ||
                    name.equals("User-Agent", ignoreCase = true) ||
                    name.equals("Referer", ignoreCase = true) ||
                    name.equals("Range", ignoreCase = true) ||
                    name.equals("If-Range", ignoreCase = true) ||
                    name.equals("Host", ignoreCase = true) ||
                    name.equals("Content-Length", ignoreCase = true)
            }
            .joinToString(separator = "\r\n", postfix = "\r\n") { (name, value) ->
                "${sanitizeHeaderName(name)}: ${sanitizeHeaderValue(value)}"
            }
        if (reusableHeaders.isNotBlank()) {
            addAll(listOf("-headers", reusableHeaders))
        }
        if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
            addAll(
                listOf(
                    "-reconnect", "1",
                    "-reconnect_streamed", "1",
                    "-reconnect_on_network_error", "1",
                    "-reconnect_on_http_error", "5xx",
                    "-reconnect_delay_max", "5",
                    "-rw_timeout", "25000000",
                ),
            )
        }
        addAll(listOf("-i", url))
    }

    private fun Map<String, String>.header(name: String): String? =
        entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

    private fun sanitizeHeaderName(name: String): String =
        name.filter { it.isLetterOrDigit() || it == '-' }.take(128)

    private fun sanitizeHeaderValue(value: String): String =
        value.replace("\r", "").replace("\n", "").take(MAX_HEADER_VALUE_LENGTH)

    private const val MAX_HEADER_VALUE_LENGTH = 8 * 1024
}

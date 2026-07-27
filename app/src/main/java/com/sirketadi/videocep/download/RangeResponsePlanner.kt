package com.sirketadi.videocep.download

data class RangeResponsePlan(
    val append: Boolean,
    val initialBytes: Long,
    val totalBytes: Long?,
    val alreadyComplete: Boolean = false,
)

object RangeResponsePlanner {
    private val partialRange = Regex("bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)", RegexOption.IGNORE_CASE)
    private val unsatisfiedRange = Regex("bytes\\s+\\*/(\\d+)", RegexOption.IGNORE_CASE)

    fun plan(
        existingBytes: Long,
        responseCode: Int,
        contentLength: Long,
        contentRange: String?,
    ): RangeResponsePlan {
        if (responseCode == 416) {
            val total = contentRange?.let(unsatisfiedRange::matchEntire)
                ?.groupValues?.get(1)?.toLongOrNull()
            require(total != null && total == existingBytes) { "Server rejected the partial file" }
            return RangeResponsePlan(
                append = true,
                initialBytes = existingBytes,
                totalBytes = total,
                alreadyComplete = true,
            )
        }

        require(responseCode in 200..299) { "HTTP $responseCode" }
        if (responseCode != 206) {
            return RangeResponsePlan(
                append = false,
                initialBytes = 0,
                totalBytes = contentLength.takeIf { it >= 0 },
            )
        }

        val match = contentRange?.let(partialRange::matchEntire)
            ?: error("Invalid Content-Range response")
        val start = match.groupValues[1].toLong()
        require(start == existingBytes) { "Server returned a different byte range" }
        val total = match.groupValues[3].takeUnless { it == "*" }?.toLongOrNull()
            ?: contentLength.takeIf { it >= 0 }?.plus(existingBytes)
        return RangeResponsePlan(
            append = existingBytes > 0,
            initialBytes = existingBytes,
            totalBytes = total,
        )
    }
}

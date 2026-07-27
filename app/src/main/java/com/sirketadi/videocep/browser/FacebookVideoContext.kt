package com.sirketadi.videocep.browser

data class FacebookVideoContext(
    val contextId: String,
    val playbackSessionId: String?,
    val domVideoId: String,
    val postId: String?,
    val permalink: String?,
    val sourceFingerprint: String,
    val containerFingerprint: String,
    val elementGeneration: Int,
    val pageUrl: String,
    val clickedAt: Long
)

package com.sirketadi.videocep.browser

data class FacebookFabRequest(
    val contextId: String,
    val playbackSessionId: String?,
    val domVideoId: String?,
    val platformMediaId: String?,
    val postId: String?,
    val permalink: String?,
    val sourceFingerprint: String?,
    val containerFingerprint: String?,
    val requestGroupId: String?,
    val elementGeneration: Long?,
    val pageUrl: String?,
    val clickedAt: Long,
)

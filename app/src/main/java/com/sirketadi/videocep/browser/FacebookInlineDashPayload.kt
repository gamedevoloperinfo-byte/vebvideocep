package com.sirketadi.videocep.browser

data class FacebookInlineDashPayload(
    val manifest: String,
    val mediaContextId: String?,
    val platformMediaId: String?,
    val postId: String?,
    val permalink: String?,
    val requestGroupId: String?,
    val pageUrl: String,
    val reportedAt: Long,
)

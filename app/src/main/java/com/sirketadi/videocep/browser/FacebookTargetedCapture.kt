package com.sirketadi.videocep.browser

data class FacebookTargetedCapture(
    val browserSessionId: String,
    val mediaContextId: String,
    val platformMediaId: String?,
    val postId: String?,
    val permalink: String?,
    val requestGroupId: String,
    val startedAt: Long,
    val expiresAt: Long,
)

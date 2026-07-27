package com.sirketadi.videocep.browser

data class FacebookNetworkContext(
    val browserSessionId: String,
    val mediaContextId: String?,
    val platformMediaId: String?,
    val postId: String?,
    val permalink: String?,
    val requestGroupId: String?,
    val mediaUrlIdentity: String?,
    val createdAt: Long,
    val expiresAt: Long,
)

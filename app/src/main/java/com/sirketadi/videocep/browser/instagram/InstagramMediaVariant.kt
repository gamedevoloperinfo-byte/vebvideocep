package com.sirketadi.videocep.browser.instagram

import com.sirketadi.videocep.browser.MediaKind

data class InstagramMediaVariant(
    val url: String?,
    val inlineDashManifest: String? = null,
    val kind: MediaKind,
    val headers: Map<String, String>,
    val audioUrl: String? = null,
    val audioHeaders: Map<String, String> = emptyMap(),
    val width: Int? = null,
    val height: Int? = null,
    val bandwidth: Long? = null,
    val mimeType: String? = null,
    val label: String,
    val mediaIndex: Int,
    val qualityKey: String,
)

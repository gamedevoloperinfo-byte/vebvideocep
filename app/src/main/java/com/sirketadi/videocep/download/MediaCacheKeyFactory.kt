package com.sirketadi.videocep.download

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheKeyFactory

@UnstableApi
object MediaCacheKeyFactory : CacheKeyFactory {
    override fun buildCacheKey(dataSpec: DataSpec): String {
        if (dataSpec.key != null) {
            return dataSpec.key!!
        }
        val uri = dataSpec.uri
        val path = uri.path ?: ""
        // Keep full URL for manifests and keys
        if (path.endsWith(".m3u8", true) || 
            path.endsWith(".mpd", true) || 
            path.endsWith(".key", true)) {
            return uri.toString()
        }
        
        // For segments, strip query parameters to allow resuming even if tokens change
        return uri.buildUpon().clearQuery().build().toString()
    }
}

package com.sirketadi.videocep.download

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.sirketadi.videocep.browser.MediaHttpClientFactory
import okhttp3.OkHttpClient
import java.io.Closeable
import java.io.File

@UnstableApi
internal class AdaptiveDownloadCache(
    context: Context,
    downloadId: String,
    private val httpClient: OkHttpClient = MediaHttpClientFactory.create(),
) : Closeable {
    private val appContext = context.applicationContext
    private val databaseProvider = StandaloneDatabaseProvider(appContext)
    private val directory = File(
        DownloadEnqueuer.workingDirectory(appContext, downloadId),
        "segments",
    ).apply { mkdirs() }

    val cache = SimpleCache(directory, NoOpCacheEvictor(), databaseProvider)

    private val loggedClient = httpClient.newBuilder().addInterceptor { chain ->
        val request = chain.request()
        val urlStr = request.url.toString()
        val requestType = when {
            urlStr.endsWith(".m3u8", true) -> if (urlStr.contains("master", true)) "MASTER" else "VARIANT"
            urlStr.endsWith(".key", true) || urlStr.contains("key", true) -> "KEY"
            urlStr.endsWith(".ts", true) || urlStr.endsWith(".m4s", true) -> "SEGMENT"
            else -> "UNKNOWN"
        }
        val response = chain.proceed(request)

        val cookieRefreshed = request.header("Cookie") != null
        val contextApplied = request.header("Referer") != null || request.header("Origin") != null

        com.sirketadi.videocep.browser.DebugLogger.log(
            "HLS_REQUEST_RESULT",
            "requestType: $requestType | status: ${response.code} | finalHost: ${request.url.host} | contextApplied: $contextApplied | cookieRefreshed: $cookieRefreshed"
        )
        response
    }.build()

    fun dataSourceFactory(headers: Map<String, String>): CacheDataSource.Factory {
        val httpFactory = OkHttpDataSource.Factory(loggedClient)
            .setDefaultRequestProperties(headers)
            .setUserAgent(headers["User-Agent"] ?: headers["user-agent"] ?: "VideoCep/1")
        val upstream = DefaultDataSource.Factory(appContext, httpFactory)
        return CacheDataSource.Factory()
            .setCache(cache)
            .setCacheKeyFactory(MediaCacheKeyFactory)
            .setUpstreamDataSourceFactory(upstream)
    }

    fun clearManifests() {
        val keysToRemove = cache.keys.filter { it.endsWith(".m3u8", true) || it.endsWith(".mpd", true) }
        for (key in keysToRemove) {
            cache.removeResource(key)
        }
    }

    val cachedBytes: Long
        get() = cache.cacheSpace

    override fun close() {
        cache.release()
        databaseProvider.close()
    }
}

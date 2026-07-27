package com.sirketadi.videocep.download

import android.net.Uri
import java.util.concurrent.ConcurrentHashMap

object CircuitBreaker {
    private val failures = ConcurrentHashMap<String, Int>()
    private val blockedUntil = ConcurrentHashMap<String, Long>()

    private const val FAILURE_THRESHOLD = 3
    private const val COOL_DOWN_MILLIS = 30_000L

    fun recordFailure(url: String) {
        val host = getHost(url) ?: return
        val current = failures.merge(host, 1) { old, _ -> old + 1 } ?: 1
        
        if (current >= FAILURE_THRESHOLD) {
            blockedUntil[host] = System.currentTimeMillis() + COOL_DOWN_MILLIS
        }
    }

    fun recordSuccess(url: String) {
        val host = getHost(url) ?: return
        failures.remove(host)
        blockedUntil.remove(host)
    }

    fun isHostBlocked(url: String): Boolean {
        val host = getHost(url) ?: return false
        val blockTime = blockedUntil[host] ?: return false
        
        if (System.currentTimeMillis() > blockTime) {
            blockedUntil.remove(host)
            failures.remove(host)
            return false
        }
        return true
    }

    private fun getHost(url: String): String? {
        return try {
            Uri.parse(url).host
        } catch (e: Exception) {
            null
        }
    }
}

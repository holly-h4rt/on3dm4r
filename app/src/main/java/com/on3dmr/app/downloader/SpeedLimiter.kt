package com.on3dmr.app.downloader

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Token-bucket limiter shared by every active download segment. */
class SpeedLimiter {
    @Volatile
    var limitBytesPerSec: Long = 0

    private val mutex = Mutex()
    private var allowance = 0.0
    private var lastRefillNanos = System.nanoTime()

    suspend fun acquire(bytes: Int) {
        val limit = limitBytesPerSec
        if (limit <= 0 || bytes <= 0) return
        var waitMillis = 0L
        mutex.withLock {
            val now = System.nanoTime()
            val elapsedSeconds = (now - lastRefillNanos) / 1_000_000_000.0
            lastRefillNanos = now
            allowance = minOf(limit.toDouble(), allowance + elapsedSeconds * limit)
            val needed = bytes.toDouble()
            if (allowance >= needed) {
                allowance -= needed
            } else {
                val deficit = needed - allowance
                allowance = 0.0
                waitMillis = (deficit / limit * 1000.0).toLong().coerceAtLeast(1L)
            }
        }
        if (waitMillis > 0) delay(waitMillis)
    }
}

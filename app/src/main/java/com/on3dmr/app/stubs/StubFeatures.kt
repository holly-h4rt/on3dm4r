package com.on3dmr.app.stubs

/**
 * Extension points for features that are intentionally out of scope for this build.
 * Each interface is wired into the app container so a future implementation can be
 * dropped in without touching the rest of the code base.
 */

interface TorrentSupport {
    fun isMagnetLink(url: String): Boolean
    suspend fun start(magnet: String): Result<Unit>
    fun cancel(handle: String)
}

object NoopTorrentSupport : TorrentSupport {
    override fun isMagnetLink(url: String): Boolean = url.startsWith("magnet:", true)
    override suspend fun start(magnet: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("Torrent/magnet support is not implemented yet"))
    override fun cancel(handle: String) = Unit
}

interface CloudSync {
    suspend fun backup(): Result<Unit>
    suspend fun restore(): Result<Unit>
}

object NoopCloudSync : CloudSync {
    override suspend fun backup(): Result<Unit> =
        Result.failure(UnsupportedOperationException("Cloud sync is not implemented yet"))
    override suspend fun restore(): Result<Unit> =
        Result.failure(UnsupportedOperationException("Cloud sync is not implemented yet"))
}

data class StubFeatures(
    val torrent: TorrentSupport = NoopTorrentSupport,
    val cloudSync: CloudSync = NoopCloudSync
)

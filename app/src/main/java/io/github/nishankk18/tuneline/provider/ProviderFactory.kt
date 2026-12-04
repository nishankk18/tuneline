package io.github.nishankk18.tuneline.provider

import io.github.nishankk18.tuneline.data.db.PlaylistEntity
import io.github.nishankk18.tuneline.data.db.PlaylistType
import io.github.nishankk18.tuneline.provider.m3u.M3uClient
import io.github.nishankk18.tuneline.provider.stalker.StalkerClient
import io.github.nishankk18.tuneline.provider.xtream.XtreamClient
import okhttp3.OkHttpClient

/** Keeps one client per playlist so sessions (Stalker tokens, Xtream timezone) survive between calls. */
class ProviderFactory(private val http: OkHttpClient) {
    private val cache = HashMap<Long, ProviderClient>()

    @Synchronized
    fun get(playlist: PlaylistEntity): ProviderClient {
        val cached = cache[playlist.id]
        if (cached != null && sameConfig(cached.playlist, playlist)) return cached
        return create(playlist).also { cache[playlist.id] = it }
    }

    @Synchronized
    fun invalidate(playlistId: Long) {
        cache.remove(playlistId)
    }

    fun create(playlist: PlaylistEntity): ProviderClient = when (playlist.type) {
        PlaylistType.STALKER -> StalkerClient(playlist, http)
        PlaylistType.XTREAM -> XtreamClient(playlist, http)
        PlaylistType.M3U -> M3uClient(playlist, http)
    }

    /** Only connection-relevant fields matter; last-channel / sync timestamps change constantly. */
    private fun sameConfig(a: PlaylistEntity, b: PlaylistEntity) =
        a.type == b.type && a.url == b.url && a.username == b.username && a.password == b.password &&
            a.mac == b.mac && a.userAgent == b.userAgent && a.serial == b.serial && a.deviceId == b.deviceId &&
            a.deviceId2 == b.deviceId2 && a.signature == b.signature && a.epgShiftMinutes == b.epgShiftMinutes &&
            a.liveFormat == b.liveFormat
}

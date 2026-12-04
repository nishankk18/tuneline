package io.github.nishankk18.tuneline.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.nishankk18.tuneline.provider.stalker.StalkerIdentity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

enum class DecoderMode { ON, PREFER, OFF }

data class Settings(
    val activePlaylistId: Long? = null,
    val pinHash: String? = null,
    val pinSalt: String? = null,
    val invertZap: Boolean = false,
    val decoderMode: DecoderMode = DecoderMode.ON,
    val epgFutureDays: Int = 2,
    val epgPastDays: Int = 3,
    val minBufferSec: Int = 15,
    val showChannelNumbers: Boolean = true,
    val autoplayOnStart: Boolean = true,
    /** Fill missing movie/series info from TMDB (with [tmdbKey]) and TVmaze. */
    val onlineInfo: Boolean = true,
    val tmdbKey: String? = null,
    /** "playlistId|channelKey" of channels played with the FFmpeg (software) video decoder. */
    val softwareVideoChannels: Set<String> = emptySet(),
    /** Color theme id (see Themes). */
    val themeId: String = "cinema",
    /** Default picture shape for playback (AspectMode name). */
    val defaultAspect: String = "FIT",
    /** Preferred audio language (ISO 639-1); empty = the stream's own default. */
    val audioLanguage: String = "",
    /** Subtitles: "" = the stream's default, "off", or a language code. */
    val subtitleLanguage: String = "",
    val subtitleScale: Float = 1f,

    /** ISO 639-1 codes picked on the Random screen. */
    val randomLanguages: Set<String> = setOf("en", "hi", "te"),
    /** Random leaves out titles marked Watched or Continue (on unless turned off). */
    val randomSkipWatched: Boolean = true,
    /** The last few searches, newest first. */
    val recentSearches: List<String> = emptyList(),
    /** VideoQuality name. */
    val videoQuality: String = "BEST",
    /** Switch the TV's refresh rate to the video's frame rate (auto frame rate). */
    val matchFrameRate: Boolean = false,
) {
    fun softwareVideo(playlistId: Long, channelKey: String) = "$playlistId|$channelKey" in softwareVideoChannels

    val hasPin: Boolean get() = !pinHash.isNullOrEmpty()
}

/** How many recent searches Search keeps. */
const val RECENT_SEARCHES = 10

class SettingsStore(private val context: Context) {
    private object K {
        val activePlaylist = longPreferencesKey("active_playlist")
        val pinHash = stringPreferencesKey("pin_hash")
        val pinSalt = stringPreferencesKey("pin_salt")
        val invertZap = booleanPreferencesKey("invert_zap")
        val decoderMode = stringPreferencesKey("decoder_mode")
        val epgFutureDays = intPreferencesKey("epg_future_days")
        val epgPastDays = intPreferencesKey("epg_past_days")
        val minBufferSec = intPreferencesKey("min_buffer_sec")
        val showNumbers = booleanPreferencesKey("show_numbers")
        val autoplay = booleanPreferencesKey("autoplay")
        val deviceMac = stringPreferencesKey("device_mac")
        val onlineInfo = booleanPreferencesKey("online_info")
        val tmdbKey = stringPreferencesKey("tmdb_key")
        val softwareVideo = stringSetPreferencesKey("software_video_channels")
        val randomLanguages = stringSetPreferencesKey("random_languages")
        val randomSkipWatched = booleanPreferencesKey("random_skip_watched")
        val recentSearches = stringPreferencesKey("recent_searches")
        val theme = stringPreferencesKey("theme")
        val aspect = stringPreferencesKey("default_aspect")
        val audioLang = stringPreferencesKey("audio_language")
        val subLang = stringPreferencesKey("subtitle_language")
        val subScale = androidx.datastore.preferences.core.floatPreferencesKey("subtitle_scale")
        val videoQuality = stringPreferencesKey("video_quality")
        val matchFrameRate = booleanPreferencesKey("match_frame_rate")
        val mvLayout = intPreferencesKey("multiview_layout")
        val mvChannels = stringPreferencesKey("multiview_channels")
    }

    val flow: Flow<Settings> = context.dataStore.data.map { it.toSettings() }

    suspend fun current(): Settings = flow.first()

    private fun Preferences.toSettings() = Settings(
        activePlaylistId = this[K.activePlaylist],
        pinHash = this[K.pinHash],
        pinSalt = this[K.pinSalt],
        invertZap = this[K.invertZap] ?: false,
        decoderMode = this[K.decoderMode]?.let { runCatching { DecoderMode.valueOf(it) }.getOrNull() } ?: DecoderMode.ON,
        epgFutureDays = this[K.epgFutureDays] ?: 2,
        epgPastDays = this[K.epgPastDays] ?: 3,
        minBufferSec = this[K.minBufferSec] ?: 15,
        showChannelNumbers = this[K.showNumbers] ?: true,
        autoplayOnStart = this[K.autoplay] ?: true,
        onlineInfo = this[K.onlineInfo] ?: true,
        tmdbKey = this[K.tmdbKey],
        softwareVideoChannels = this[K.softwareVideo].orEmpty(),
        randomLanguages = this[K.randomLanguages] ?: setOf("en", "hi", "te"),
        randomSkipWatched = this[K.randomSkipWatched] ?: true,
        recentSearches = this[K.recentSearches]?.split('\n')?.filter { it.isNotBlank() }.orEmpty(),
        themeId = this[K.theme] ?: "cinema",
        defaultAspect = this[K.aspect] ?: "FIT",
        audioLanguage = this[K.audioLang].orEmpty(),
        subtitleLanguage = this[K.subLang].orEmpty(),
        subtitleScale = this[K.subScale] ?: 1f,
        videoQuality = this[K.videoQuality] ?: "BEST",
        matchFrameRate = this[K.matchFrameRate] ?: false,
    )

    suspend fun setActivePlaylist(id: Long?) = context.dataStore.edit {
        if (id == null) it.remove(K.activePlaylist) else it[K.activePlaylist] = id
    }

    suspend fun setPin(hash: String?, salt: String?) = context.dataStore.edit {
        if (hash == null || salt == null) {
            it.remove(K.pinHash); it.remove(K.pinSalt)
        } else {
            it[K.pinHash] = hash; it[K.pinSalt] = salt
        }
    }

    suspend fun setInvertZap(v: Boolean) = context.dataStore.edit { it[K.invertZap] = v }
    suspend fun setDecoderMode(v: DecoderMode) = context.dataStore.edit { it[K.decoderMode] = v.name }
    suspend fun setEpgFutureDays(v: Int) = context.dataStore.edit { it[K.epgFutureDays] = v }
    suspend fun setEpgPastDays(v: Int) = context.dataStore.edit { it[K.epgPastDays] = v }
    suspend fun setMinBufferSec(v: Int) = context.dataStore.edit { it[K.minBufferSec] = v }
    suspend fun setShowChannelNumbers(v: Boolean) = context.dataStore.edit { it[K.showNumbers] = v }
    suspend fun setAutoplay(v: Boolean) = context.dataStore.edit { it[K.autoplay] = v }
    suspend fun setSoftwareVideo(playlistId: Long, channelKey: String, on: Boolean) = context.dataStore.edit {
        val id = "$playlistId|$channelKey"
        val current = it[K.softwareVideo].orEmpty()
        it[K.softwareVideo] = if (on) current + id else current - id
    }
    suspend fun setTheme(id: String) = context.dataStore.edit { it[K.theme] = id }
    suspend fun setVideoQuality(name: String) = context.dataStore.edit { it[K.videoQuality] = name }
    suspend fun setMatchFrameRate(v: Boolean) = context.dataStore.edit { it[K.matchFrameRate] = v }
    /**
     * Multi-view for one playlist: 2 or 4 screens and the channel key on each ("" = empty). Kept
     * per playlist so Free TV and the paid provider each remember their own screens. Falls back to
     * the single set saved by earlier versions.
     */
    suspend fun multiView(playlistId: Long): Pair<Int, List<String>> {
        val prefs = context.dataStore.data.first()
        val raw = prefs[stringPreferencesKey("multiview_$playlistId")]
            ?: return (prefs[K.mvLayout] ?: 4) to prefs[K.mvChannels]?.split('\n').orEmpty()
        val lines = raw.split('\n')
        return (lines.first().toIntOrNull() ?: 4) to lines.drop(1)
    }

    suspend fun setMultiView(playlistId: Long, layout: Int, channels: List<String>) = context.dataStore.edit {
        // Keys are stored newline-separated; channel keys never contain line breaks.
        it[stringPreferencesKey("multiview_$playlistId")] = (listOf(layout.toString()) + channels).joinToString("\n")
    }
    suspend fun setDefaultAspect(v: String) = context.dataStore.edit { it[K.aspect] = v }
    suspend fun setAudioLanguage(v: String) = context.dataStore.edit { it[K.audioLang] = v }
    suspend fun setSubtitleLanguage(v: String) = context.dataStore.edit { it[K.subLang] = v }
    suspend fun setSubtitleScale(v: Float) = context.dataStore.edit { it[K.subScale] = v }
    suspend fun setRandomLanguages(codes: Set<String>) = context.dataStore.edit { it[K.randomLanguages] = codes }
    suspend fun setRandomSkipWatched(v: Boolean) = context.dataStore.edit { it[K.randomSkipWatched] = v }

    /** Puts [query] first in the recent searches (once, whatever its case), keeping [RECENT_SEARCHES]. */
    suspend fun addRecentSearch(query: String) = context.dataStore.edit { prefs ->
        val q = query.trim().replace('\n', ' ')
        if (q.length < 2) return@edit
        val old = prefs[K.recentSearches]?.split('\n').orEmpty().filter { it.isNotBlank() }
        prefs[K.recentSearches] = (listOf(q) + old.filterNot { it.equals(q, ignoreCase = true) }).take(RECENT_SEARCHES).joinToString("\n")
    }

    suspend fun clearRecentSearches() = context.dataStore.edit { it.remove(K.recentSearches) }
    suspend fun clearSoftwareVideo() = context.dataStore.edit { it.remove(K.softwareVideo) }
    suspend fun setOnlineInfo(v: Boolean) = context.dataStore.edit { it[K.onlineInfo] = v }
    suspend fun setTmdbKey(v: String?) = context.dataStore.edit {
        val key = v?.trim().orEmpty()
        if (key.isEmpty()) it.remove(K.tmdbKey) else it[K.tmdbKey] = key
    }

    /**
     * This TV's portal MAC. Generated the first time it is needed and then kept for good, so the
     * MAC a provider activates never changes (reinstalling the app makes a new one).
     */
    suspend fun deviceMac(): String {
        var mac = ""
        context.dataStore.edit { prefs ->
            mac = prefs[K.deviceMac] ?: StalkerIdentity.randomMac().also { prefs[K.deviceMac] = it }
        }
        return mac
    }
}

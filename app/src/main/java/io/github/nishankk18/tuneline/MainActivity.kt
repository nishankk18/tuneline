package io.github.nishankk18.tuneline

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import io.github.nishankk18.tuneline.data.db.PlaylistEntity
import io.github.nishankk18.tuneline.data.db.PlaylistType
import io.github.nishankk18.tuneline.provider.stalker.StalkerIdentity
import io.github.nishankk18.tuneline.provider.xtream.XtreamCredentials
import io.github.nishankk18.tuneline.ui.live.TvViewModel
import io.github.nishankk18.tuneline.ui.shell.AppShell
import io.github.nishankk18.tuneline.ui.theme.IptvTheme
import io.github.nishankk18.tuneline.player.AspectMode
import io.github.nishankk18.tuneline.player.DisplayModeSwitcher
import io.github.nishankk18.tuneline.player.PlayStatus
import io.github.nishankk18.tuneline.player.RefreshTarget
import io.github.nishankk18.tuneline.player.VideoQuality
import io.github.nishankk18.tuneline.ui.theme.Palette
import io.github.nishankk18.tuneline.ui.theme.Themes
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: TvViewModel by viewModels()
    private val displayMode by lazy { DisplayModeSwitcher(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Apply the saved theme before the first frame (a tiny local read), then follow changes.
        Palette.theme = Themes.byId(runBlocking { container.settings.current().themeId })
        lifecycleScope.launch {
            container.settings.flow.map { it.themeId }.distinctUntilChanged().collect { Palette.theme = Themes.byId(it) }
        }
        // Saved playback preferences: picture shape, audio/subtitle languages, subtitle size.
        lifecycleScope.launch {
            container.settings.flow
                .map { listOf(it.defaultAspect, it.audioLanguage, it.subtitleLanguage, it.subtitleScale.toString()) }
                .distinctUntilChanged()
                .collect { (aspect, audio, subs, scale) ->
                    container.player.setAspect(AspectMode.entries.firstOrNull { it.name == aspect } ?: AspectMode.FIT)
                    container.player.setLanguageDefaults(audio.ifBlank { null }, subs.ifBlank { null })
                    container.player.setSubtitleScale(scale.toFloatOrNull() ?: 1f)
                }
        }
        lifecycleScope.launch {
            container.settings.flow.map { it.videoQuality }.distinctUntilChanged().collect { q ->
                container.player.setVideoQuality(VideoQuality.entries.firstOrNull { it.name == q } ?: VideoQuality.BEST)
            }
        }
        // Match frame rate: follow what's playing, hold the rate while the next stream starts, and
        // go back to the TV's own rate once nothing has played for a few seconds (not between
        // channels, so zapping doesn't blank the screen twice).
        lifecycleScope.launch {
            val active = setOf(PlayStatus.LOADING, PlayStatus.BUFFERING, PlayStatus.PLAYING, PlayStatus.PAUSED)
            combine(
                container.settings.flow.map { it.matchFrameRate }.distinctUntilChanged(),
                container.player.state.map { st ->
                    val fps = st.contentFps
                    when {
                        st.request == null || st.status !in active -> RefreshTarget.Idle
                        fps != null -> RefreshTarget.Video(fps)
                        else -> RefreshTarget.Hold
                    }
                }.distinctUntilChanged(),
            ) { on, target -> on to target }.collectLatest { (on, target) ->
                when {
                    !on -> displayMode.reset()
                    target is RefreshTarget.Video -> displayMode.match(target.fps)
                    target == RefreshTarget.Idle -> {
                        delay(8_000)
                        displayMode.reset()
                    }
                    else -> Unit
                }
            }
        }
        setContent {
            IptvTheme {
                AppShell(vm, onExit = { finish() })
            }
        }
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /**
     * BACK goes straight to the screens' BackHandlers. Otherwise Compose turns an unhandled BACK
     * into "move focus out of this group" and swallows it — which left overlays open with no
     * focus (channel list, player controls) instead of closing them.
     */
    // TV remotes have no back gesture, and the callback route can't run before Compose takes the key.
    @android.annotation.SuppressLint("RestrictedApi", "GestureBackNavigation")
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK) {
            if (event.action == android.view.KeyEvent.ACTION_UP && !event.isCanceled) onBackPressedDispatcher.onBackPressed()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onStart() {
        super.onStart()
        container.player.onStart()
    }

    override fun onStop() {
        super.onStop()
        container.player.onStop()
        container.parental.lock()
    }

    /**
     * Adds a playlist from a deep link so long URLs can be sent from a computer instead of typed:
     *   adb shell am start -a android.intent.action.VIEW -d "tuneline://add?type=xtream&url=...&username=...&password=..."
     *   adb shell am start -a android.intent.action.VIEW -d "tuneline://add?type=stalker&url=...&mac=00:1A:79:..."
     *   adb shell am start -a android.intent.action.VIEW -d "tuneline://add?type=m3u&url=...&epg=..."
     */
    private fun handleIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        //   adb shell am start -a android.intent.action.VIEW -d "tuneline://settings?tmdb=YOUR_KEY"
        //   adb shell am start -a android.intent.action.VIEW -d "tuneline://settings?theme=gold"
        if (uri.scheme == "tuneline" && uri.host == "settings") {
            intent.data = null
            uri.getQueryParameter("theme")?.let { id ->
                lifecycleScope.launch { container.settings.setTheme(Themes.byId(id).id) }
            }
            uri.getQueryParameter("tmdb")?.let { key ->
                lifecycleScope.launch {
                    container.settings.setTmdbKey(key)
                    container.meta.clear()
                    Toast.makeText(this@MainActivity, if (key.isBlank()) "TMDB key removed" else "TMDB key saved", Toast.LENGTH_LONG).show()
                }
            }
            return
        }
        if (uri.scheme != "tuneline" || uri.host != "add") return
        intent.data = null
        val type = when (uri.getQueryParameter("type")?.lowercase()) {
            "stalker", "mag", "portal" -> PlaylistType.STALKER
            "xtream", "xc" -> PlaylistType.XTREAM
            else -> PlaylistType.M3U
        }
        val rawUrl = uri.getQueryParameter("url")?.trim().orEmpty()
        if (rawUrl.isEmpty()) {
            Toast.makeText(this, "Deep link is missing url=", Toast.LENGTH_LONG).show()
            return
        }
        val playlist = when (type) {
            PlaylistType.XTREAM -> {
                val creds = XtreamCredentials.from(rawUrl, uri.getQueryParameter("username").orEmpty(), uri.getQueryParameter("password").orEmpty())
                PlaylistEntity(name = "", type = type, url = creds.base, username = creds.username, password = creds.password)
            }
            PlaylistType.STALKER -> PlaylistEntity(
                name = "", type = type, url = rawUrl,
                mac = StalkerIdentity.normalizeMac(uri.getQueryParameter("mac").orEmpty()),
                username = uri.getQueryParameter("username").orEmpty(),
                password = uri.getQueryParameter("password").orEmpty(),
            )
            PlaylistType.M3U -> PlaylistEntity(name = "", type = type, url = rawUrl)
        }.let { p ->
            p.copy(
                name = uri.getQueryParameter("name") ?: runCatching { java.net.URI(rawUrl).host }.getOrNull() ?: "Playlist",
                epgUrl = uri.getQueryParameter("epg").orEmpty(),
                userAgent = uri.getQueryParameter("ua").orEmpty(),
            )
        }
        lifecycleScope.launch {
            val id = container.playlists.add(playlist)
            container.sync.refresh(id)
            vm.nav.openSection(io.github.nishankk18.tuneline.ui.shell.Section.TV)
            Toast.makeText(this@MainActivity, "Added ${playlist.name}", Toast.LENGTH_LONG).show()
        }
    }
}

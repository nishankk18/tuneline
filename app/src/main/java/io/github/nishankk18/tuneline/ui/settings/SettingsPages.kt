package io.github.nishankk18.tuneline.ui.settings

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nishankk18.tuneline.AppContainer
import io.github.nishankk18.tuneline.container
import io.github.nishankk18.tuneline.data.db.PlaylistEntity
import io.github.nishankk18.tuneline.data.db.PlaylistType
import io.github.nishankk18.tuneline.provider.AccountInfo
import io.github.nishankk18.tuneline.provider.PlayableStream
import io.github.nishankk18.tuneline.provider.m3u.FreeTv
import io.github.nishankk18.tuneline.ui.components.Panel
import io.github.nishankk18.tuneline.ui.components.TvButton
import io.github.nishankk18.tuneline.ui.components.TvSurface
import io.github.nishankk18.tuneline.ui.shell.Spinner
import io.github.nishankk18.tuneline.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

// ---------------------------------------------------------------- Account

/** The active playlist's account as the provider reports it right now. The password is never shown. */
@Composable
fun AccountPanel(playlist: PlaylistEntity?) {
    val c = LocalContext.current.container
    var reload by remember { mutableIntStateOf(0) }
    val result by produceState<Result<AccountInfo>?>(initialValue = null, playlist?.id, reload) {
        value = null
        value = playlist?.let { p -> runCatching { withTimeout(20_000) { c.providers.get(p).login() } } }
    }
    Column(Modifier.padding(start = 12.dp, end = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TvButton("Check again", { reload++ }, icon = Icons.Default.Refresh)
            if (playlist != null && result == null) {
                Spacer(Modifier.width(14.dp))
                Spinner(size = 22.dp)
                Spacer(Modifier.width(10.dp))
                Text("Asking your provider…", color = Palette.TextDim)
            }
        }
        Spacer(Modifier.height(14.dp))
        if (playlist == null) {
            Text("Add a playlist first.", color = Palette.TextDim)
            return@Column
        }
        val free = FreeTv.isFreeTv(playlist)
        // "Free TV · English, Hindi", not "Free TV · Free TV · English, Hindi".
        val kind = playlistKind(playlist)
        InfoLine("Playlist", if (kind.startsWith(playlist.name)) kind else "${playlist.name} · $kind")
        InfoLine("Server", if (free) "iptv-org (free public channels, no account)" else serverLabel(playlist.url))
        if (playlist.type == PlaylistType.STALKER) InfoLine("MAC address", playlist.mac)
        val r = result ?: return@Column
        r.exceptionOrNull()?.let {
            InfoLine("Status", "Couldn't reach your provider: ${it.message ?: it.javaClass.simpleName}", Palette.Live)
            return@Column
        }
        val a = r.getOrThrow()
        a.username?.let { InfoLine("Username", mask(it)) }
        a.status?.let { InfoLine("Status", it, if (free || it.equals("active", true)) Palette.Success else Palette.Live) }
        InfoLine("Expires", if (free) "Never" else expiryLabel(a))
        if (a.maxConnections != null) {
            InfoLine(
                "Connections",
                (a.activeConnections?.let { "$it in use of " } ?: "Up to ") + "${a.maxConnections} at once" +
                    if (a.maxConnections <= 1) " (multi-view needs 2 or more)" else "",
            )
        }
        a.isTrial?.let { InfoLine("Trial", if (it) "Yes" else "No") }
        a.createdAt?.takeIf { it > 0 }?.let { InfoLine("Account created", date(it)) }
        if (a.formats.isNotEmpty()) InfoLine("Stream formats", a.formats.joinToString(", ") { if (it == "m3u8") "HLS" else it.uppercase() })
        a.serverTimezone?.let { InfoLine("Server time zone", it) }
        a.message?.takeIf { it.isNotBlank() && playlist.type == PlaylistType.XTREAM }?.let { InfoLine("Message from provider", it) }
    }
}

private fun mask(s: String) = if (s.length <= 3) "•••" else s.take(2) + "•".repeat((s.length - 3).coerceAtMost(8)) + s.last()

private fun serverLabel(url: String): String = runCatching {
    val u = java.net.URI(if (url.contains("://")) url else "http://$url")
    u.host + if (u.port > 0) ":${u.port}" else ""
}.getOrNull() ?: "—"

private fun typeLabel(t: PlaylistType) = when (t) {
    PlaylistType.STALKER -> "STB portal"
    PlaylistType.XTREAM -> "Xtream Codes"
    PlaylistType.M3U -> "M3U"
}

/** "Xtream Codes", "STB portal", "M3U", or "Free TV · English, Hindi". */
fun playlistKind(p: PlaylistEntity): String = if (FreeTv.isFreeTv(p)) FreeTv.describe(p) else typeLabel(p.type)

/** Pick Free TV languages; [initial] preselected. [onSave] gets at least one language. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun FreeTvDialog(adding: Boolean, initial: List<FreeTv.Lang>, onDismiss: () -> Unit, onSave: (List<FreeTv.Lang>) -> Unit) {
    var picked by remember { mutableStateOf(initial.toSet()) }
    val first = remember { androidx.compose.ui.focus.FocusRequester() }
    io.github.nishankk18.tuneline.ui.components.OverlayDialog(onDismiss, width = 760.dp) {
        Column {
            Text(if (adding) "Add Free TV" else "Free TV languages", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                "Free channels that broadcasters stream openly, collected by the iptv-org project. No login, and you can " +
                    "play several at once in Multi-view. Some channels go offline or only work in their own country.",
                style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim,
            )
            Spacer(Modifier.height(16.dp))
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FreeTv.LANGUAGES.forEachIndexed { i, lang ->
                    val on = lang in picked
                    io.github.nishankk18.tuneline.ui.components.ToggleChip(
                        lang.name, on,
                        if (i == 0) Modifier.focusRequester(first) else Modifier,
                    ) { picked = if (on) picked - lang else picked + lang }
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TvButton(if (adding) "Add" else "Save", { if (picked.isNotEmpty()) onSave(FreeTv.LANGUAGES.filter { it in picked }) }, primary = true)
                TvButton("Cancel", onDismiss)
                if (picked.isEmpty()) Text("Pick at least one language", color = Palette.Live, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}

private fun date(epochSec: Long): String =
    DateTimeFormatter.ofPattern("d MMM yyyy").format(Instant.ofEpochSecond(epochSec).atZone(ZoneId.systemDefault()))

private fun expiryLabel(a: AccountInfo): String {
    val at = a.expiresAt ?: return a.expires ?: "Unknown"
    if (at <= 0) return "Unlimited"
    val days = (at - System.currentTimeMillis() / 1000) / 86_400
    return date(at) + when {
        days < 0 -> " · expired"
        days == 0L -> " · today"
        else -> " · $days days left"
    }
}

@Composable
private fun InfoLine(label: String, value: String, valueColor: Color = Palette.Text) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, color = Palette.TextDim, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(220.dp))
        Text(value, color = valueColor, style = MaterialTheme.typography.bodyLarge)
    }
}

// ---------------------------------------------------------------- Speed test

class SpeedResult(val mbps: Double, val latencyMs: Long?, val note: String? = null)

/**
 * Measures download speed for a fixed time: the internet (Cloudflare's speed test files) and the
 * provider (a movie file from your catalog, or a live channel when there are no movies).
 */
object SpeedTest {
    private const val CF = "https://speed.cloudflare.com/__down?bytes="

    suspend fun latency(http: OkHttpClient, url: String, headers: Map<String, String> = emptyMap()): Long? = withContext(Dispatchers.IO) {
        (1..3).mapNotNull {
            runCatching {
                val t0 = SystemClock.elapsedRealtime()
                http.newCall(request(url, headers)).execute().use { it.code }
                SystemClock.elapsedRealtime() - t0
            }.getOrNull()
        }.minOrNull()
    }

    /**
     * Megabits per second over [seconds]; [onProgress] gets running values on the main thread.
     * With [repeat], the file is fetched again until the time is up (for servers that cap file size).
     */
    suspend fun download(
        http: OkHttpClient,
        url: String,
        headers: Map<String, String>,
        seconds: Int,
        repeat: Boolean = false,
        onProgress: (Double) -> Unit,
    ): Double = withContext(Dispatchers.IO) {
        val client = http.newBuilder().readTimeout(10, TimeUnit.SECONDS).callTimeout(seconds + 20L, TimeUnit.SECONDS).build()
        val buf = ByteArray(64 * 1024)
        val t0 = SystemClock.elapsedRealtime()
        val deadline = t0 + seconds * 1000L
        var bytes = 0L
        var lastReport = t0
        do {
            client.newCall(request(url, headers)).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("the server answered HTTP ${resp.code}")
                val input = resp.body.byteStream()
                while (true) {
                    ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    bytes += n
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastReport >= 300) {
                        lastReport = now
                        val v = bytes * 8.0 / (now - t0).coerceAtLeast(1) / 1000.0
                        withContext(Dispatchers.Main) { onProgress(v) }
                    }
                    if (now >= deadline) break
                }
            }
        } while (repeat && SystemClock.elapsedRealtime() < deadline)
        bytes * 8.0 / (SystemClock.elapsedRealtime() - t0).coerceAtLeast(1) / 1000.0
    }

    suspend fun internet(http: OkHttpClient, onProgress: (Double) -> Unit): SpeedResult {
        val ping = latency(http, CF + "0")
        // Cloudflare refuses single files of 100 MB or more, so fetch 25 MB pieces back to back.
        val mbps = download(http, CF + 25_000_000, emptyMap(), seconds = 8, repeat = true, onProgress = onProgress)
        return SpeedResult(mbps, ping)
    }

    suspend fun provider(c: AppContainer, p: PlaylistEntity, onProgress: (Double) -> Unit): SpeedResult {
        val client = c.providers.get(p)
        val t0 = SystemClock.elapsedRealtime()
        runCatching { withTimeout(15_000) { client.login() } }
        val response = SystemClock.elapsedRealtime() - t0
        val (stream, note) = sample(c, p) ?: throw IOException("there's nothing in your playlist to test with")
        val mbps = download(c.http, stream.url, stream.headers, seconds = 8, onProgress = onProgress)
        return SpeedResult(mbps, response, note)
    }

    /** A movie downloads as fast as the server can send; a live channel only at its own bitrate. */
    private suspend fun sample(c: AppContainer, p: PlaylistEntity): Pair<PlayableStream, String>? {
        val client = c.providers.get(p)
        if (!client.vodIsPaged) {
            c.db.vod().latest(p.id)?.let { v -> runCatching { client.resolveVod(v) }.getOrNull()?.let { return it to "Tested with a movie file" } }
        }
        c.db.channels().first(p.id)?.let { ch ->
            runCatching { client.resolveLive(ch) }.getOrNull()?.let { return it to "Tested with a live channel, so it shows that channel's bitrate rather than the top speed" }
        }
        return null
    }

    private fun request(url: String, headers: Map<String, String>) =
        Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()

    fun verdict(mbps: Double): String = when {
        mbps >= 25 -> "Enough for 4K"
        mbps >= 12 -> "Good for Full HD (1080p)"
        mbps >= 6 -> "OK for HD (720p)"
        mbps >= 3 -> "SD only; HD may buffer"
        else -> "Too slow for smooth video"
    }
}

@Composable
fun SpeedTestPanel(playlist: PlaylistEntity?) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var stage by remember { mutableStateOf<String?>(null) }
    var internet by remember { mutableStateOf<SpeedResult?>(null) }
    var provider by remember { mutableStateOf<SpeedResult?>(null) }
    var liveInternet by remember { mutableStateOf<Double?>(null) }
    var liveProvider by remember { mutableStateOf<Double?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val running = job?.isActive == true && stage != null

    fun start() {
        job = scope.launch {
            error = null
            internet = null; provider = null; liveInternet = null; liveProvider = null
            try {
                stage = "Testing your internet speed…"
                internet = runCatching { SpeedTest.internet(c.http) { liveInternet = it } }
                    .onFailure { error = "Internet test failed: ${it.message}" }.getOrNull()
                if (playlist != null) {
                    stage = "Testing your provider's server…"
                    provider = runCatching { SpeedTest.provider(c, playlist) { liveProvider = it } }
                        .onFailure { error = "Provider test failed: ${it.message}" }.getOrNull()
                }
            } finally {
                stage = null
            }
        }
    }

    Column(Modifier.padding(start = 12.dp, end = 12.dp)) {
        Text(
            "Checks your internet speed, then how fast your provider's server sends video. Each part takes about 10 seconds.",
            color = Palette.TextDim, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.widthIn(max = 640.dp),
        )
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TvButton(
                when {
                    running -> "Stop"
                    internet != null || provider != null -> "Run again"
                    else -> "Run speed test"
                },
                { if (running) { job?.cancel(); stage = null } else start() },
                icon = Icons.Default.Speed,
                primary = true,
            )
            stage?.let {
                Spacer(Modifier.width(14.dp))
                Spinner(size = 22.dp)
                Spacer(Modifier.width(10.dp))
                Text(it, color = Palette.TextDim)
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ResultCard("Internet", internet, liveInternet, internet?.latencyMs?.let { "Latency $it ms" })
            ResultCard("Your provider", provider, liveProvider, provider?.latencyMs?.let { "Server response $it ms" })
        }
        provider?.note?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = Palette.TextFaint, style = MaterialTheme.typography.bodySmall)
        }
        val slowest = listOfNotNull(internet?.mbps, provider?.mbps).minOrNull()
        if (slowest != null && !running) {
            Spacer(Modifier.height(14.dp))
            Text(
                "${SpeedTest.verdict(slowest)}" + if (provider != null && internet != null && provider!!.mbps < internet!!.mbps * 0.5) ". Your provider is the slower link." else "",
                style = MaterialTheme.typography.titleMedium,
            )
        }
        error?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, color = Palette.Live, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ResultCard(title: String, result: SpeedResult?, live: Double?, sub: String?) {
    Panel(Modifier.width(260.dp)) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Text(title, color = Palette.TextDim, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            val value = result?.mbps ?: live
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value?.let { if (it >= 10) "%.0f".format(it) else "%.1f".format(it) } ?: "—", fontSize = 40.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(6.dp))
                Text("Mbps", color = Palette.TextDim, modifier = Modifier.padding(bottom = 8.dp))
            }
            Text(sub ?: " ", color = Palette.TextFaint, style = MaterialTheme.typography.bodySmall)
        }
    }
}

// ---------------------------------------------------------------- Remote control

private val REMOTE_GUIDE: List<Pair<String, List<Pair<String, String>>>> = listOf(
    "Live TV" to listOf(
        "▲ ▼" to "Change channel (flip the direction in Player settings)",
        "OK" to "Channel list (Favorites, Recently watched, Most watched, then groups)",
        "Hold OK" to "Channel options: favorite, catch-up, audio, subtitles, multi-view, video decoder",
        "◀" to "Menu",
        "▶" to "This channel's schedule and catch-up",
        "0–9" to "Go to a channel number (remotes with number keys)",
        "BACK" to "Close what's open; press twice to exit",
    ),
    "TV Guide" to listOf(
        "Arrows" to "Move around; ◀ ▶ move through time",
        "OK" to "Watch now, or play a past show from catch-up",
        "Hold OK or MENU" to "Options, including Channel groups",
        "⏪ ⏩" to "Jump 3 hours back or ahead",
    ),
    "Movies and Series" to listOf(
        "◀ ▶" to "Categories ◀ and posters ▶",
        "OK" to "Open; Add to favorites is on the movie or series page",
        "Hold OK 3 s" to "Add to or remove from Watch later (a ring fills; let go early to cancel)",
        "In Continue watching" to "Hold OK 3 s to remove a title",
    ),
    "Player" to listOf(
        "OK" to "Show the controls",
        "◀ ▶" to "Move along the timeline: a tap is 10 seconds, hold to go faster; the video jumps when you let go",
        "⏪ ⏩" to "The same in 30-second steps",
        "▲ from the buttons" to "Focus the timeline: ◀ ▶ move, OK jumps (or pauses), ▼ back to the buttons",
        "BACK while moving" to "Cancel and stay where you were",
        "⏯" to "Pause or play",
        "MENU or hold OK" to "Audio, subtitles, sync, quality and more",
        "OK on Up next" to "Skip the credits and start the next episode",
        "BACK" to "Hide the controls, then leave",
    ),
    "Multi-view" to listOf(
        "Arrows" to "Move between screens; the sound follows the selected one",
        "OK" to "That screen's buttons: change channel, layout, pause, mute, close",
        "BACK" to "Hide the buttons, then leave multi-view",
    ),
    "Typing" to listOf(
        "OK" to "Start typing in a box",
        "▲ ▼" to "Previous or next box",
        "Phone" to "The Google TV app on your phone works as a keyboard",
    ),
)

/** Read-only guide; rows are focusable so the remote can scroll through it. */
fun androidx.compose.foundation.lazy.LazyListScope.remoteGuideItems() {
    REMOTE_GUIDE.forEach { (section, rows) ->
        item(key = "remote-$section") {
            Text(section, style = MaterialTheme.typography.titleMedium, color = Palette.TextDim, modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 4.dp))
        }
        rows.forEach { (key, action) ->
            item(key = "remote-$section-$key") { KeyRow(key, action) }
        }
    }
}

@Composable
private fun KeyRow(key: String, action: String) {
    TvSurface(onClick = {}, modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(150.dp)) {
                Box(Modifier.clip(RoundedCornerShape(6.dp)).background(Palette.SurfaceHigh).padding(horizontal = 10.dp, vertical = 3.dp)) {
                    Text(key, style = MaterialTheme.typography.labelLarge)
                }
            }
            Text(action, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

package io.github.nishankk18.tuneline.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nishankk18.tuneline.container
import io.github.nishankk18.tuneline.data.db.PlaylistEntity
import io.github.nishankk18.tuneline.data.db.PlaylistType
import io.github.nishankk18.tuneline.provider.stalker.StalkerIdentity
import io.github.nishankk18.tuneline.provider.xtream.XtreamCredentials
import io.github.nishankk18.tuneline.ui.components.ConfirmDialog
import io.github.nishankk18.tuneline.ui.components.TvButton
import io.github.nishankk18.tuneline.ui.components.TvSurface
import io.github.nishankk18.tuneline.ui.components.TvTextField
import io.github.nishankk18.tuneline.ui.shell.Navigator
import io.github.nishankk18.tuneline.ui.shell.Spinner
import io.github.nishankk18.tuneline.ui.theme.Palette
import io.github.nishankk18.tuneline.ui.theme.Safe
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/** Add or edit a provider. New playlists are test-connected before saving. */
@Composable
fun PlaylistEditScreen(playlistId: Long?, firstRun: Boolean, nav: Navigator) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    var existing by remember { mutableStateOf<PlaylistEntity?>(null) }
    var loaded by remember { mutableStateOf(playlistId == null) }

    var type by remember { mutableStateOf(PlaylistType.XTREAM) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    // Filled with this TV's saved MAC below, so the one shown to the provider is the one used.
    var mac by remember { mutableStateOf("") }
    var epgUrl by remember { mutableStateOf("") }
    var userAgent by remember { mutableStateOf("") }
    var serial by remember { mutableStateOf("") }
    var deviceId by remember { mutableStateOf("") }
    var deviceId2 by remember { mutableStateOf("") }
    var signature by remember { mutableStateOf("") }
    var epgShift by remember { mutableStateOf("0") }
    var liveFormat by remember { mutableStateOf("ts") }
    var advanced by remember { mutableStateOf(false) }

    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var offerSaveAnyway by remember { mutableStateOf(false) }
    val firstField = remember { FocusRequester() }

    // The welcome form can only be left once a playlist exists (it's the only way into the app).
    val saved by remember { c.playlists.playlists }.collectAsStateWithLifecycle(initialValue = emptyList())
    val canLeave = !firstRun || existing != null || saved.isNotEmpty()
    BackHandler(enabled = canLeave) { nav.pop() }

    LaunchedEffect(playlistId) {
        val deviceMac = c.settings.deviceMac()
        if (playlistId == null) mac = deviceMac
        if (playlistId != null) {
            c.playlists.get(playlistId)?.let { p ->
                existing = p
                type = p.type; name = p.name; url = p.url; username = p.username; password = p.password
                mac = p.mac.ifBlank { deviceMac }; epgUrl = p.epgUrl; userAgent = p.userAgent; serial = p.serial
                deviceId = p.deviceId; deviceId2 = p.deviceId2; signature = p.signature
                epgShift = (p.epgShiftMinutes / 60.0).let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }
                liveFormat = p.liveFormat
            }
            loaded = true
        }
        runCatching { firstField.requestFocus() }
    }

    fun build(): PlaylistEntity? {
        val u = url.trim()
        if (u.isEmpty()) { error = "Enter the ${urlLabel(type).replaceFirstChar { it.lowercase() }}"; return null }
        var user = username.trim()
        var pass = password.trim()
        if (type == PlaylistType.XTREAM) {
            val creds = XtreamCredentials.from(u, user, pass)
            user = creds.username; pass = creds.password
            if (user.isEmpty() || pass.isEmpty()) { error = "Enter the username and password"; return null }
        }
        if (type == PlaylistType.STALKER && !StalkerIdentity.isValidMac(mac)) {
            error = "MAC address should look like 00:1A:79:12:34:56"; return null
        }
        val shiftMin = ((epgShift.trim().replace(',', '.').toDoubleOrNull() ?: 0.0) * 60).toInt()
        val base = existing ?: PlaylistEntity(name = "", type = type, url = "")
        return base.copy(
            name = name.trim().ifEmpty { defaultName(type, u) },
            type = type,
            url = if (type == PlaylistType.XTREAM) XtreamCredentials.from(u, user, pass).base else u,
            username = user,
            password = pass,
            mac = if (type == PlaylistType.STALKER) StalkerIdentity.normalizeMac(mac) else "",
            epgUrl = epgUrl.trim(),
            userAgent = userAgent.trim(),
            serial = serial.trim(),
            deviceId = deviceId.trim(),
            deviceId2 = deviceId2.trim(),
            signature = signature.trim(),
            epgShiftMinutes = shiftMin,
            liveFormat = liveFormat,
        )
    }

    /** [verified]: the connection test passed. An unverified new playlist doesn't replace the active one. */
    fun persist(p: PlaylistEntity, verified: Boolean) {
        scope.launch {
            if (existing == null) {
                val id = c.playlists.add(p, activate = verified)
                c.sync.refresh(id)
            } else {
                c.playlists.update(p)
                c.sync.refresh(p.id)
            }
            nav.pop()
        }
    }

    fun save(skipTest: Boolean = false) {
        error = null
        offerSaveAnyway = false
        val p = build() ?: return
        if (skipTest) { persist(p, verified = false); return }
        busy = true
        scope.launch {
            try {
                withTimeout(30_000) { c.providers.create(p).login() }
                persist(p, verified = true)
            } catch (e: Exception) {
                error = "Couldn't connect: ${e.message ?: e.javaClass.simpleName}"
                offerSaveAnyway = true
            } finally {
                busy = false
            }
        }
    }

    if (!loaded) return

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = Safe.H + 40.dp, vertical = Safe.V),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(
                when {
                    existing != null -> "Edit playlist"
                    firstRun -> "Welcome — add your IPTV provider"
                    else -> "Add playlist"
                },
                style = MaterialTheme.typography.headlineMedium,
            )
            if (firstRun && existing == null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Use an STB portal (URL + MAC), an Xtream Codes login, or an M3U link. " +
                        "Tip: the Google TV app on your phone gives you a keyboard for typing long URLs.",
                    color = Palette.TextDim,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PlaylistType.entries.forEach { t ->
                    TvSurface(
                        onClick = { type = t; error = null },
                        selected = type == t,
                        container = Palette.Surface,
                        shape = RoundedCornerShape(12.dp),
                        // Start on the selected type so OK doesn't silently switch it.
                        modifier = Modifier.width(250.dp).then(if (t == type) Modifier.focusRequester(firstField) else Modifier),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(typeTitle(t), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                if (type == t) androidx.tv.material3.Icon(Icons.Default.Check, null, tint = Palette.Primary)
                            }
                            Text(typeHint(t), style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                        }
                    }
                }
            }
        }
        if (type == PlaylistType.STALKER) item { DeviceInfoCard(StalkerIdentity.normalizeMac(mac), Modifier.width(620.dp)) }
        item { TvTextField(name, { name = it }, "Name", placeholder = defaultName(type, url.ifBlank { "my provider" }), modifier = Modifier.width(620.dp)) }
        item {
            TvTextField(
                url, { v ->
                    url = v
                    // Pasted an Xtream M3U link? Lift the credentials out of it.
                    if (type == PlaylistType.XTREAM && v.contains("username=")) {
                        val creds = XtreamCredentials.from(v, "", "")
                        if (creds.username.isNotEmpty()) { username = creds.username; password = creds.password }
                    }
                },
                urlLabel(type),
                placeholder = when (type) {
                    PlaylistType.STALKER -> "http://portal.example.com:8080/c/"
                    PlaylistType.XTREAM -> "http://server.example.com:8080"
                    PlaylistType.M3U -> "http://example.com/playlist.m3u"
                },
                keyboardType = KeyboardType.Uri,
                modifier = Modifier.width(620.dp),
            )
        }
        when (type) {
            PlaylistType.STALKER -> item {
                TvTextField(mac, { mac = it.uppercase() }, "MAC address", placeholder = "00:1A:79:XX:XX:XX", modifier = Modifier.width(320.dp))
            }
            PlaylistType.XTREAM -> item {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TvTextField(username, { username = it }, "Username", modifier = Modifier.width(300.dp))
                    TvTextField(password, { password = it }, "Password", password = true, modifier = Modifier.width(300.dp))
                }
            }
            PlaylistType.M3U -> item {
                TvTextField(epgUrl, { epgUrl = it }, "EPG (XMLTV) URL — optional", placeholder = "Leave empty to use the one in the playlist", keyboardType = KeyboardType.Uri, modifier = Modifier.width(620.dp))
            }
        }
        item {
            TvButton(
                if (advanced) "Hide advanced options" else "Advanced options",
                { advanced = !advanced },
                icon = if (advanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            )
        }
        if (advanced) {
            if (type != PlaylistType.M3U) item {
                TvTextField(epgUrl, { epgUrl = it }, "EPG (XMLTV) URL override", placeholder = "Leave empty to use the provider's guide", keyboardType = KeyboardType.Uri, modifier = Modifier.width(620.dp))
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TvTextField(epgShift, { epgShift = it }, "EPG time shift (hours)", keyboardType = KeyboardType.Number, modifier = Modifier.width(220.dp))
                    TvTextField(userAgent, { userAgent = it }, "User-Agent override", placeholder = "Default", modifier = Modifier.width(380.dp))
                }
            }
            if (type == PlaylistType.XTREAM) item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Live stream format", color = Palette.TextDim, modifier = Modifier.width(180.dp))
                    listOf("ts" to "MPEG-TS (default)", "m3u8" to "HLS").forEach { (v, label) ->
                        TvSurface(onClick = { liveFormat = v }, selected = liveFormat == v, container = Palette.Surface) {
                            Text(label, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                        }
                    }
                }
            }
            if (type == PlaylistType.STALKER) {
                item {
                    Text(
                        "Only fill these if your provider bound the MAC to specific device values (as in STB Emulator's profile settings). " +
                            "Login/password are only needed for portals that ask for them.",
                        color = Palette.TextFaint, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(620.dp),
                    )
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        TvTextField(serial, { serial = it }, "Serial number", placeholder = "Auto", modifier = Modifier.width(300.dp))
                        TvTextField(signature, { signature = it }, "Signature", placeholder = "Auto", modifier = Modifier.width(300.dp))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        TvTextField(deviceId, { deviceId = it }, "Device ID", placeholder = "Auto", modifier = Modifier.width(300.dp))
                        TvTextField(deviceId2, { deviceId2 = it }, "Device ID 2", placeholder = "Auto", modifier = Modifier.width(300.dp))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        TvTextField(username, { username = it }, "Portal login (optional)", modifier = Modifier.width(300.dp))
                        TvTextField(password, { password = it }, "Portal password (optional)", password = true, modifier = Modifier.width(300.dp))
                    }
                }
            }
        }
        error?.let { item { Text(it, color = Palette.Live, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(620.dp)) } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                TvButton(if (existing == null) "Connect & save" else "Save", { if (!busy) save() }, primary = true)
                if (offerSaveAnyway) TvButton("Save anyway", { save(skipTest = true) })
                if (canLeave) TvButton("Cancel", { nav.pop() })
                if (busy) {
                    Spinner(size = 26.dp)
                    Text("Connecting…", color = Palette.TextDim)
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

private fun typeTitle(t: PlaylistType) = when (t) {
    PlaylistType.STALKER -> "STB portal"
    PlaylistType.XTREAM -> "Xtream Codes"
    PlaylistType.M3U -> "M3U playlist"
}

private fun typeHint(t: PlaylistType) = when (t) {
    PlaylistType.STALKER -> "Portal URL + MAC (like STB Emulator)"
    PlaylistType.XTREAM -> "Server, username, password"
    PlaylistType.M3U -> "Playlist link + optional EPG"
}

private fun urlLabel(t: PlaylistType) = when (t) {
    PlaylistType.STALKER -> "Portal URL"
    PlaylistType.XTREAM -> "Server URL"
    PlaylistType.M3U -> "Playlist URL"
}

private fun defaultName(t: PlaylistType, url: String): String {
    val host = runCatching { java.net.URI(if (url.contains("://")) url else "http://$url").host }.getOrNull()
    return host?.removePrefix("www.") ?: typeTitle(t)
}

@Composable
fun DeletePlaylistDialog(p: PlaylistEntity, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = "Log out of ${p.name}?",
        message = "This removes its login, channels, guide, favorites and watch history from this TV. You can add it again any time.",
        confirm = "Log out",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}


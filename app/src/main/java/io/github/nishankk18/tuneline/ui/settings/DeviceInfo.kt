package io.github.nishankk18.tuneline.ui.settings

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nishankk18.tuneline.container
import io.github.nishankk18.tuneline.provider.stalker.StalkerIdentity
import io.github.nishankk18.tuneline.ui.components.Panel
import io.github.nishankk18.tuneline.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Inet4Address
import java.util.concurrent.TimeUnit

/**
 * What an STB provider asks for when activating a box: the MAC first, then the values a MAG
 * derives from it, plus this TV's network addresses (some providers lock a line to an IP).
 */
@Composable
fun DeviceInfoCard(mac: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val http = context.container.http
    val identity = remember(mac) { if (StalkerIdentity.isValidMac(mac)) StalkerIdentity.derive(mac) else null }
    val local = remember { localNetwork(context) }
    var publicIp by remember { mutableStateOf(lastPublicIp) }
    LaunchedEffect(Unit) {
        if (publicIp == null) publicIp = fetchPublicIp(http) ?: "Unavailable"
    }

    Panel(modifier) {
        Column(Modifier.padding(horizontal = 22.dp, vertical = 18.dp)) {
            Text("Device info", style = MaterialTheme.typography.titleMedium)
            Text(
                "Give these to your provider so they can activate this TV.",
                style = MaterialTheme.typography.bodySmall, color = Palette.TextDim,
            )
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("MAC address")
                Text(
                    identity?.mac ?: mac.ifBlank { "—" },
                    fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace,
                    color = if (identity != null) Palette.Accent else Palette.Warning,
                )
            }
            if (identity == null && mac.isNotBlank()) {
                Text("Not a complete MAC yet — it should look like 00:1A:79:12:34:56", fontSize = 12.sp, color = Palette.Warning)
            }
            Spacer(Modifier.height(6.dp))
            InfoRow("Serial number", identity?.serial ?: "—", mono = true)
            InfoRow("Device model", StalkerIdentity.MODEL)
            InfoRow("Local IP", local ?: "Not connected")
            InfoRow("Public IP", publicIp ?: "Checking…")
            InfoRow("Device ID", identity?.deviceId ?: "—", mono = true, small = true)
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, color = Palette.TextDim, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(150.dp))
}

@Composable
private fun InfoRow(label: String, value: String, mono: Boolean = false, small: Boolean = false) {
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(label)
        Text(
            value,
            fontSize = if (small) 11.sp else 16.sp,
            fontFamily = if (mono) FontFamily.Monospace else null,
            color = Palette.Text,
        )
    }
}

/** "192.168.1.23 (Wi-Fi)", preferring IPv4. */
private fun localNetwork(context: Context): String? {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
    val network = cm.activeNetwork ?: return null
    val addresses = cm.getLinkProperties(network)?.linkAddresses?.map { it.address }
        ?.filter { !it.isLoopbackAddress && !it.isLinkLocalAddress }.orEmpty()
    val ip = (addresses.firstOrNull { it is Inet4Address } ?: addresses.firstOrNull())?.hostAddress ?: return null
    val caps = cm.getNetworkCapabilities(network)
    val kind = when {
        caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> "Ethernet"
        caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "Wi-Fi"
        else -> null
    }
    return if (kind != null) "$ip ($kind)" else ip
}

/** Remembered for the session so reopening the card doesn't look it up again. */
private var lastPublicIp: String? = null

private val IP_TEXT = Regex("[0-9A-Fa-f:.]{3,45}")

/** The address the provider's server sees, from a plain-text "what is my IP" service. */
private suspend fun fetchPublicIp(http: OkHttpClient): String? = withContext(Dispatchers.IO) {
    runCatching {
        val client = http.newBuilder().callTimeout(6, TimeUnit.SECONDS).build()
        client.newCall(Request.Builder().url("https://api.ipify.org").build()).execute().use { r ->
            r.body.string().trim().takeIf { r.isSuccessful && IP_TEXT.matches(it) }
        }
    }.getOrNull()?.also { lastPublicIp = it }
}

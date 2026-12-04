package io.github.nishankk18.tuneline.core.net

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Browser-like default UA; many panels reject OkHttp's default. */
const val DEFAULT_USER_AGENT = "Mozilla/5.0 (Linux; Android 12; Google TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"

fun buildHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .followRedirects(true)
    .followSslRedirects(true)
    .retryOnConnectionFailure(true)
    .build()

class HttpException(val code: Int, message: String) : IOException(message)

/** Executes the call on OkHttp's dispatcher and suspends until the response headers arrive. */
suspend fun OkHttpClient.await(request: Request): Response = suspendCancellableCoroutine { cont ->
    val call = newCall(request)
    cont.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            cont.resume(response)
        }
    })
}

/** Fetches [url] and returns the body as a string, throwing [HttpException] on non-2xx. */
suspend fun OkHttpClient.getString(url: String, headers: Map<String, String> = emptyMap()): String {
    val req = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
    await(req).use { resp ->
        val body = resp.body.string()
        if (!resp.isSuccessful) throw HttpException(resp.code, "HTTP ${resp.code} for ${req.url.redactedForLog()}")
        return body
    }
}

/** Hides credentials when a URL ends up in an error message. */
fun okhttp3.HttpUrl.redactedForLog(): String = newBuilder().apply {
    listOf("password", "username", "token", "mac").forEach { if (queryParameter(it) != null) setQueryParameter(it, "***") }
}.build().toString()

/** Parses "Name: value" lines into a header map. */
fun parseHeaderLines(lines: String?): Map<String, String> =
    lines?.lineSequence()?.mapNotNull { line ->
        val i = line.indexOf(':')
        if (i <= 0) null else line.substring(0, i).trim() to line.substring(i + 1).trim()
    }?.toMap().orEmpty()

fun Map<String, String>.toHeaderLines(): String? =
    if (isEmpty()) null else entries.joinToString("\n") { "${it.key}: ${it.value}" }

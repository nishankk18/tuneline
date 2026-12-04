package io.github.nishankk18.tuneline.provider

import io.github.nishankk18.tuneline.data.db.CategoryEntity
import io.github.nishankk18.tuneline.data.db.ChannelEntity
import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.data.db.EpisodeEntity
import io.github.nishankk18.tuneline.data.db.SeriesEntity
import io.github.nishankk18.tuneline.data.db.VodEntity
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/** In-process fake HTTP server: routes requests to a handler without opening sockets. */
class FakeServer(private val handler: (Request) -> Pair<Int, String>) : Interceptor {
    val requests = mutableListOf<Request>()

    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        requests += req
        val (code, body) = handler(req)
        return Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("fake")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
    }

    fun client(): OkHttpClient = OkHttpClient.Builder().addInterceptor(this).build()
}

class RecordingSink : CatalogSink {
    val categories = mutableMapOf<ContentType, List<CategoryEntity>>()
    val channels = mutableListOf<ChannelEntity>()
    val vods = mutableListOf<VodEntity>()
    val series = mutableListOf<SeriesEntity>()
    val episodes = mutableListOf<EpisodeEntity>()
    override suspend fun categories(type: ContentType, items: List<CategoryEntity>) { categories[type] = items }
    override suspend fun channels(batch: List<ChannelEntity>) { channels += batch }
    override suspend fun vods(batch: List<VodEntity>) { vods += batch }
    override suspend fun series(batch: List<SeriesEntity>) { series += batch }
    override suspend fun episodes(batch: List<EpisodeEntity>) { episodes += batch }
}

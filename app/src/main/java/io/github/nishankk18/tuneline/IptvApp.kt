package io.github.nishankk18.tuneline

import android.app.Application
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import io.github.nishankk18.tuneline.data.sync.EpgRefreshWorker
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class IptvApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.appScope.launch {
            val s = container.settings.current()
            container.player.decoderMode = s.decoderMode
            container.player.minBufferSec = s.minBufferSec
        }
        scheduleEpgRefresh()
    }

    private fun scheduleEpgRefresh() {
        val request = PeriodicWorkRequestBuilder<EpgRefreshWorker>(12, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("epg-refresh", ExistingPeriodicWorkPolicy.KEEP, request)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { container.http })) }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.15).build() }
            .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(256L * 1024 * 1024).build() }
            .crossfade(false)
            .apply { if (BuildConfig.DEBUG) logger(coil3.util.DebugLogger()) }
            .build()
}

val android.content.Context.container: AppContainer get() = (applicationContext as IptvApp).container

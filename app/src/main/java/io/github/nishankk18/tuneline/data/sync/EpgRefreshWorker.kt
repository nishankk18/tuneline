package io.github.nishankk18.tuneline.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.nishankk18.tuneline.container

/** Refreshes the active playlist's TV guide in the background every 12 hours. */
class EpgRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext.container
        val id = c.settings.current().activePlaylistId ?: return Result.success()
        c.sync.run(id, catalog = false, epg = true)
        c.db.programmes().deleteEndedBefore(System.currentTimeMillis() / 1000 - 8 * 86_400L)
        return Result.success()
    }
}

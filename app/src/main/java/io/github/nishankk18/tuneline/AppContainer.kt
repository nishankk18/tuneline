package io.github.nishankk18.tuneline

import android.content.Context
import android.util.Xml
import io.github.nishankk18.tuneline.core.net.buildHttpClient
import io.github.nishankk18.tuneline.data.db.AppDatabase
import io.github.nishankk18.tuneline.data.prefs.SettingsStore
import io.github.nishankk18.tuneline.data.repo.CategoryFlagsRepository
import io.github.nishankk18.tuneline.data.repo.LiveRepository
import io.github.nishankk18.tuneline.data.repo.ParentalControl
import io.github.nishankk18.tuneline.data.repo.PlaylistRepository
import io.github.nishankk18.tuneline.data.repo.VodRepository
import io.github.nishankk18.tuneline.data.sync.SyncManager
import io.github.nishankk18.tuneline.player.PlayerController
import io.github.nishankk18.tuneline.provider.ProviderFactory
import io.github.nishankk18.tuneline.provider.epg.XmltvImporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.map

/** Hand-wired dependencies; one instance per process, owned by [IptvApp]. */
class AppContainer(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val http = buildHttpClient()
    val db = AppDatabase.build(context)
    val settings = SettingsStore(context)
    val providers = ProviderFactory(http)
    val xmltv = XmltvImporter(http) { Xml.newPullParser() }
    val sync = SyncManager(db, providers, settings, xmltv, appScope)
    val playlists = PlaylistRepository(db, settings, providers)
    val live = LiveRepository(db, providers)
    val vod = VodRepository(db, providers)
    val meta = io.github.nishankk18.tuneline.data.meta.MetadataService(http, settings)
    val random = io.github.nishankk18.tuneline.data.repo.RandomPicks(db, meta)
    val flags = CategoryFlagsRepository(db)
    val parental = ParentalControl(settings)
    val player = PlayerController(context, http, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
    val stats = io.github.nishankk18.tuneline.data.repo.WatchStats(db, appScope).also { s ->
        s.start()
        // The main player counts while it's actually playing.
        s.follow("main", player.state.map { st -> st.request?.stats?.takeIf { st.status == io.github.nishankk18.tuneline.player.PlayStatus.PLAYING } })
    }
}

<div align="center">

<img src="docs/images/icon.svg" width="112" alt="Tuneline logo">

# Tuneline

### The open-source IPTV player for Google TV

**Live TV, a full TV guide, catch-up, movies and series — with your STB portal, Xtream Codes or M3U playlist. No ads, no tracking.**

[![Stars](https://img.shields.io/github/stars/nishankk18/tuneline?style=flat-square&logo=github&color=E8173D)](https://github.com/nishankk18/tuneline/stargazers)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue?style=flat-square)](LICENSE)
[![CI](https://img.shields.io/github/actions/workflow/status/nishankk18/tuneline/ci.yml?branch=main&style=flat-square&label=CI)](https://github.com/nishankk18/tuneline/actions/workflows/ci.yml)
[![Last commit](https://img.shields.io/github/last-commit/nishankk18/tuneline?style=flat-square)](https://github.com/nishankk18/tuneline/commits/main)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.3-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Android TV](https://img.shields.io/badge/Android%20TV%20%2F%20Google%20TV-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#quick-start)
[![PRs welcome](https://img.shields.io/badge/PRs-welcome-brightgreen?style=flat-square)](CONTRIBUTING.md)

**[Quick start](#quick-start)** · **[Features](#features)** · **[Screenshots](#screenshots)** · **[Compare](#how-it-compares)** · **[Roadmap](#roadmap)** · **[Report a bug](https://github.com/nishankk18/tuneline/issues/new?template=bug_report.yml)**

</div>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/banner-dark.png">
  <img alt="Tuneline: the open-source IPTV player for Google TV" src="docs/images/banner-light.png">
</picture>

<div align="center">
  <img src="docs/images/demo.gif" width="760" alt="Tuneline demo: Live TV, the channel list, the TV guide and Movies">
  <br>
  <sub><i>Live TV → channel list → TV guide → Movies, on an Android TV emulator with the built-in <a href="#try-it-without-a-subscription">demo provider</a>.</i></sub>
</div>

## Why Tuneline

Most IPTV players are closed apps with a paid tier, and their users keep running into the same problems:

| The problem | What Tuneline does |
|---|---|
| **Premium keeps costing more.** TiviMate's yearly plan went up again in 2024 ([r/TiviMate](https://www.reddit.com/r/TiviMate/comments/1ffmloq/)), and one user reported their lifetime license cancelled with no refund ([r/TiviMate](https://www.reddit.com/r/TiviMate/comments/1vdlwha/)). | Free under GPL-3.0. There's no premium tier, license or account, so there's nothing to raise or cancel. |
| **Five devices, then you're stuck.** TiviMate Premium covers 5 devices ([r/TiviMate](https://www.reddit.com/r/TiviMate/comments/1wha4qu/)), and people with more struggle to buy a second license ([r/TiviMate](https://www.reddit.com/r/TiviMate/comments/1v5mdyq/)). | Install it on every TV you own. |
| **Apps vanish from the store.** TiviMate disappeared from Google Play in July 2026 ([free-codecs.com](https://free-codecs.com/news/tivimate-has-vanished-from-the-play-store-again.htm)), and IPTV Smarters Pro was one of 36 players pulled in one sweep ([4gnews](https://4gnews.pt/iptv-pirata-36-apps-muito-populares-desapareceram-do-android-e-ios/)). | The code is public, so you can always build it yourself or take the APK from CI. |
| **You can't see what a closed app does with your login.** Users ask whether TiviMate collects telemetry ([r/TiviMate](https://www.reddit.com/r/TiviMate/comments/1hkd0v7/)), and a third-party site reverse-engineered its backups to read the logins inside ([r/TiviMate](https://www.reddit.com/r/TiviMate/comments/1wznbe8/)). | No analytics. Every request is in the source, and [Privacy](#privacy) lists each site the app contacts. |
| **Kodi takes setting up.** IPTV Simple Client wants an M3U link plus a separate guide link, and one user's link brought no guide at all ([r/kodi](https://www.reddit.com/r/kodi/comments/1fm5jwu/)). Kodi also plays one video at a time ([xbmc#19255](https://github.com/xbmc/xbmc/issues/19255)). | Sign in with your Xtream Codes login and the guide comes with it. Multi-view plays 2 or 4 channels. |

## Features

<table>
<tr>
<td width="50%" valign="top">

### 📺 Live TV
- Opens straight into your last channel, full screen
- Channel list with logos, what's on now and progress bars
- Favorites, recently watched and **most watched** channels
- Number keys jump to a channel; ▶ opens its schedule and catch-up
- Reconnects on its own if a stream drops

</td>
<td width="50%" valign="top">

### 🗓️ TV guide and catch-up
- Full guide grid with a live preview of the channel
- Catch-up for Stalker archives, Xtream timeshift and M3U `catchup` (default, append, shift, flussonic, xc)
- XMLTV guides with time shift; refreshes itself every 12 hours

</td>
</tr>
<tr>
<td valign="top">

### 🎬 Movies and series
- Long category lists **grouped** by language, year and collections
- **Spotlight**: the focused title's artwork, plot and rating above the grid
- Cast with photos, ✓ Watched, Continue watching, favorites
- Hold OK for 3 s on any poster to save it to **Watch later**
- Next episode plays by itself; **skip credits** from the "Up next" card

</td>
<td valign="top">

### ▶️ Player
- Timeline scrubbing that speeds up while you hold ◀ ▶
- Audio and subtitle tracks, subtitle size and sync, quality, aspect, speed
- Built-in FFmpeg audio for AC3, E-AC3 and DTS when the TV can't decode them
- Per-channel software video decoder for streams that glitch
- Starts streams at the best quality; optional frame-rate matching

</td>
</tr>
<tr>
<td valign="top">

### 🔲 Multi-view
- 2 or 4 live channels at once, sound from the selected screen
- On a 1-connection plan, OK moves the one stream to the screen you pick
- Remembers your screens and layout

</td>
<td valign="top">

### 🆓 Free TV
- Optional playlist of channels broadcasters stream openly, from [iptv-org](https://github.com/iptv-org/iptv)
- 11 languages to pick from, grouped like "Hindi · News"
- No login and no connection limit, so it suits multi-view

</td>
</tr>
<tr>
<td valign="top">

### 🔍 Search, Random and stats
- One search across movies, series and channels, with your last 10 searches
- **Random**: 5 picks by language and genre, skipping what you've watched
- **Watch stats**: time watched, most watched and when you watch, kept on the TV

</td>
<td valign="top">

### 🔐 Your playlists, your device
- STB portals (MAC), Xtream Codes, M3U + XMLTV, several playlists at once
- Parental PIN; adult categories lock themselves
- No ads, no analytics, no account
- 8 color themes, built for a D-pad from the first screen

</td>
</tr>
</table>

Every feature, button and setting is explained in the **[user guide](docs/guide.md)**.

## Screenshots

<img src="docs/images/screenshots/tv-guide.jpg" alt="TV guide with a live preview">

<table>
<tr>
<td width="50%"><img src="docs/images/screenshots/live-channel-list.jpg" alt="Live TV channel list"><br><sub><b>Channel list</b>: logos, what's on now, progress and catch-up markers</sub></td>
<td width="50%"><img src="docs/images/screenshots/movies-spotlight.jpg" alt="Movies with the Spotlight"><br><sub><b>Movies</b>: the Spotlight shows the focused title above the grid</sub></td>
</tr>
<tr>
<td><img src="docs/images/screenshots/multi-view.jpg" alt="Multi-view with four channels"><br><sub><b>Multi-view</b>: four channels, sound from the outlined screen</sub></td>
<td><img src="docs/images/screenshots/player-timeline.jpg" alt="Player timeline scrubbing"><br><sub><b>Player</b>: hold ▶ to move along the timeline; it jumps when you let go</sub></td>
</tr>
</table>

<details>
<summary><b>More screenshots</b> (details pages, search, stats, themes)</summary>
<br>

| | |
|---|---|
| ![Movie details](docs/images/screenshots/movie-details.jpg)<br><sub>Movie details with plot, director and cast</sub> | ![Series details](docs/images/screenshots/series-details.jpg)<br><sub>Series with seasons and episodes</sub> |
| ![Info bar](docs/images/screenshots/live-info-bar.jpg)<br><sub>Info bar: now, next, time left and the stream's format</sub> | ![Search](docs/images/screenshots/search.jpg)<br><sub>Search across movies, series and channels</sub> |
| ![Watch stats](docs/images/screenshots/watch-stats.jpg)<br><sub>Watch stats, counted only on the TV</sub> | ![Themes](docs/images/screenshots/themes.jpg)<br><sub>8 color themes, applied instantly</sub> |
| ![Emerald theme](docs/images/screenshots/theme-emerald.jpg)<br><sub>Movies in the Emerald theme</sub> | |

</details>

<sub>Screenshots use the demo provider: made-up channels and Blender Foundation open movies. No real provider data is shown.</sub>

## How it compares

| | Tuneline | TiviMate | IPTV Smarters Pro | Kodi + IPTV Simple |
|---|---|---|---|---|
| Price | Free, on any number of TVs | Free app; Premium (yearly or lifetime) covers up to 5 devices | Free app; Premium adds extras such as master search and picture-in-picture | Free |
| Source code | Open (GPL-3.0) | Closed | Closed | Open (GPL-2.0) |
| STB portal (MAC) | ✅ Not yet tested on a real portal | ✅ | Not in its feature list | Separate Stalker Client add-on |
| Xtream Codes login | ✅ | ✅ | ✅ | Coming in Kodi 22; an M3U link until then |
| M3U playlists | ✅ | ✅ | ✅ | ✅ |
| Catch-up | ✅ | ✅ | ✅ | ✅ |
| Multi-view | ✅ 2 or 4 channels | ✅ | ✅ Multi-screen | ❌ |
| Recording | ❌ | ✅ | ✅ | ❌ |
| On Google Play | ❌ Build it or sideload | ✅ Though it was pulled for a while in 2026 | ❌ Removed in 2026 | ✅ |

<sub>Checked in December 2026 against each app's Google Play listing, website or repository, or an archived copy. Plans and features change, so check before you buy. Sources: [TiviMate on Google Play](https://play.google.com/store/apps/details?id=ar.tvplayer.tv), [IPTV Smarters Pro listing (2022 archive)](https://web.archive.org/web/20221211104707/https://play.google.com/store/apps/details?id=com.nst.iptvsmarterstvbox), [Smarters premium page (2023 archive)](https://web.archive.org/web/20231210132024/https://users.iptvsmarters.com/index.php/knowledgebase/2/Premium-Version----IPTV-Smarters-Pro.html), [IPTV Simple Client](https://github.com/kodi-pvr/pvr.iptvsimple) and its [changelog](https://github.com/kodi-pvr/pvr.iptvsimple/blob/Piers/pvr.iptvsimple/changelog.txt), [Stalker Client](https://github.com/kodi-pvr/pvr.stalker).</sub>

## Quick start

Tuneline is a player: it doesn't include any channels. You need a playlist from a provider (an STB portal, an Xtream Codes login or an M3U link), or you can add the built-in Free TV list.

**1. Get the app.** There are no store builds yet. Build it with Android Studio's JDK, or download `tuneline-apk` from the [latest CI run](https://github.com/nishankk18/tuneline/actions/workflows/ci.yml) (needs a GitHub login).

```bash
./gradlew assembleRelease
```

**2. Install it on your TV.** Turn on Developer options and debugging on the TV, then connect and install. Wi-Fi, Ethernet and pairing steps are in the [user guide](docs/guide.md#install-on-your-tv).

```bash
adb connect TV_IP:5555
```

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

**3. Add your playlist.** Open **Tuneline** and pick **STB portal**, **Xtream Codes** or **M3U playlist**. For an STB portal, the app shows the MAC address and device details to send to your provider.

### Try it without a subscription

The demo provider is a small Xtream Codes-compatible server with made-up channels, a generated guide with catch-up, and Blender's open movies. It needs only Python 3.

```bash
python3 tools/demo/demo_provider.py
```

In the app, add an **Xtream Codes** playlist with server `http://10.0.2.2:8800` (your computer, seen from the Android emulator) and **any username and password**.

<details>
<summary><b>Optional extras</b></summary>
<br>

- **Movie info and cast photos:** add a free [TMDB](https://www.themoviedb.org/settings/api) key in Settings → Movie info, or send it from your computer:

  ```bash
  adb shell am start -a android.intent.action.VIEW -d "tuneline://settings?tmdb=YOUR_KEY"
  ```

- **Add a playlist from your computer** instead of typing on the TV:

  ```bash
  adb shell am start -a android.intent.action.VIEW -d "'tuneline://add?type=xtream&name=MyTV&url=http://host:port&username=USER&password=PASS'"
  ```

- **Demo provider on a real TV:** start it with `HOST=0.0.0.0` and use `http://<your computer's IP>:8800` as the server.
- **Free TV:** Settings → Playlists → Add Free TV, then pick your languages.

</details>

## Architecture

```mermaid
flowchart LR
    subgraph Providers
        S[STB portal]
        X[Xtream Codes]
        M[M3U + XMLTV]
        F[Free TV]
    end
    S & X & M & F --> C[ProviderClient]
    C --> Sync[SyncManager]
    Sync --> DB[(Room database)]
    DB --> UI[Compose for TV screens]
    UI --> P[PlayerController]
    C -->|stream link, resolved right before play| P
    Meta[TMDB / TVmaze] -.->|fills missing info| UI
```

- **One interface for every provider.** The Stalker, Xtream and M3U clients all implement `ProviderClient`, so the rest of the app never cares which one you use. Stream links are resolved just before playback, because portal tokens expire.
- **Cache first, sync in the background.** Catalogs stream into Room in batches (tested with nearly 27,000 channels, 56,000 movies and 11,000 series), and every screen reads from the database, so the app opens instantly and works while it refreshes.
- **One player under every screen.** A single ExoPlayer surface sits beneath the UI, so the guide, channel list and menus never interrupt playback. The old stream stops before a new link is requested, which keeps 1-connection plans working.

| Layer | Built with |
|---|---|
| Language | Kotlin 2.3 |
| UI | Jetpack Compose for TV (tv-material 1.1) |
| Playback | Media3 ExoPlayer 1.9 (HLS, DASH, MPEG-TS) + Jellyfin's FFmpeg audio decoder |
| Data | Room 2.8 with Paging 3, DataStore |
| Network | OkHttp 5, kotlinx.serialization |
| Images | Coil 3 |
| Background work | WorkManager |
| Build | Gradle 9.4, Android Gradle Plugin 9.2, min SDK 26 (Android 8.0), target SDK 36 |

## Project layout

| Path | What's there |
|---|---|
| `app/src/main/java/io/github/nishankk18/tuneline/provider/` | Stalker, Xtream and M3U clients, Free TV, the XMLTV importer and catch-up URLs |
| `app/src/main/java/io/github/nishankk18/tuneline/data/` | Room database, settings, repositories, sync, online info and watch stats |
| `app/src/main/java/io/github/nishankk18/tuneline/player/` | The app-wide player, decoders, picture quality and frame-rate matching |
| `app/src/main/java/io/github/nishankk18/tuneline/ui/` | Compose for TV screens: Live TV, guide, movies and series, player, multi-view, search, settings |
| `app/src/test/` | 80 unit tests with recorded fixtures |
| `tools/demo/` | The demo provider and its artwork |
| `docs/` | User guide and images |

## Testing

Unit tests run on the JVM with recorded fixtures, so they need no network or device:

```bash
./gradlew testDebugUnitTest
```

CI also builds the release APK, runs Android lint, checks the demo provider, audits the shipped dependencies with OSV-Scanner and runs CodeQL:

```bash
./gradlew assembleRelease lintDebug testDebugUnitTest
```

The manual test checklist, with results from real-provider and emulator runs, is in [TESTING.md](TESTING.md).

## Deploy

Tuneline is sideloaded: build the APK and install it with `adb`, as in [Quick start](#quick-start). The [user guide](docs/guide.md#install-on-your-tv) covers Wi-Fi pairing, Ethernet and updating.

## Roadmap

- [x] Live TV, TV guide and catch-up
- [x] Movies and series with grouped categories, Spotlight, Watch later and Continue watching
- [x] Multi-view, Free TV, search, Random picks and watch stats
- [x] Xtream Codes and M3U, tested with real providers
- [x] Parental PIN, color themes, picture-quality defaults for 4K TVs
- [ ] STB portal tested against a real portal (implemented and unit-tested against a simulated one)
- [ ] Frame-rate matching tested on more TVs (implemented, off by default)
- [ ] Signed release APKs on GitHub
- [ ] Translations (the app is English only today)
- [ ] Automated UI tests on an emulator (unit tests only today)

## Privacy

No ads, no analytics, no account and no crash reporting. Your playlists, watch history and stats stay on the TV. The app only talks to:

| Host | When |
|---|---|
| Your provider | Always: that's where your channels come from |
| `api.themoviedb.org`, `image.tmdb.org` | Only if you add a TMDB key, for missing movie info and cast photos |
| `api.tvmaze.com` | When a series is missing its plot, cast or artwork |
| `iptv-org.github.io` | Only if you add Free TV |
| `speed.cloudflare.com` | Only when you run Settings → Speed test |
| `api.ipify.org` | Only when you open Settings → Device info, to show your public IP |

## Contributing

| You want to… | Start here |
|---|---|
| Report a bug | [Open a bug report](https://github.com/nishankk18/tuneline/issues/new?template=bug_report.yml) |
| Suggest a feature | [Open a feature request](https://github.com/nishankk18/tuneline/issues/new?template=feature_request.yml) |
| Fix something or add a feature | Read [CONTRIBUTING.md](CONTRIBUTING.md), then send a pull request |
| Report a security problem | Follow [SECURITY.md](SECURITY.md) (privately, not as an issue) |

## Star history

[![Star history chart](https://api.star-history.com/svg?repos=nishankk18/tuneline&type=Date)](https://star-history.com/#nishankk18/tuneline&Date)

## License

Tuneline is licensed under the [GNU General Public License v3.0](LICENSE). It bundles Jellyfin's FFmpeg audio decoder, which is also GPL-3.0.

- Tuneline is a player only. It doesn't include, host or sell any channels or content; use it with playlists you're allowed to watch.
- Movie and series info: this product uses the TMDB API but is not endorsed or certified by [TMDB](https://www.themoviedb.org). Series info also comes from [TVmaze](https://www.tvmaze.com).
- Free TV lists come from the [iptv-org](https://github.com/iptv-org/iptv) project.
- The demo provider streams Blender Foundation open movies (CC BY 2.5/3.0/4.0; *Cosmos Laundromat* CC BY-SA 3.0) and shows their posters (CC BY), all from Wikimedia Commons.

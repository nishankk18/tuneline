# Tuneline user guide

Everything Tuneline does, how the remote works on each screen, and how to install it. For a quick overview, see the [README](../README.md).

Tuneline supports:

- **Stalker / MAG portals** (portal URL + MAC address, like STB Emulator)
- **Xtream Codes** logins (server, username, password)
- **M3U playlists** with an optional XMLTV guide

## Features

- **Live TV** boots straight into fullscreen on the last channel. The remote works like this:

  | Key | Action |
  |---|---|
  | ▲ / ▼ | Change channel |
  | OK | Channel list |
  | ◀ | Side menu |
  | ▶ | This channel's schedule and catch-up |
  | Hold OK | Options |
  | Number keys | Jump to a channel |

  BACK with nothing open asks **"Exit Tuneline?"** (Keep watching is selected); BACK again exits, so one press by mistake never closes the app. A channel opened from Search, the TV Guide or a multi-view screen plays on top of it, and BACK returns there.

  Favorites, recently watched channels, your **Most watched** channels (last 30 days) and channel groups are built in. If a live stream drops (the server closes it), the app reconnects on its own.
- **Multi-view** (side menu, or hold OK on a channel → Multi-view) plays 2 or 4 live channels at once:
  - Move between screens with the arrows; the sound comes only from the selected screen (red border, speaker icon).
  - OK on an empty screen adds a channel. OK on a playing screen shows its buttons: change channel, 2/4 screens, pause, mute, full screen, close. The channel list opens on that screen's group; ◀ goes to the groups.
  - Full screen hands that channel to the normal player. BACK leaves multi-view on the selected channel.
  - Your screens and layout are remembered.
  - **Your plan has to allow several connections.** Each screen is a separate stream. On a 1-connection plan, one screen plays and the others wait; OK on a waiting screen moves the stream there. Settings → Account shows your limit.
- **TV Guide** is a full grid with a live preview window. OK on a past programme plays it from the archive. Press MENU or hold OK for **Channel groups…** (Google TV remotes have no channel keys). BACK from catch-up returns to the same spot in the guide.
- **Catch-up** works for Stalker archive, Xtream timeshift and M3U `catchup` / `catchup-source` (default, append, shift, flussonic and xc modes).
- **Movies and Series** have posters, descriptions, seasons and episodes, resume and favorites.
  - **Grouped categories:** a long provider list is shown as one row per language (English, Hindi, Telugu …). Resting on a language shows all of its titles, newest first; OK opens it to 4K, Trending, the years (2026, 2025 …) and the rest, and OK again closes it. After the languages come Collections (franchises, films and stars such as James Bond or Bruce Lee), Kids & family, Sports, Genres & more, Streaming services, TV networks (series) and Other. The groups are worked out from the category names, so new categories from the provider slot in by themselves. Lists of 8 or fewer stay as they are.
  - **Watch later:** hold OK on any poster for 3 seconds. A ring fills while you hold; let go early to cancel. The title gets a bookmark badge and is listed under **Watch later**. Hold again to take it off. This works in Movies, Series, Search and Random. A short press still opens the title, and favorites are added from its page (☆ button). Inside Watch later and Continue watching, a hold removes the title and focus moves to the next one, so you can clear several in a row.
  - **Spotlight:** the focused title's artwork fills the background, with its title, year, rating, runtime, genres and plot above the grid. Navigation is unchanged (◀ categories, ▶ grid). The artwork comes from the provider (the TMDB key fills gaps); titles without any use their poster, blurred.
  - **Watch tags:** posters and episodes show **✓ Watched** (95%+ watched) or **Continue** (more than 30 seconds in), with a progress bar.
  - **Continue watching** sits between Favorites and Watch later, above Recently added. It shows movies you stopped part-way and series you're in the middle of, one tile per show. Progress is stored on the TV, so it works with any provider. Hold OK on a tile for 3 seconds to remove it.
  - **Online info:** when the provider leaves out a plot, cast, rating or artwork, it's looked up online. Series come from TVmaze, which needs no key. Movies need a free TMDB key, entered in **Settings → Movie info**, which then covers movies and series. The rating shows where it came from (e.g. "★ 7.3 TMDB").
  - **Cast with photos:** movie and series pages show the cast in round photos, with the character each plays, under the description. As many as fit are shown (7 on a movie page). The photos come from TMDB (or TVmaze for series without a key); without them it falls back to a line of names.
  - **Details page buttons:** Play/Resume and From start, then round ☆ (favorites) and bookmark (Watch later) buttons. The focused one shows its label underneath.
- **Picture quality (4K TVs):**
  - Streams that come in several qualities (most HLS) start at the best one and only step down if your connection can't keep up.
  - **Settings → Player → Video quality → Always the highest** never steps down. It can stall if your provider or internet is slow.
  - Up to 4K plays on a 4K TV. The player's info line shows the resolution, frame rate, codec and HDR (e.g. "3840×2160 · 24 fps · HEVC · HDR10").
  - **Match frame rate** (Settings → Player, off by default) switches the TV to 24 Hz for films and 50 Hz for 25/50 fps channels, so motion doesn't judder. Only the refresh rate changes, never the resolution. Most TVs go black for a second when it switches. It goes back to normal a few seconds after playback stops.
  - Backdrops load at full HD from TMDB's original artwork, and details-page posters at 780 px.
- **Player controls:**
  - **move along the timeline:** ◀/▶ move a marker (a tap is 10 s; hold and it speeds up, crossing a 2-hour film in about 15 s). The time and the jump ("+12:30") show above it, and the video jumps once, when you let go. OK jumps straight away and BACK cancels. With the controls open, ▲ from the buttons focuses the timeline;
  - jump back 30/10 s and forward 10/30 s (quick taps add up into one jump);
  - audio track;
  - subtitles: track, size and sync (shift them earlier or later);
  - video quality;
  - aspect ratio and speed;
  - next episode, which plays automatically when one ends;
  - **Skip credits:** in an episode's last 90 seconds (30 for short ones), an "Up next" card shows the next episode. Press OK to skip the credits; the skipped episode counts as watched. BACK hides the card.

  AC3, E-AC3 and DTS fall back to a built-in FFmpeg decoder when the TV can't decode them.
- **Software decoder per channel:** if a channel shows green blocks, freezes, or says "This device can't decode this video", long-press OK on it and choose **Video decoder → Software**. That channel then uses Android's built-in software decoders instead of the TV's hardware one. Only that channel changes, and the info bar shows **SOFTWARE DECODER** for it. It is heavier than hardware decoding and not suitable for 4K. **Settings → Player** shows how many channels use it and can switch them all back.
- **Random** (side menu, under Refresh) suggests 5 titles you can play:
  - pick languages (English, Hindi and Telugu by default, remembered), Movies or Series, and a genre;
  - **Shuffle** gives 5 new ones without repeats;
  - **Skip watched** (on by default, remembered) leaves out anything marked ✓ Watched or Continue, and for series any show you've started an episode of; turn it off to include them;
  - picks come from TMDB's popular titles that are in your catalog, so it needs the TMDB key (Settings → Movie info). Without it, you get random titles from your language categories, with no genre.
- **Free TV** (Settings → Playlists → Add Free TV) adds a playlist of free channels that broadcasters stream openly, collected by the open-source iptv-org project. Pick the languages (English, Hindi, Telugu, Tamil and 7 more); channels are grouped as "Hindi · News", "Telugu · Movies" and so on. There's no login and no connection limit, so it's handy for **Multi-view** when your paid plan allows only 1 connection. Switch between Free TV and your provider from the top of the side menu. Some channels go offline or only work in their own country, and there's no TV guide for them. If one language's list can't be loaded during an update, its channels from the last update are kept. Change the languages in Settings → Playlists → Free TV → Languages.
- **Watch stats** (Settings → Watch stats): time watched today, in the last 7 and 30 days, and all time; a 7-day chart; Live TV / Movies / Series split; your top channels, movies and series; what time of day you watch; and what you finished. It's counted on the TV only and never sent anywhere; paused and buffering time doesn't count. **Reset stats** clears it.
- **Search** finds movies and series together. Toggle **Movies**, **Series** and **Live TV** under the search box; Movies and Series are on by default. Your **last 10 searches** show under the box (pick one to search again, or Clear). The keyboard's Search key jumps straight to the first result, and BACK from a result returns to the same results.
- **Refresh** (top of the side menu) reloads channels, movies, series and the guide from your provider straight away, then shows what changed.
- **Color themes:** Cinema (black and red) is the default. Settings → Appearance has 8 themes: Midnight, Amethyst, Cinema, Graphite, Gold, Emerald, Sunset and Rose. The change applies instantly. You can also set one from your computer:

  ```bash
  adb shell am start -a android.intent.action.VIEW -d "tuneline://settings?theme=gold"
  ```
- **Settings** also has:
  - **Account:** status, expiry and days left, connections allowed and in use, trial, stream formats and server time zone. The password is never shown.
  - **Player:** default video size (Fit, Stretch, Zoom, 16:9, 4:3), audio language, subtitles (stream default, off or a language), subtitle size and live stream format (MPEG-TS or HLS).
  - **TV Guide:** guide time shift in half-hour steps.
  - **Speed test:** your internet speed (Cloudflare), then how fast your provider's server sends a movie, with a verdict (SD, HD, Full HD or 4K).
  - **Remote control:** what every button does on each screen.
- **Multiple playlists:** your login is saved, and the app opens straight into it. To switch or log out, go to **Settings → Playlists**, pick the playlist, then choose **Switch to this playlist** or **Log out & remove**.
- **Parental PIN.** Adult categories lock automatically, and any category can be locked or hidden. The PIN can be changed or removed in Settings → Parental control.
- **The guide refreshes itself** every 12 hours in the background.

## Install on your TV

1. On the TV, turn on Developer options: **Settings → System → About**, then click **Android TV OS build** 7 times.
2. Turn on debugging:
   - Google TV / Android 11+: **Settings → System → Developer options → Wireless debugging** → **Pair device with pairing code**.
   - Older Android TV: **Network debugging**.
3. On your computer, connect to the TV (adb comes with Android Studio's SDK).

   Wireless debugging (use the pairing IP:port and code shown on the TV):

   ```bash
   ~/Library/Android/sdk/platform-tools/adb pair TV_IP:PAIR_PORT
   ```

   Then connect with the IP:port shown on the Wireless debugging screen:

   ```bash
   ~/Library/Android/sdk/platform-tools/adb connect TV_IP:PORT
   ```

   For older devices with Network debugging, use `adb connect TV_IP:5555` instead.

   **TV on Ethernet** (Wireless debugging only works on Wi-Fi): turn on **Developer options → USB debugging** instead, then connect to port 5555 and accept the "Allow USB debugging?" prompt on the TV (tick *Always allow*):

   ```bash
   ~/Library/Android/sdk/platform-tools/adb connect TV_IP:5555
   ```

   If it says "No route to host" although the TV pings fine, restart adb's background server (`adb kill-server`) and connect again.
4. Install the app:

   ```bash
   ~/Library/Android/sdk/platform-tools/adb install -r app/build/outputs/apk/release/app-release.apk
   ```

The app appears in the TV's app row as **Tuneline**.

## Adding a playlist

Open the app and choose **STB portal**, **Xtream Codes** or **M3U playlist**. To type long URLs, use the Google TV app on your phone as a keyboard. In a text box, press OK to start typing; ▲/▼ move to the next field.

**STB portal:** choosing it shows this TV's **Device info**: MAC address, serial number, model (MAG250), local IP and public IP. Send these to your provider so they can activate the TV. The MAC is generated the first time and then kept, so it never changes. You can see it again any time in **Settings → Device info**. Each install gets its own MAC, so read it from the TV you'll actually use. Reinstalling the app creates a new one.

Under **Advanced** you'll find:

- an XMLTV EPG override and an EPG time shift;
- a User-Agent override;
- the Xtream live format (TS or HLS);
- Stalker's serial, device ID 1/2 and signature, if your provider bound the MAC to them.

The TMDB key can also be sent from your computer instead of typed on the TV:

```bash
adb shell am start -a android.intent.action.VIEW -d "tuneline://settings?tmdb=YOUR_KEY"
```

You can also send a playlist from your computer (pick the one that matches):

```bash
adb shell am start -a android.intent.action.VIEW -d "'tuneline://add?type=xtream&name=MyTV&url=http://host:port&username=USER&password=PASS'"
```

```bash
adb shell am start -a android.intent.action.VIEW -d "'tuneline://add?type=stalker&name=Portal&url=http://portal:port/c/&mac=00:1A:79:XX:XX:XX'"
```

```bash
adb shell am start -a android.intent.action.VIEW -d "'tuneline://add?type=m3u&name=List&url=http://host/list.m3u&epg=http://host/guide.xml.gz'"
```

## Building

The project needs Android Studio Panda (2025.3.4+) and its bundled JDK.

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
```

```bash
./gradlew assembleRelease
```

```bash
./gradlew testDebugUnitTest
```

The release build is minified and signed with the local debug key, so it installs over debug builds.

To try everything without a subscription, run the demo provider and add it as an Xtream Codes playlist (server `http://10.0.2.2:8800` on the emulator, any username and password):

```bash
python3 tools/demo/demo_provider.py
```

There's also an M3U demo for testing codecs and catch-up modes: install a **debug** build and run `./tools/push-demo-playlist.sh`. It creates a "Demo" playlist with an HLS channel, an AC3 MPEG-TS channel, a catch-up channel, movies, a series and a generated guide.

## Layout

| Path | Contents |
|---|---|
| `provider/` | `StalkerClient`, `XtreamClient` and `M3uClient` behind one `ProviderClient` interface, plus the XMLTV importer and catch-up URL builder |
| `data/` | Room database, DataStore settings, repositories, `SyncManager` (catalog + guide sync) and the background guide refresh |
| `player/` | One app-wide ExoPlayer (`PlayerController`), FFmpeg renderers and subtitle-delay renderer |
| `ui/` | Compose for TV screens (Live, Guide, Movies/Series, Player, Search, Settings) |

## Troubleshooting

- **No sound on some channels:** Settings → Player → Decoder → *Prefer FFmpeg audio*.
- **Guide times are off:** set *EPG time shift* in the playlist's advanced options.
- **Stalker login fails:** check the portal URL (e.g. `http://host:port/c/`) and the MAC. If your provider tied the MAC to a specific box, copy the serial / device ID / signature from that box into Advanced.

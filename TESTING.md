# Test cases

Manual checklist for the whole app, plus the automated unit tests. Results are from full runs in October–December 2026: release build, Android TV emulator, with a real Xtream Codes provider and the demo provider in `tools/demo`.

**Result key**
- **Pass:** worked first time.
- **Fixed:** failed, was fixed, and passed on re-test.
- **Fixed\*:** fixed in code but not re-checked on screen.
- **Earlier:** passed earlier the same day and wasn't re-run.
- **Not run:** see the notes.

Re-run these on a real TV before a release. That matters most for **B10**, **G**, and anything involving 4K, HDR or surround sound, which the emulator can't do.

## A. Start-up and navigation

| # | Test | Expected | Result |
|---|---|---|---|
| A1 | Cold start (3 times) | Opens Live TV on the last channel; never shows the welcome form | Pass |
| A2 | ◀ on Live TV | Side menu shows Refresh, Random, Live TV, TV Guide, Movies, Series, Search, Settings | Fixed: Settings was cut off at 1080p |
| A3 | BACK, BACK on Live TV | "Press BACK again to exit", then the app closes | Pass |
| A4 | Home, then reopen | Player is released in the background; the channel resumes on return | Pass |

## B. Live TV

| # | Test | Expected | Result |
|---|---|---|---|
| B1 | ▲ / ▼ | Changes channel; info bar shows number, name, now playing, resolution | Pass |
| B2 | OK | Channel list opens on the current channel; groups with counts | Pass |
| B3 | Pick a channel in the list | Tunes it | Pass |
| B4 | ▶ on a channel with a guide (BBC Two) | Mini guide with times and catch-up marks | Pass |
| B5 | OK on a past programme in the mini guide | Plays it from the archive | Pass |
| B6 | Hold OK | Options: favorite, catch-up, audio, subtitles, video, previous channel, reload, video decoder, refresh | Pass |
| B7 | Add / remove favorite | ★ appears and disappears; the Favorites group lists the channel | Pass |
| B8 | Recently watched group | Channels watched, newest first | Pass |
| B9 | Number keys (1, 2) | Jumps to channel 12 | Pass |
| B10 | Hold OK → Video decoder → Software, then back | SOFTWARE DECODER badge; software decoder in use (`c2.android.avc.decoder`); back to hardware when switched off | Fixed: the FFmpeg video decoder bundled with the app is an empty placeholder, so it now uses Android's own software decoders |

## C. TV Guide

| # | Test | Expected | Result |
|---|---|---|---|
| C1 | Open the guide | Grid with programmes, a now line, and the current channel selected | Pass |
| C2 | Open the guide from Movies or Series | Preview window plays the channel | Fixed: preview was black |
| C3 | MENU or hold OK → Channel groups… | Group picker with counts | Fixed: Google TV remotes had no way to reach it |
| C4 | Pick another group | Its first channel is selected | Fixed: nothing was selected and the list jumped to the bottom |
| C5 | Five-digit channel numbers (10115) | Fit on one line | Fixed |
| C6 | OK on a live programme / on a past one | Tunes the channel / plays catch-up | Pass |
| C7 | Seek in catch-up (+10, +10, +30) | Jumps from 0:05 to 1:00 | Pass |
| C8 | BACK from catch-up | Same group, channel and time in the guide | Fixed: guide reset to its start |

## D. Search

| # | Test | Expected | Result |
|---|---|---|---|
| D1 | Open Search | Box focused; Movies and Series on, Live TV off | Pass |
| D2 | "cnn" with Live TV on | 70 channels, shown as a grid | Pass |
| D3 | "us cnn" | 11 channels (words matched across punctuation) | Pass |
| D4 | Nothing matches | Message names what was searched ("No movies or series match …") | Pass |
| D5 | Open a result, then BACK | Same results with that result focused | Earlier |

## E. Movies

| # | Test | Expected | Result |
|---|---|---|---|
| E1 | Category order | Favorites, Continue watching, Watch later, Recently added, then the provider's categories | Pass |
| E2 | A part-watched movie | Continue tag on the poster; listed under Continue watching | Pass |
| E3 | Its details page | Resume 1:02 with a progress bar | Pass |
| E4 | Play "Digger" (old AAC audio) | Hardware audio fails; retries with FFmpeg audio and plays | Pass |
| E5 | Hold OK on a poster | Now adds to Watch later (see N1); favorites come from the details page | Pass |
| E6 | Remove the last favorite inside Favorites | "No favorite movies yet", focus on the Favorites category | Fixed: the app crashed, then focus jumped to the side menu |
| E7 | BACK from a details page | Same scroll position and poster | Earlier |

| E8 | Move across posters (spotlight) | Backdrop, title, year, rating, runtime, genres and plot follow focus after a short pause | Pass |
| E9 | Title without artwork | Its poster, blurred, becomes the background | Pass |

## F. Series

| # | Test | Expected | Result |
|---|---|---|---|
| F1 | Continue watching | One tile per show, e.g. "S1 E3 · 22 min left" | Pass |
| F2 | Open the show | ✓ Watched on finished episodes, focus on the next one, cast line | Pass (cast line added) |
| F3 | Last 90 seconds of an episode | Up next card; OK skips the credits and marks the episode watched | Earlier |
| F4 | BACK from the show | Same tile focused | Pass |

## G. Player

| # | Test | Expected | Result |
|---|---|---|---|
| G1 | OK while playing | Controls: −30, −10, play/pause, +10, +30, with a label under the focused button | Pass |
| G2 | ▶ across the bar | Reaches Audio, Subtitles, Sync, Quality, More | Fixed: focus couldn't cross the gap |
| G3 | Audio | Track list ("AAC · Stereo") | Pass |
| G4 | Subtitles | Off plus the stream's languages (10 for "Digger") | Pass |
| G5 | Subtitle sync | −1 s / −0.1 s / Reset / +0.1 s / +1 s; subtitles move | Pass: dialog checked on screen; the timing shift is proved by `SubtitleDelayTest` |
| G6 | Video quality, More | Quality list; size, aspect and speed options | Pass |
| G7 | Player restarts with FFmpeg audio | Your audio and subtitle languages are kept | Fixed\* |

## H. Random

| # | Test | Expected | Result |
|---|---|---|---|
| H1 | Side menu → Random | English, Hindi and Telugu pre-selected; Movies on | Pass |
| H2 | Genre: Action | 5 movies you can play, mixed across languages | Fixed: all 5 were English |
| H3 | Shuffle | 5 different titles | Pass |
| H4 | Open a pick, then BACK | Details page; back to the same 5 | Pass |
| H5 | Series, Action | 5 series; Shuffle works | Pass (all English: few Hindi/Telugu action series matched in this catalog) |
| H6 | Romance or Horror under Series | Hidden (TMDB has no such series genre) | Unit test |

## I. Refresh

| # | Test | Expected | Result |
|---|---|---|---|
| I1 | Side menu → Refresh | Spinner and progress, then "Refreshed · 26,932 channels · 56,530 movies · 10,983 series" (about 23 s) | Pass |

## J. Settings

| # | Test | Expected | Result |
|---|---|---|---|
| J1 | Switch to the other playlist and back | Each resumes its own last channel; the menu shows the playlist name | Pass |
| J2 | Add playlist: STB, Xtream, M3U | Right fields for each; Advanced options | Pass |
| J3 | Connect with no URL | "Enter the playlist URL" | Pass (wording fixed) |
| J4 | Connect with a broken M3U link | "Couldn't connect: …" with Save anyway and Cancel; nothing saved | Fixed: M3U links weren't checked, and the broken one became the active playlist |
| J5 | Save anyway | Saved, but the current playlist stays active | Fixed\* |
| J6 | Log out & remove the active playlist | Confirmation; falls back to the most recently used playlist; focus stays in Settings | Fixed\*: it fell back to the oldest playlist and focus jumped to the side menu |
| J7 | Device info | MAC, serial, MAG250, local and public IP; same MAC as the STB form | Pass |
| J8 | Player, TV Guide, About pages | Settings shown with current values, including the account's expiry date | Pass |
| J9 | Movie info: TMDB key | Saved via the `tuneline://settings?tmdb=` link; details show "★ 7.0 TMDB" when the provider has no rating | Earlier |
| J10 | ▲ / ▼ past the ends of a page; ◀ | Focus stays in the page; ◀ returns to that page's menu item | Fixed: it jumped into the menu and switched pages |

## K. Parental control

| # | Test | Expected | Result |
|---|---|---|---|
| K1 | Set a PIN | Number keys work; asked twice | Pass |
| K2 | Lock "24/7 \| English" | 🔒 in the channel list; "This group is locked" | Pass |
| K3 | Wrong PIN, then the right one | "Wrong PIN", then the group opens | Pass |
| K4 | Unlock the group | Locked label goes away | Pass |
| K5 | Remove PIN | Asks for the PIN, then shows "Set a PIN" again | Fixed: there was no way to remove a PIN |
| K6 | After the PIN pad closes | Focus returns to the page, not the side menu | Fixed |
| K7 | Change PIN, Hide from lists | Work as described | Not run |

## Not covered by this run

- **Welcome screen on first install:** testing it needs every playlist removed. It passed in an earlier run.
- **STB portal against a real portal:** not yet tested against a real portal. Covered by unit tests against a simulated portal.
- **Real-TV only:** hardware 4K/HDR/HEVC playback, Dolby/DTS to a soundbar, Match frame rate, and how the remote feels.
- **Section S:** the last round of fixes is in the APK and unit-tested, but the emulator reached its 2-hour limit before they could be re-checked on screen.

## Automated tests

Run them with:

```bash
./gradlew testDebugUnitTest
```

80 tests in 18 classes, all passing. They cover:

- **Provider clients:** the M3U parser, Xtream and Stalker clients, catch-up URLs and XMLTV.
- **Matching:** search patterns and TMDB/TVmaze parsing.
- **Random:** title matching and language mixing.
- **Watch status:** Watched and Continue rules.
- **Subtitle sync:** the delay shift.
- **Android regex safety:** a scan of every regex in the app.
- **Free TV:** language codes, links and group names.
- **Watch stats:** time formatting.
- **Picture quality:** frame-rate detection from frame timestamps, choosing the TV refresh rate, and sharper TMDB artwork links.
- **Cast:** photos and characters from TMDB (movies, and a series' whole run) and TVmaze, with "(voice)" notes trimmed.
- **Free TV updates:** one language failing keeps its old channels.
- **Timeline scrubbing:** tap steps, speeding up while held, staying inside the video, and the jump labels.

## L. Multi-view (3 Oct 2026)

| # | Test | Expected | Result |
|---|---|---|---|
| L1 | Side menu → Multi-view | Opens with the channel you were watching on screen 1 | Pass |
| L2 | 1-connection plan, two screens | One plays; the other says the plan allows 1 stream and offers OK to switch; a banner explains it | Pass |
| L3 | 4 screens with a multi-connection source | 4 channels play at once | Pass (with free public news streams, since the test plan allows 1 connection) |
| L4 | Sound follows the selected screen | Exactly one active audio track; it moves when the selection moves | Pass (checked in Android's audio system) |
| L5 | Mute / unmute | 0 audio tracks, then 1 | Pass |
| L6 | Pause / play | Picture pauses; focus stays on the button | Fixed: focus jumped to screen 1 and took the sound with it |
| L7 | 2 ↔ 4 layout | Screens rearrange; the extra screens stop | Pass |
| L8 | Change channel on a screen | Channel list opens; the pick plays on that screen | Pass |
| L9 | A stream that fails | Retries 3 times, then "This channel isn't playing right now"; OK opens Retry/Change/Close | Pass |
| L10 | Full screen | Normal player continues that channel; all multi-view streams released | Pass |
| L11 | Leave and come back | Screens and layout restored | Pass |
| L12 | Close a screen; BACK out of multi-view | Screen empties; BACK returns to Live TV on the selected channel | Not run on screen (emulator time limit); code reviewed |
| L13 | Home and back while in multi-view | Streams stop in the background and restart on return | Not run |

## M. New settings pages (3 Oct 2026)

| # | Test | Expected | Result |
|---|---|---|---|
| M1 | Account | Status, expiry date with days left, connection limit, trial, stream format and server time zone; username masked | Pass |
| M2 | Speed test | Internet speed and latency, then the provider's speed, with a verdict such as "SD only; HD may buffer. Your provider is the slower link." | Fixed: Cloudflare refuses single files of 100 MB or more, so it now fetches 25 MB pieces |
| M3 | Remote control | Every button for Live TV, Guide, Movies/Series, Player, Multi-view and typing | Pass |
| M4 | Player defaults | Video size, audio language, subtitles, subtitle size and stream format shown with current values | Pass (rows checked; effect on playback not run) |
| M5 | Cinema is the default theme | New installs and the emulator start in Cinema | Pass |

## N. Watch later: hold OK for 3 seconds (3 Oct 2026)

| # | Test | Expected | Result |
|---|---|---|---|
| N1 | Hold OK on a movie poster | A ring fills with "Add to Watch later"; at 3 s, a bookmark badge and "Added … to Watch later"; details don't open | Pass |
| N2 | Let go after 1.5 s | Nothing happens | Fixed: the emulator's key-up kept the key-down time, so 1.5 s counted as a tap and opened details |
| N3 | Short press | Opens the details page; it shows "In Watch later" | Pass |
| N4 | Watch later category; hold on an item | "Removed … from Watch later"; "Nothing saved for later" with a hint; focus stays on the category | Pass |
| N5 | Hold in Random and in Search | Same ring, badge and message; hold again removes it | Pass |
| N6 | Hold on a Continue watching tile | Removes it from Continue watching | Earlier |
| N7 | Movie page with Resume | Resume, From start, then round ☆ and bookmark buttons that fit; the focused one shows its label ("Add to favorites", "In Watch later"); both toggle | Fixed: the Watch later button was cut off at the right edge |

## O. Watch stats (3 Oct 2026)

| # | Test | Expected | Result |
|---|---|---|---|
| O1 | Watch Free TV, then Settings → Watch stats | Today / 7 days / 30 days / all time; Saturday's bar; Live TV 100% | Pass |
| O2 | Most watched | Channel names in full, time under each (ABP News 17m, UK-BBC One FHD 1m) | Fixed: names were cut to 4 letters |
| O3 | When you watch | Peak at 4 pm; "Watched on 1 of the last 30 days" | Pass |
| O4 | Finished | Follows the chosen period ("2 episodes in the last 30 days") | Fixed: counted all time under a 30-day label |
| O5 | Live TV channel list → Most watched | This playlist's channels by watch time | Pass |
| O6 | Reset stats | Asks first (Cancel focused), then all zeros and "Nothing counted yet"; focus stays on the page | Pass |
| O7 | Multi-view | The selected screen's channel is counted (Aaj Tak HD, 1m) | Pass |

## P. Free TV (3 Oct 2026)

| # | Test | Expected | Result |
|---|---|---|---|
| P1 | Add Free TV with English, Hindi, Telugu | 3,431 channels in groups like "Hindi · News" | Pass |
| P2 | Switch Free TV ↔ a provider playlist (top of the side menu) | Each opens on its own last channel | Pass |
| P3 | Multi-view on Free TV | Two channels play at once with one sound | Pass |
| P4 | Settings → Account on Free TV | "Free TV · English, Hindi, Telugu", status in green, expires Never | Fixed: the name was repeated and "Free channels" was red like an error |

## Q. Picture quality on a 4K TV (3 Oct 2026)

| # | Test | Expected | Result |
|---|---|---|---|
| Q1 | Start an HLS channel with several qualities (ABP News) | Starts at 1920×1080 | Fixed: started at 640×360 and took 12 s to reach 1080p |
| Q2 | Info line (hold OK on Live TV) | "1920×1080 · 25 fps · H.264" (frame rate worked out even when the stream doesn't declare it) | Pass |
| Q3 | Settings → Player → Video quality | Best (default) / Always the highest; applies to what's playing | Pass |
| Q4 | Match frame rate on / off | Setting saves; no switch on the emulator (it has one 60 Hz mode) | Pass on emulator; **check on the TV** |
| Q5 | Movies spotlight | Full-HD backdrop; a title without artwork shows its own poster blurred | Fixed: it kept the previous film's backdrop when the new artwork failed to load |
| Q6 | Picture zoomed into the top-left after a quality change | Never happens with the TV's decoder | Emulator only: its built-in H.264 decoder doesn't report the new size; Android's software decoder and real TVs do |

## R. Cast on the details pages (3 Oct 2026)

| # | Test | Expected | Result |
|---|---|---|---|
| R1 | Movie page (Digger) | 7 round photos with names and characters under the description (Tom Cruise · Rockwell …); Resume, From start, ☆ and bookmark still on screen | Pass |
| R2 | Series page (The Apothecary Diaries) | Poster beside the title; 5 photos under the description with characters | Fixed: showed "Maomao (v…)"; now uses the whole run's cast and drops "(voice)" |
| R3 | Actor without a photo | Initials in the circle | Unit test |
| R4 | Poster with Continue tag, rating, ☆ and bookmark | Rating on top, bookmark and ☆ under it; nothing overlaps the tag | Fixed\* |

## S. Fixes from the code review (3 Oct 2026)

Two reviews of the new code (playback, and screens/data). All are fixed in code; **Fixed\*** = not re-checked on screen (emulator time limit).

| # | Problem found | Result |
|---|---|---|
| S1 | Back on an emptied list (title removed from Watch later on its page): nothing focused | Fixed: focus on the category, verified |
| S2 | Removing a poster with a hold sent focus to the side menu | Fixed\*: focus moves to the next poster first |
| S3 | A hold kept running if focus slid to the next poster | Fixed\* |
| S4 | A quick tap could count as a cancelled hold if the box stalled | Fixed\*: uses the remote's own press timing |
| S5 | Saving a title while a catalog update ran could delete it at the end of the update | Fixed\* |
| S6 | Free TV: one language failing to download deleted its channels until the next update | Fixed (unit test) |
| S7 | Changing Free TV languages during an update loaded the old ones | Fixed\*: the update restarts |
| S8 | Most watched reordered every 30 s (the guide could tune the wrong row); not restored as the last group | Fixed\* |
| S9 | Multi-view didn't keep the TV awake (screensaver stopped it) | Fixed\* |
| S10 | Multi-view: 4 → 2 screens left every screen muted | Fixed\* |
| S11 | Multi-view / Live TV: a stream the server closed froze on the last frame | Fixed\*: reconnects with a fresh link |
| S12 | Zapping: the previous channel's frame rate and "playing" state carried over for a moment | Fixed\* |
| S13 | Match frame rate could switch twice when starting a film | Fixed\* |
| S14 | Watch stats could apply two quick changes out of order | Fixed\* |
| S15 | Multi-view: changing a screen's channel while a portal logs in again could close the new one | Fixed\* |
| S16 | Multi-view: screens could start while the app was in the background | Fixed\* |
| S17 | Removing a playlist keeps its watch time in the stats | Kept on purpose: the stats are a viewing history |

## T. Moving along the timeline (3 Oct 2026)

| # | Test | Expected | Result |
|---|---|---|---|
| T1 | ◀/▶ with the controls hidden | Controls appear; a marker moves 10 s per tap with the time and "+0:30" above it; the video jumps once, 0.7 s after the last tap | Unit tests; **check on the TV** |
| T2 | Hold ▶ on a 2-hour film | Marker speeds up (about 1 min/s, then 3, then 8 min/s); jumps when released | Unit tests; **check on the TV** |
| T3 | OK while moving / BACK while moving | Jumps now / cancels and stays put | **Check on the TV** |
| T4 | Controls open: ▲ from the buttons | Timeline focused (thicker bar with a handle); ◀ ▶ move; OK pauses; ▼ back to the buttons | **Check on the TV** |
| T5 | Tap +30 five times quickly | One jump of +2:30 instead of five reloads | **Check on the TV** |
| T6 | ⏯ / ⏪ ⏩ on the remote with the controls open | Work there too (before, only with the controls hidden) | **Check on the TV** |

## U. Grouped Movies and Series categories (3 Oct 2026)

Checked against a real provider's category list (132 movie and 121 series categories), which is kept as a test fixture (`categories_test_playlist.txt`).

| # | Test | Expected | Result |
|---|---|---|---|
| U1 | Movies rail | Favorites, Continue watching, Watch later, Recently added; then English, Hindi, Pakistani, Telugu, Tamil, Malayalam, Kannada, Punjabi, Bengali, Marathi, Gujarati, Multi-language; then Collections, Kids & family, Sports, Genres & more | Unit test on the real list; **check on the TV** |
| U2 | English opened | 4K, Trending, 2026 … 2020, 2010-2019, 2000-2009, 90s, 80s, Modern, Classic, Old is Gold | Unit test on the real list |
| U3 | Resting on a language | All of that language's movies, newest first | **Check on the TV** |
| U4 | Collections | Franchises, films and stars (007 James Bond, American Pie, Scary Movie, Bruce Lee …); "Twilight Saga" shows as "Twilight" | Fixed: "American Pie" went to English and "Scary Movie" lost "Movie" |
| U5 | Series | "Hindi SonyLiV - Kannada" under Kannada; Netflix, Sun NXT, Apple TV+ … under Streaming services; AMC, BBC, A&E … under TV networks; Espn under Sports | Fixed: about 50 networks had gone to Collections |
| U6 | Provider's spelling | "Sun NXT", "Apple TV+", "A&E", "MX Player" kept as written | Fixed |
| U7 | Locked category inside a group | Lock icon; the group's "all" list leaves it out until the PIN | Code reviewed |

## V. Multi-view channel picker (3 Oct 2026)

| # | Test | Expected | Result |
|---|---|---|---|
| V1 | Change channel on a screen | The list opens on that screen's group | Fixed: always opened on "All channels" |
| V2 | ◀ in the channel list | Goes to the groups | Fixed: moved the screen selection behind the list |
| V3 | ▲/▼ past either end of the list | Stays in the list | Fixed\* |

## W. Random: skip watched (3 Oct 2026)

| # | Test | Expected | Result |
|---|---|---|---|
| W1 | Open Random | "Skip watched" is on | **Check on the TV** |
| W2 | Picks with it on | No movie marked ✓ Watched or Continue; no series with a started episode; still 5 picks | Unit test (what counts as watched); **check on the TV** |
| W3 | Turn it off | Watched titles can come up again; the setting is remembered | **Check on the TV** |
| W4 | Without a TMDB key | Same rule for the random titles from the language categories | Code reviewed |

## X. BACK, exit and search fixes (3 Oct 2026)

| # | Test | Expected | Result |
|---|---|---|---|
| X1 | Search, then OK on a result (remote and the Google TV phone app) | Opens the title | Fixed in code: posters now time presses with the app's clock instead of the remote's timestamps; **reproduce on the TV** |
| X2 | Search while a catalog refresh runs | Results open normally | **Check on the TV** |
| X3 | Keyboard's Search key | Focus jumps to the first result | **Check on the TV** |
| X4 | Recent searches | Last 10, newest first, shown when the box is empty; Clear empties them | **Check on the TV** |
| X5 | Live TV result in Search → BACK | Back to the same results | **Check on the TV** |
| X6 | TV Guide → Watch fullscreen → BACK | Back to the guide | **Check on the TV** |
| X7 | Multi-view → Full screen → BACK | Back to multi-view | **Check on the TV** |
| X8 | BACK on Live TV with nothing open | "Exit Tuneline?" with Keep watching selected; BACK again exits; it closes by itself after 8 s | **Check on the TV** |
| X9 | Movie playing → BACK, BACK | Hides the controls, then back to the movie's page (never exits) | **Check on the TV** |

# Contributing to Tuneline

Thanks for helping. Bug reports, fixes, translations of the docs and testing on real TVs are all welcome.

## Ways to help

| You want to… | Do this |
|---|---|
| Report a bug | Open a [bug report](https://github.com/nishankk18/tuneline/issues/new?template=bug_report.yml). Say which TV or box, and whether you use an STB portal, Xtream Codes or M3U. |
| Suggest a feature | Open a [feature request](https://github.com/nishankk18/tuneline/issues/new?template=feature_request.yml). Explain the problem first, then the idea. |
| Fix something | Comment on the issue so nobody else picks it up, then send a pull request. |
| Report a security problem | Don't open an issue. See [SECURITY.md](SECURITY.md). |

Never paste playlist links, portal addresses, usernames, passwords or MAC addresses into an issue. They are your provider login.

## Set up

1. Install [Android Studio](https://developer.android.com/studio) (Panda 2025.3.4 or newer). It comes with the JDK the build uses.
2. Clone the repo and open it in Android Studio, or build from a terminal:

   ```bash
   export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"   # macOS
   ./gradlew assembleDebug
   ```

3. Run it on an Android TV emulator (create one in Device Manager with a **TV** system image) or on a TV with USB or wireless debugging turned on.

## Try it without a subscription

`tools/demo/demo_provider.py` is a tiny Xtream Codes-compatible server with made-up channels, a generated TV guide and Blender's open movies. It needs only Python 3.

```bash
python3 tools/demo/demo_provider.py
```

In the app, add an **Xtream Codes** playlist with server `http://10.0.2.2:8800` (that's your computer, seen from the emulator) and any username and password. For a TV on your network, start it with `HOST=0.0.0.0` and use your computer's IP address.

## Before you send a pull request

Run what CI runs:

```bash
./gradlew assembleRelease lintDebug testDebugUnitTest
```

```bash
python3 tools/demo/demo_provider.py --check
```

- **Keep changes focused.** One fix or feature per pull request.
- **Match the code around you:** its naming, comment style and structure. Comments explain *why*, not *what*.
- **Test what you change.** Parsers, matchers and anything with tricky logic get a unit test in `app/src/test`. Tests use recorded fixtures, never the network.
- **Check it with a remote.** Everything must work with a D-pad: focus must never get lost or trapped, and BACK must always do something sensible.
- **Don't weaken tests or lint** to make CI pass. Fix the cause, or explain in the pull request why a lint warning is a false positive.

## Project layout

| Path | What's there |
|---|---|
| `app/src/main/java/.../provider/` | Stalker, Xtream and M3U clients, the XMLTV importer and catch-up URLs |
| `app/src/main/java/.../data/` | Room database, settings, repositories, catalog and guide sync |
| `app/src/main/java/.../player/` | The app-wide player, decoders, picture quality and frame-rate matching |
| `app/src/main/java/.../ui/` | Compose for TV screens |
| `app/src/test/` | Unit tests and recorded fixtures |
| `tools/` | The demo provider and the M3U demo-playlist script |

## License

By contributing, you agree that your contributions are licensed under the [GPL-3.0](LICENSE).

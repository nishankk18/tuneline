#!/usr/bin/env bash
# Builds a self-contained demo playlist (live HLS, an MPEG-TS channel with AC3 audio, a catch-up
# channel, movies and a series) plus a matching XMLTV guide around the current time, copies them
# into the app's private storage on a connected device/emulator, and adds the playlist via the
# app's deep link. Needs: adb, ffmpeg, python3, and a *debug* build installed (uses run-as).
set -euo pipefail

ADB="${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}"
PKG="io.github.nishankk18.tuneline"
WORK="$(mktemp -d)"
FILES="/data/user/0/$PKG/files"
trap 'rm -rf "$WORK"' EXIT

echo "• Generating a 2-minute H.264 + AC3 MPEG-TS clip…"
ffmpeg -loglevel error -y \
  -f lavfi -i "testsrc2=size=1280x720:rate=25" \
  -f lavfi -i "sine=frequency=440:sample_rate=48000" \
  -t 120 -c:v libx264 -preset veryfast -pix_fmt yuv420p -g 50 \
  -c:a ac3 -b:a 192k -ac 2 -f mpegts "$WORK/ac3.ts"

S="https://storage.googleapis.com/exoplayer-test-media-1"
HLS="https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"

cat > "$WORK/demo.m3u" <<EOF
#EXTM3U url-tvg="file://$FILES/demo-epg.xml"
#EXTINF:-1 tvg-id="demo.hls" tvg-chno="101" group-title="Demo",Demo HLS
$HLS
#EXTINF:-1 tvg-id="demo.ac3" tvg-chno="102" group-title="Demo",Demo AC3 audio (MPEG-TS)
file://$FILES/ac3.ts
#EXTINF:-1 tvg-id="demo.catchup" tvg-chno="103" catchup="default" catchup-days="2" catchup-source="$S/mp4/frame-counter-one-hour.mp4?utc={utc}&duration={duration}" group-title="Demo",Demo Catch-up
$HLS
#EXTINF:-1 tvg-chno="104" group-title="Adult",Demo Adult (locked)
$HLS
#EXTINF:-1 group-title="Movies",Frame Counter (2020)
$S/mp4/frame-counter-one-hour.mp4
#EXTINF:-1 group-title="Movies",Screens 1080p (2021)
$S/gen-3/screens/dash-vod-single-segment/video-137.mp4
#EXTINF:-1 group-title="Movies",Screens 480p (2021)
$S/gen-3/screens/dash-vod-single-segment/video-avc-baseline-480.mp4
#EXTINF:-1 group-title="Series",Demo Show S01E01
$S/gen-3/screens/dash-vod-single-segment/video-avc-baseline-480.mp4
#EXTINF:-1 group-title="Series",Demo Show S01E02
$S/mp4/frame-counter-one-hour.mp4
#EXTINF:-1 group-title="Series",Demo Show S02E01
$S/gen-3/screens/dash-vod-single-segment/video-137.mp4
EOF

echo "• Generating a guide from 2 days ago to 2 days ahead…"
python3 - "$WORK/demo-epg.xml" <<'PY'
import sys, time
from datetime import datetime, timezone
out = sys.argv[1]
now = int(time.time())
start = now - now % 1800 - 2 * 86400
chans = {"demo.hls": "Demo HLS", "demo.ac3": "Demo AC3", "demo.catchup": "Demo Catch-up"}
fmt = lambda t: datetime.fromtimestamp(t, timezone.utc).strftime("%Y%m%d%H%M%S +0000")
with open(out, "w") as f:
    f.write('<?xml version="1.0" encoding="UTF-8"?>\n<tv>\n')
    for cid, name in chans.items():
        f.write(f'  <channel id="{cid}"><display-name>{name}</display-name></channel>\n')
    for cid, name in chans.items():
        t, i = start, 0
        while t < now + 2 * 86400:
            length = 1800 if i % 3 else 3600
            f.write(f'  <programme start="{fmt(t)}" stop="{fmt(t + length)}" channel="{cid}">'
                    f'<title>{name} show #{i}</title><desc>Programme {i} on {name}. Generated for testing.</desc></programme>\n')
            t += length; i += 1
    f.write('</tv>\n')
PY

echo "• Copying into the app's files directory…"
"$ADB" shell "run-as $PKG mkdir -p files"
for f in ac3.ts demo.m3u demo-epg.xml; do
  "$ADB" push "$WORK/$f" "/data/local/tmp/$f" >/dev/null
  "$ADB" shell "cat /data/local/tmp/$f | run-as $PKG sh -c 'cat > files/$f'"
  "$ADB" shell rm "/data/local/tmp/$f"
done

echo "• Adding the playlist…"
"$ADB" shell am start -a android.intent.action.VIEW -d "'tuneline://add?type=m3u&name=Demo&url=file://$FILES/demo.m3u'" >/dev/null
echo "Done. The app now has a 'Demo' playlist."

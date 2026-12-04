#!/usr/bin/env python3
"""A tiny Xtream Codes-compatible demo provider for trying Tuneline without a subscription.

It serves made-up channels with a generated TV guide (with catch-up), Blender open movies and a
demo series. Video comes from public test streams of Blender Foundation films (CC BY). Nothing
here is real provider data.

    python3 tools/demo/demo_provider.py            # listens on 127.0.0.1:8800
    HOST=0.0.0.0 python3 tools/demo/demo_provider.py   # reachable from a TV on your network

Then add an Xtream Codes playlist in Tuneline: server http://10.0.2.2:8800 on the Android
emulator (or http://<this computer's IP>:8800 on a TV), any username and password.
"""
import base64
import json
import os
import random
import time
import urllib.request
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse

HOST = os.environ.get("HOST", "127.0.0.1")
PORT = int(os.environ.get("PORT", "8800"))
IMG_DIR = Path(__file__).with_name("img")

BBB = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"  # Big Buck Bunny as HLS


def film(path):
    """A Blender open movie as a 1080p WebM from Wikimedia Commons."""
    return f"https://upload.wikimedia.org/wikipedia/commons/transcoded/{path}.1080p.vp9.webm"


BUNNY = film("c/c0/Big_Buck_Bunny_4K.webm/Big_Buck_Bunny_4K.webm")
SINTEL = film("f/f1/Sintel_movie_4K.webm/Sintel_movie_4K.webm")
TOS = film("1/10/Tears_of_Steel_in_4k_-_Official_Blender_Foundation_release.webm/Tears_of_Steel_in_4k_-_Official_Blender_Foundation_release.webm")
ELEPHANTS = film("a/a2/Elephants_Dream_%282006%29.webm/Elephants_Dream_%282006%29.webm")
COSMOS = film("3/36/Cosmos_Laundromat_-_First_Cycle_-_Official_Blender_Foundation_release.webm/Cosmos_Laundromat_-_First_Cycle_-_Official_Blender_Foundation_release.webm")
SPRING = film("a/a5/Spring_-_Blender_Open_Movie.webm/Spring_-_Blender_Open_Movie.webm")
SPRITE = film("7/76/Sprite_Fright_-_Blender_Open_Movie-full_movie.webm/Sprite_Fright_-_Blender_Open_Movie-full_movie.webm")
COMMONS = "https://thumb.wikimedia.org/wikipedia/commons/thumb"

LIVE_CATEGORIES = ["Movies", "Kids & Family", "Sci-Fi", "Animation", "Entertainment"]
# (name, logo, category, stream, catch-up days). A stream can be HLS or a plain video file: the
# app's default Xtream live format is MPEG-TS, and it falls back to whatever the link serves.
CHANNELS = [
    ("Open Cinema", "opencinema", 0, SINTEL, 3), ("Weekend Matinee", "matinee", 0, BBB, 0),
    ("Night Owl Movies", "nightowl", 0, TOS, 2), ("Toon Garden", "toongarden", 1, BUNNY, 3),
    ("Little Explorers", "explorers", 1, SPRING, 0), ("Sci-Fi Central", "scificentral", 2, TOS, 3),
    ("Future Shock", "futureshock", 2, COSMOS, 0), ("Animation Station", "animation", 3, SPRITE, 2),
    ("Pixel Lab", "pixellab", 3, ELEPHANTS, 0), ("Indie Shorts", "indieshorts", 4, SPRING, 0),
    ("Studio Stories", "studiostories", 4, SINTEL, 0), ("Classic Reels", "classicreels", 4, ELEPHANTS, 0),
]
SHOWS = [
    ["Feature Presentation", "Premiere Night", "Director's Cut", "The Late Movie", "Box Office Countdown"],
    ["Morning Toons", "Story Time", "Cartoon Club", "Weekend Adventures", "Bedtime Tales"],
    ["Future Worlds", "Robots & Rockets", "Deep Space Hour", "Time Travel Theatre", "Alien Encounters"],
    ["Frame by Frame", "Animation Showcase", "Sketch to Screen", "Studio Shorts", "Pixels in Motion"],
    ["Indie Spotlight", "Festival Picks", "Behind the Scenes", "Making Of", "Late Night Shorts"],
]

VOD_CATEGORIES = ["Blender Open Movies", "Animation", "Sci-Fi"]
# Films and posters: Blender Foundation (CC BY 2.5/3.0/4.0; Cosmos Laundromat CC BY-SA 3.0), via
# Wikimedia Commons.
MOVIES = [
    dict(name="Big Buck Bunny", year="2008", cat=1, ext="webm", url=BUNNY, secs=635, rating="6.4",
         poster=f"{COMMONS}/c/c5/Big_buck_bunny_poster_big.jpg/960px-Big_buck_bunny_poster_big.jpg",
         genre="Animation, Comedy", director="Sacha Goedegebure", cast="",
         plot="A large and lovable rabbit deals with three tiny bullies, led by a flying squirrel, who are determined to spoil his day."),
    dict(name="Sintel", year="2010", cat=0, ext="webm", url=SINTEL, secs=888, rating="7.4",
         poster="https://upload.wikimedia.org/wikipedia/commons/8/8f/Sintel_poster.jpg",
         genre="Animation, Fantasy", director="Colin Levy", cast="Halina Reijn, Thom Hoffman",
         plot="A lonely young woman befriends a baby dragon she calls Scales. When he is taken, she sets out on a dangerous quest to find him."),
    dict(name="Tears of Steel", year="2012", cat=2, ext="webm", url=TOS, secs=734, rating="6.1",
         poster=f"{COMMONS}/7/70/Tos-poster.png/960px-Tos-poster.png",
         genre="Sci-Fi, Action", director="Ian Hubert", cast="Derek de Lint, Sergio Hasselbaink, Vanja Rukavina, Denise Rebergen",
         plot="In a future Amsterdam, a group of warriors and scientists tries to save the world from destructive robots."),
    dict(name="Elephants Dream", year="2006", cat=0, ext="webm", url=ELEPHANTS, secs=658, rating="6.5",
         poster=f"{COMMONS}/6/6a/Elephants_Dream_-_Final_Poster_Source.png/960px-Elephants_Dream_-_Final_Poster_Source.png",
         genre="Animation, Sci-Fi", director="Bassam Kurdali", cast="Tygo Gernandt, Cas Jansen",
         plot="Two strange characters explore a capricious and seemingly infinite machine: Proog, a tour guide of sorts, and his sceptical protégé Emo."),
    dict(name="Cosmos Laundromat", year="2015", cat=1, ext="webm", url=COSMOS, secs=731, rating="7.1",
         poster=f"{COMMONS}/c/c5/CosmosLaundromatPoster.jpg/960px-CosmosLaundromatPoster.jpg",
         genre="Animation, Comedy", director="Mathieu Auvray", cast="",
         plot="On a desolate island, a weary sheep named Franck meets a quirky salesman who offers him the gift of a lifetime."),
    dict(name="Spring", year="2019", cat=1, ext="webm", url=SPRING, secs=464, rating="7.6",
         poster=f"{COMMONS}/2/25/Spring2019AlphaPosterBlender.jpg/960px-Spring2019AlphaPosterBlender.jpg",
         genre="Animation, Fantasy", director="Andy Goralczyk", cast="",
         plot="A shepherd girl and her dog face ancient spirits in order to continue the cycle of life."),
    dict(name="Sprite Fright", year="2021", cat=1, ext="webm", url=SPRITE, secs=630, rating="7.0",
         poster=f"{COMMONS}/e/e5/Sprite_Fright-movie_poster.jpg/960px-Sprite_Fright-movie_poster.jpg",
         genre="Animation, Horror, Comedy", director="Matthew Luhn", cast="",
         plot="A group of rowdy teenagers on a trip into the woods meets a community of mushroom sprites who are not as gentle as they look."),
]
SERIES = dict(id="1", name="Open Movie Shorts", year="2024", rating="7.2", genre="Animation, Anthology",
              plot="An anthology of the Blender Studio's open movies, one film per episode.",
              seasons={1: [0, 3, 2], 2: [1, 4, 5, 6]})  # indexes into MOVIES

STARTED = int(time.time())
POSTERS = {}  # poster index -> (content type, bytes), kept in memory only


def guide():
    """Programmes for every channel from two days ago to two days ahead, the same on every call."""
    rng = random.Random(42)
    start = STARTED - STARTED % 1800 - 2 * 86400
    out = {}
    for i, (name, _, cat, _, _) in enumerate(CHANNELS):
        t, items = start, []
        while t < STARTED + 2 * 86400:
            length = rng.choice([1800, 1800, 3600, 5400])
            title = rng.choice(SHOWS[cat]) if rng.random() < 0.7 else rng.choice(MOVIES)["name"]
            items.append((t, t + length, title, f"{title} on {name}. Demo programme generated by the Tuneline demo provider."))
            t += length
        out[i] = items
    return out


GUIDE = guide()


def b64(s):
    return base64.b64encode(s.encode()).decode()


def xmltv():
    fmt = lambda t: datetime.fromtimestamp(t, timezone.utc).strftime("%Y%m%d%H%M%S +0000")
    esc = lambda s: s.replace("&", "&amp;").replace("<", "&lt;")
    lines = ['<?xml version="1.0" encoding="UTF-8"?>', "<tv>"]
    lines += [f'  <channel id="ch{i}"><display-name>{esc(c[0])}</display-name></channel>' for i, c in enumerate(CHANNELS)]
    for i, items in GUIDE.items():
        for a, b, title, desc in items:
            lines.append(f'  <programme start="{fmt(a)}" stop="{fmt(b)}" channel="ch{i}"><title>{esc(title)}</title><desc>{esc(desc)}</desc></programme>')
    lines.append("</tv>")
    return "\n".join(lines)


class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        url = urlparse(self.path)
        q = {k: v[0] for k, v in parse_qs(url.query).items()}
        parts = url.path.strip("/").split("/")
        if url.path == "/player_api.php":
            return self.json(self.api(q))
        if url.path == "/xmltv.php":
            return self.send(200, "application/xml", xmltv().encode())
        if parts[0] == "img" and len(parts) == 2 and (IMG_DIR / parts[1]).is_file():
            kind = "image/png" if parts[1].endswith(".png") else "image/jpeg"
            return self.send(200, kind, (IMG_DIR / parts[1]).read_bytes())
        if parts[0] == "poster" and len(parts) == 2 and parts[1].isdigit() and int(parts[1]) < len(MOVIES):
            return self.poster(int(parts[1]))
        stream_id = parts[-1].split(".")[0] if parts else ""
        if parts[0] == "live" and stream_id.isdigit() and int(stream_id) < len(CHANNELS):
            return self.redirect(CHANNELS[int(stream_id)][3])
        if parts[0] == "timeshift":
            return self.redirect(SPRING)
        if parts[0] in ("movie", "series") and stream_id.isdigit():
            n = int(stream_id) % 100
            if n < len(MOVIES):
                return self.redirect(MOVIES[n]["url"])
        self.send(404, "text/plain", b"not found")

    def api(self, q):
        base = f"http://{self.headers.get('Host', f'{HOST}:{PORT}')}"
        img = lambda name: f"{base}/img/{name}"
        poster = lambda i: f"{base}/poster/{i}"
        action = q.get("action")
        if action is None:
            now = int(time.time())
            return {"user_info": {"username": q.get("username", "demo"), "auth": 1, "status": "Active",
                                  "exp_date": str(now + 365 * 86400), "is_trial": "0", "active_cons": "0",
                                  "created_at": str(now - 30 * 86400), "max_connections": "4",
                                  "allowed_output_formats": ["m3u8", "ts"]},
                    "server_info": {"url": HOST, "port": str(PORT), "timezone": "UTC", "timestamp_now": now,
                                    "time_now": datetime.fromtimestamp(now, timezone.utc).strftime("%Y-%m-%d %H:%M:%S")}}
        if action == "get_live_categories":
            return [{"category_id": str(i + 1), "category_name": n, "parent_id": 0} for i, n in enumerate(LIVE_CATEGORIES)]
        if action == "get_live_streams":
            return [{"num": i + 1, "name": n, "stream_type": "live", "stream_id": i, "stream_icon": img(f"{logo}.png"),
                     "epg_channel_id": f"ch{i}", "category_id": str(cat + 1), "tv_archive": 1 if days else 0,
                     "tv_archive_duration": days} for i, (n, logo, cat, _, days) in enumerate(CHANNELS)]
        if action == "get_vod_categories":
            return [{"category_id": str(i + 1), "category_name": n, "parent_id": 0} for i, n in enumerate(VOD_CATEGORIES)]
        if action == "get_vod_streams":
            return [{"num": i + 1, "name": f"{m['name']} ({m['year']})", "stream_type": "movie", "stream_id": i,
                     "stream_icon": poster(i), "rating": m["rating"], "added": str(STARTED - i * 86400),
                     "category_id": str(m["cat"] + 1), "container_extension": m["ext"]} for i, m in enumerate(MOVIES)]
        if action == "get_vod_info":
            n = int(q.get("vod_id", "0")) % len(MOVIES)
            m = MOVIES[n]
            return {"info": {"movie_image": poster(n), "plot": m["plot"], "genre": m["genre"], "cast": m["cast"],
                             "director": m["director"], "releasedate": f"{m['year']}-01-01", "rating": m["rating"],
                             "duration_secs": m["secs"]},
                    "movie_data": {"stream_id": q.get("vod_id"), "name": m["name"], "container_extension": m["ext"]}}
        if action == "get_series_categories":
            return [{"category_id": "1", "category_name": "Anthologies", "parent_id": 0}]
        if action == "get_series":
            s = SERIES
            return [{"num": 1, "name": s["name"], "series_id": s["id"], "cover": img("series-open-movie-shorts.jpg"),
                     "plot": s["plot"], "genre": s["genre"], "releaseDate": f"{s['year']}-01-01", "rating": s["rating"],
                     "last_modified": str(STARTED), "category_id": "1"}]
        if action == "get_series_info":
            s = SERIES
            episodes = {str(season): [{"id": str(100 * season + n), "episode_num": k + 1, "season": season,
                                       "title": MOVIES[n]["name"], "container_extension": MOVIES[n]["ext"],
                                       "info": {"plot": MOVIES[n]["plot"], "duration_secs": MOVIES[n]["secs"],
                                                "movie_image": poster(n)}}
                                      for k, n in enumerate(films)] for season, films in s["seasons"].items()}
            return {"info": {"name": s["name"], "cover": img("series-open-movie-shorts.jpg"), "plot": s["plot"],
                             "genre": s["genre"], "releaseDate": f"{s['year']}-01-01", "rating": s["rating"]},
                    "episodes": episodes}
        if action == "get_short_epg":
            i = int(q.get("stream_id", "0")) % len(CHANNELS)
            now = int(time.time())
            upcoming = [p for p in GUIDE[i] if p[1] > now][: int(q.get("limit", "4"))]
            return {"epg_listings": [{"title": b64(t), "description": b64(d), "start_timestamp": str(a),
                                      "stop_timestamp": str(b)} for a, b, t, d in upcoming]}
        return []

    def poster(self, i):
        """Relays a Commons poster: Wikimedia refuses the app's browser-like User-Agent, not this one."""
        if i not in POSTERS:
            req = urllib.request.Request(MOVIES[i]["poster"], headers={"User-Agent": "TunelineDemo/0.1 (https://github.com/nishankk18/tuneline)"})
            with urllib.request.urlopen(req, timeout=20) as r:
                POSTERS[i] = (r.headers.get("Content-Type", "image/jpeg"), r.read())
        kind, body = POSTERS[i]
        self.send(200, kind, body)

    def json(self, obj):
        self.send(200, "application/json", json.dumps(obj).encode())

    def redirect(self, location):
        self.send_response(302)
        self.send_header("Location", location)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def send(self, code, kind, body):
        self.send_response(code)
        self.send_header("Content-Type", kind)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, fmt, *args):
        pass


def check():
    """`demo_provider.py --check`: every API action answers and every stream path resolves."""
    import http.client
    import threading
    server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()

    def get(path):
        conn = http.client.HTTPConnection("127.0.0.1", server.server_port)
        conn.request("GET", path)
        r = conn.getresponse()
        return r.status, r.read()

    api = lambda action: json.loads(get(f"/player_api.php?username=demo&password=demo&action={action}")[1])
    assert json.loads(get("/player_api.php?username=demo&password=demo")[1])["user_info"]["auth"] == 1
    assert len(api("get_live_streams")) == len(CHANNELS) and len(api("get_vod_streams")) == len(MOVIES)
    assert api("get_vod_info&vod_id=2")["info"]["director"] == "Ian Hubert"
    episodes = api("get_series_info&series_id=1")["episodes"]
    assert sum(len(e) for e in episodes.values()) == 7
    assert api("get_short_epg&stream_id=3&limit=2")["epg_listings"]
    assert get("/xmltv.php")[1].count(b"<programme") > 100
    for path in ["/live/u/p/0.ts", "/movie/u/p/1.webm", "/series/u/p/205.webm", "/timeshift/u/p/60/2026-01-01:10-00/0.ts"]:
        assert get(path)[0] == 302, path
    assert get("/img/opencinema.png")[0] == 200 and get("/live/u/p/99.ts")[0] == 404
    server.shutdown()
    print("demo provider OK")


if __name__ == "__main__":
    import sys
    if "--check" in sys.argv:
        check()
    else:
        print(f"Tuneline demo provider on http://{HOST}:{PORT} (emulator: http://10.0.2.2:{PORT})")
        ThreadingHTTPServer((HOST, PORT), Handler).serve_forever()

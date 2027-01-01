#!/usr/bin/env python3
"""Faux serveur Frigate pour essayer l'application sans caméras.

    pip install aiohttp pillow      (ffmpeg doit être installé)
    python3 mock_frigate.py --cameras 24 --port 5000

Toutes les caméras ont un direct H.264, sauf une sur cinq (absente de go2rtc)
et la dernière, dont le direct est déclaré mais échoue. Chaque caméra a 120 événements ;
un sur quatre est une alerte, et un sur cinq n'a pas d'enregistrement.
"""
import argparse
import asyncio
import io
import json
import subprocess
import tempfile
import time

from aiohttp import WSMsgType, web
from PIL import Image, ImageDraw

p = argparse.ArgumentParser()
p.add_argument("--cameras", type=int, default=24)
p.add_argument("--port", type=int, default=5000)
args = p.parse_args()

IDS = [f"camera_{i:02d}" for i in range(1, args.cameras + 1)]
STREAMS = {c: ["mock"] for i, c in enumerate(IDS, 1) if i % 5}
STREAMS.update({c + "_sub": ["mock"] for c in STREAMS})
BROKEN = IDS[-1]


async def config(_):
    cams = {
        c: {
            "enabled": True,
            "ui": {"order": i, "dashboard": True},
            "detect": {"width": 1280, "height": 720},
            "objects": {"track": LABELS},
            "live": {"streams": {"Principal": c, "Secondaire": c + "_sub"} if c in STREAMS else {c: c}},
        }
        for i, c in enumerate(IDS)
    }
    return web.json_response({"cameras": cams, "go2rtc": {"streams": STREAMS}})


async def stats(_):
    """La dernière caméra ne donne plus d'image."""
    return web.json_response({
        "cameras": {c: {"camera_fps": 0.0 if c == BROKEN else 5.0} for c in IDS},
        "detectors": {"cpu": {"inference_speed": 12.3}},
        "cpu_usages": {"frigate.full_system": {"cpu": "23.4", "mem": "41.0"}},
        "gpu_usages": {"intel-vaapi": {"gpu": "7.0%", "mem": "-%"}},
        "service": {"uptime": int(time.time() - START) + 300, "version": "0.18.4",
                    "storage": {"/media/frigate/recordings": {"total": 1907729.0, "used": 1430796.0, "free": 476933.0}}},
    })


async def latest(request):
    cam = request.match_info["camera"]
    if cam not in IDS:
        raise web.HTTPNotFound()
    h = int(request.query.get("height", 720))
    w = h * 16 // 9
    n = IDS.index(cam)
    img = Image.new("RGB", (w, h), (30 + n * 37 % 120, 40 + n * 53 % 110, 60 + n * 71 % 120))
    d = ImageDraw.Draw(img)
    x = int(time.time() * 40) % w
    d.rectangle([x, h // 2, x + h // 8, h // 2 + h // 8], fill=(255, 255, 255))
    d.text((w // 10, h // 6), f"{cam} {time.strftime('%H:%M:%S')}", fill="white", font_size=h // 10)
    out = io.BytesIO()
    img.save(out, "JPEG", quality=70)
    return web.Response(body=out.getvalue(), content_type="image/jpeg")


START = time.time()
CLIP = tempfile.TemporaryDirectory()
LABELS = ["person", "car", "cat", "dog", "package"]
SEEN = set()


def event(cam, i):
    start = START - 60 - i * 3000 - IDS.index(cam) * 100
    return {"id": f"{start:.6f}-{cam}", "camera": cam, "label": LABELS[i % 5], "sub_label": None,
            "start_time": start, "end_time": start + 12, "has_clip": i % 5 != 4, "has_snapshot": True}


def wanted(request, e):
    """Applique les filtres communs aux événements et aux alertes."""
    q = request.query
    cams, labels = q.get("cameras", "all"), q.get("labels", "all")
    return (float(q.get("after", 0)) < e["start_time"] < float(q.get("before", time.time()))
            and (cams == "all" or e["camera"] in cams.split(","))
            and (labels == "all" or e["label"] in labels.split(",")))


async def viewed(request):
    SEEN.update((await request.json())["ids"])
    return web.json_response({"success": True})


async def events(request):
    found = [e for c in IDS for e in (event(c, i) for i in range(120)) if wanted(request, e)]
    found.sort(key=lambda e: -e["start_time"])
    return web.json_response(found[:int(request.query.get("limit", 100))])


async def review(request):
    found = []
    for cam in IDS:
        for i in range(120):
            e = event(cam, i)
            severity = "detection" if i % 4 else "alert"
            if request.query.get("reviewed") == "0" and e["id"] in SEEN:
                continue
            if wanted(request, e) and request.query.get("severity", severity) == severity:
                found.append({"id": e["id"], "camera": cam, "start_time": e["start_time"], "end_time": e["end_time"],
                              "severity": severity, "has_been_reviewed": e["id"] in SEEN,
                              "thumb_path": f"/media/frigate/clips/review/thumb-{cam}-{e['id']}.webp",
                              "data": {"objects": [e["label"]], "audio": []}})
    found.sort(key=lambda r: -r["start_time"])
    return web.json_response(found[:int(request.query.get("limit", len(found)))])


async def event_image(request):
    name = request.match_info["name"]
    img = Image.new("RGB", (320, 180), tuple(60 + hash(name + c) % 120 for c in "rgb"))
    ImageDraw.Draw(img).ellipse([130, 40, 190, 160], fill="white")
    out = io.BytesIO()
    img.save(out, "WEBP" if request.path.endswith("webp") else "JPEG")
    return web.Response(body=out.getvalue())


async def recordings(request):
    """Enregistre en continu depuis deux jours, avec une interruption d'une heure il y a deux heures."""
    after, before = float(request.query["after"]), float(request.query["before"])
    first = int(max(after, START - 2 * 86400) // 10 * 10)
    last = int(min(before, time.time() - 20))
    return web.json_response([
        {"start_time": t, "end_time": t + 10, "duration": 10} for t in range(first, last, 10)
        if not START - 10800 < t < START - 7200
    ])


async def motion(request):
    """Du mouvement par vagues, sur 30 secondes à la fois."""
    after, before = float(request.query["after"]), min(float(request.query["before"]), time.time())
    first = int(max(after, START - 2 * 86400) // 30 * 30)
    return web.json_response([
        {"start_time": t, "motion": float(max(0, (t // 30 * 37) % 100 - 100 * (t // 600 % 3))), "camera": request.query["cameras"]}
        for t in range(first, int(before), 30)
    ])


async def previews(request):
    """Une vidéo par heure finie : toujours la même, d'une image toutes les 30 secondes."""
    m = request.match_info
    after, before = max(float(m["start"]), START - 2 * 86400), min(float(m["end"]), time.time() // 3600 * 3600)
    hours = range(int(after // 3600 * 3600), int(before), 3600)
    if not hours:
        return web.json_response({"success": False, "message": "No previews found."}, status=404)
    return web.json_response([{"camera": m["camera"], "src": f"/clips/previews/{m['camera']}/{t}.0-{t + 3600}.0.mp4",
                               "type": "video/mp4", "start": float(t), "end": t + 3600.0} for t in hours])


async def preview_frames(request):
    m = request.match_info
    first = int(max(float(m["start"]), time.time() // 3600 * 3600))
    return web.json_response([f"preview_{m['camera']}-{t}.0.webp" for t in range(first, int(min(float(m["end"]), time.time())), 30)])


EXPORTS = []


async def export(request):
    """Note l'enregistrement gardé. Sa vidéo est toujours le même morceau."""
    m, start = request.match_info, float(request.match_info["start"])
    name = f"{m['camera']}_{len(EXPORTS)}"
    EXPORTS.insert(0, {"id": name, "camera": m["camera"], "name": (await request.json()).get("name"), "date": int(start),
                       "video_path": f"/media/frigate/exports/{name}.mp4",
                       "thumb_path": f"/media/frigate/clips/export/{name}.webp", "in_progress": False})
    return web.json_response({"success": True, "message": "Starting export of recording."})


async def export_file(_):
    """La vidéo gardée, en un seul fichier."""
    path = f"{CLIP.name}/export.mp4"
    with open(path, "wb") as out:
        for part in ("init.mp4", "index0.m4s"):
            with open(f"{CLIP.name}/{part}", "rb") as source:
                out.write(source.read())
    return web.FileResponse(path)


async def vod(request):
    """Répète le même morceau de 10 secondes pour couvrir la durée demandée."""
    name = request.match_info["file"]
    if name != "index.m3u8":
        return web.FileResponse(f"{CLIP.name}/{name}")
    length = float(request.match_info["end"]) - float(request.match_info["start"])
    parts = '#EXT-X-DISCONTINUITY\n#EXT-X-MAP:URI="init.mp4"\n#EXTINF:10.0,\nindex0.m4s\n' * max(1, round(length / 10))
    return web.Response(content_type="application/vnd.apple.mpegurl", text=(
        f"#EXTM3U\n#EXT-X-VERSION:7\n#EXT-X-TARGETDURATION:10\n#EXT-X-PLAYLIST-TYPE:VOD\n{parts}#EXT-X-ENDLIST\n"))


def make_clip():
    """Un seul enregistrement pour tous, en HLS fMP4 comme Frigate."""
    subprocess.run([
        "ffmpeg", "-loglevel", "error",
        "-f", "lavfi", "-i", "testsrc2=size=1280x720:rate=15", "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=48000",
        "-t", "10", "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", "-g", "15", "-c:a", "aac",
        "-f", "hls", "-hls_time", "10", "-hls_playlist_type", "vod", "-hls_segment_type", "fmp4",
        "-master_pl_name", "master.m3u8", f"{CLIP.name}/index.m3u8",
    ], check=True)
    subprocess.run([
        "ffmpeg", "-loglevel", "error", "-f", "lavfi", "-i", "testsrc=size=320x180:rate=1/30", "-t", "3600",
        "-c:v", "libx264", "-g", "40", "-bf", "0", "-pix_fmt", "yuv420p", "-movflags", "+faststart", f"{CLIP.name}/preview.mp4",
    ], check=True)


async def mse(request):
    ws = web.WebSocketResponse()
    await ws.prepare(request)
    src = request.query.get("src", "")
    msg = await ws.receive()
    if msg.type != WSMsgType.TEXT or json.loads(msg.data).get("type") != "mse":
        return ws
    print("direct:", src, json.loads(msg.data)["value"], flush=True)
    if src not in STREAMS or src == BROKEN:
        await ws.send_json({"type": "error", "value": "mse: stream not found"})
        await ws.close()
        return ws
    await ws.send_json({"type": "mse", "value": 'video/mp4; codecs="avc1.640029,mp4a.40.2"'})
    size = "640x360" if src.endswith("_sub") else "1280x720"
    proc = await asyncio.create_subprocess_exec(
        "ffmpeg", "-loglevel", "error", "-re",
        "-f", "lavfi", "-i", f"testsrc2=size={size}:rate=15",
        "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=48000",
        "-c:v", "libx264", "-preset", "ultrafast", "-tune", "zerolatency", "-pix_fmt", "yuv420p", "-g", "15",
        "-c:a", "aac", "-f", "mp4", "-movflags", "frag_every_frame+empty_moov+default_base_moof",
        "-flush_packets", "1", "pipe:1",
        stdout=asyncio.subprocess.PIPE,
    )
    try:
        while data := await proc.stdout.read(65536):
            await ws.send_bytes(data)
    except (ConnectionError, asyncio.CancelledError):
        pass
    finally:
        if proc.returncode is None:
            proc.kill()
        await proc.wait()
        print("direct fermé:", src, flush=True)
    return ws


app = web.Application()
app.add_routes([
    web.get("/api/config", config),
    web.get("/api/stats", stats),
    web.get("/api/{camera}/latest.jpg", latest),
    web.get("/live/mse/api/ws", mse),
    web.get("/api/events", events),
    web.get("/api/events/{name}/{file}", event_image),
    web.get("/api/review", review),
    web.post("/api/reviews/viewed", viewed),
    web.get("/api/review/activity/motion", motion),
    web.get("/api/preview/{name}/thumbnail.webp", event_image),
    web.get("/api/preview/{camera}/start/{start}/end/{end}", previews),
    web.get("/api/preview/{camera}/start/{start}/end/{end}/frames", preview_frames),
    web.get("/clips/previews/{camera}/{name}", lambda _: web.FileResponse(f"{CLIP.name}/preview.mp4")),
    web.get("/api/{camera}/recordings", recordings),
    web.get("/clips/review/{name}", event_image),
    web.post("/api/export/{camera}/start/{start}/end/{end}", export),
    web.get("/api/exports", lambda _: web.json_response(EXPORTS)),
    web.get("/clips/export/{name}", event_image),
    web.get("/exports/{name}", export_file),
    web.get("/vod/{camera}/start/{start}/end/{end}/{file}", vod),
])
make_clip()
web.run_app(app, port=args.port)

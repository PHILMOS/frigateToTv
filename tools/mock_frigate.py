#!/usr/bin/env python3
"""Faux serveur Frigate pour essayer l'application sans caméras.

    pip install aiohttp pillow      (ffmpeg doit être installé)
    python3 mock_frigate.py --cameras 24 --port 5000

Toutes les caméras ont un direct H.264, sauf une sur cinq (absente de go2rtc)
et la dernière, dont le direct est déclaré mais échoue.
"""
import argparse
import asyncio
import io
import json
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
            "live": {"streams": {"Principal": c, "Secondaire": c + "_sub"} if c in STREAMS else {c: c}},
        }
        for i, c in enumerate(IDS)
    }
    return web.json_response({"cameras": cams, "go2rtc": {"streams": STREAMS}})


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
    web.get("/api/{camera}/latest.jpg", latest),
    web.get("/live/mse/api/ws", mse),
])
web.run_app(app, port=args.port)

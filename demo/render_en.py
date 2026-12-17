# Renders the demo animation to frames with headless Chrome over the DevTools
# protocol (deterministic: each frame calls window.__seek(t)), then muxes the
# frames + music.wav into projv_demo_en.mp4 with ffmpeg (imageio_ffmpeg).
import asyncio
import base64
import json
import os
import subprocess
import sys
import time
import urllib.request

import websockets

CHROME = r"C:\Program Files\Google\Chrome\Application\chrome.exe"
ROOT = os.path.dirname(os.path.abspath(__file__))
PAGE = "file:///" + os.path.join(ROOT, "web_en", "index.html").replace("\\", "/")
PORT = 9333
FPS = 30
DUR = 32.0


def start_chrome():
    prof = os.path.join(ROOT, ".chrome-profile")
    args = [CHROME, "--headless=new", "--disable-gpu", "--hide-scrollbars",
            "--force-device-scale-factor=1", "--window-size=1920,1080",
            "--remote-debugging-port=%d" % PORT, "--user-data-dir=" + prof,
            "--allow-file-access-from-files", "--no-first-run",
            "--no-default-browser-check", "--disable-extensions", "--mute-audio", PAGE]
    return subprocess.Popen(args, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def find_ws():
    for _ in range(80):
        try:
            with urllib.request.urlopen("http://127.0.0.1:%d/json/list" % PORT, timeout=1) as r:
                targets = json.loads(r.read().decode("utf-8"))
            for t in targets:
                if t.get("type") == "page" and "index.html" in t.get("url", ""):
                    return t["webSocketDebuggerUrl"]
        except Exception:
            pass
        time.sleep(0.4)
    raise SystemExit("chrome devtools not reachable")


async def render():
    proc = start_chrome()
    try:
        ws_url = find_ws()
        async with websockets.connect(ws_url, max_size=None) as ws:
            state = {"id": 0}

            async def send(method, params=None):
                state["id"] += 1
                mid = state["id"]
                await ws.send(json.dumps({"id": mid, "method": method, "params": params or {}}))
                while True:
                    msg = json.loads(await ws.recv())
                    if msg.get("id") == mid:
                        if "error" in msg:
                            raise RuntimeError(method + ": " + str(msg["error"]))
                        return msg.get("result", {})

            await send("Page.enable")
            await send("Runtime.enable")
            await send("Emulation.setDeviceMetricsOverride",
                       {"width": 1920, "height": 1080, "deviceScaleFactor": 1, "mobile": False})
            await send("Runtime.evaluate",
                       {"expression": "window.__ready()", "awaitPromise": True, "returnByValue": True})

            frames_dir = os.path.join(ROOT, "frames_en")
            os.makedirs(frames_dir, exist_ok=True)
            preview = [a for a in sys.argv[1:]]
            if preview:
                os.makedirs(os.path.join(ROOT, "preview_en"), exist_ok=True)
                for s in preview:
                    await send("Runtime.evaluate", {"expression": "window.__seek(%s)" % s})
                    await send("Runtime.evaluate", {
                        "expression": "new Promise(function(r){requestAnimationFrame(function(){requestAnimationFrame(function(){r(1)})})})",
                        "awaitPromise": True})
                    shot = await send("Page.captureScreenshot", {"format": "jpeg", "quality": 88})
                    with open(os.path.join(ROOT, "preview_en", "t" + s.replace(".", "_") + ".jpg"), "wb") as f:
                        f.write(base64.b64decode(shot["data"]))
                    print("preview_en", s)
                return
            n = int(DUR * FPS)
            t0 = time.time()
            for i in range(n):
                t = i / FPS
                await send("Runtime.evaluate", {"expression": "window.__seek(%.4f)" % t})
                await send("Runtime.evaluate", {
                    "expression": "new Promise(function(r){requestAnimationFrame(function(){requestAnimationFrame(function(){r(1)})})})",
                    "awaitPromise": True})
                shot = await send("Page.captureScreenshot", {"format": "jpeg", "quality": 92})
                data = base64.b64decode(shot["data"])
                with open(os.path.join(frames_dir, "f%05d.jpg" % i), "wb") as f:
                    f.write(data)
                if i % 60 == 0:
                    print("frame %d / %d  (%.0fs)" % (i, n, time.time() - t0), flush=True)
            print("frames done in %.1fs" % (time.time() - t0))
    finally:
        proc.terminate()
        try:
            proc.wait(timeout=5)
        except Exception:
            proc.kill()


def mux():
    import imageio_ffmpeg
    ff = imageio_ffmpeg.get_ffmpeg_exe()
    out = os.path.join(ROOT, "projv_demo_en.mp4")
    cmd = [ff, "-y", "-framerate", str(FPS),
           "-i", os.path.join(ROOT, "frames_en", "f%05d.jpg"),
           "-i", os.path.join(ROOT, "music.wav"),
           "-c:v", "libx264", "-preset", "medium", "-crf", "18", "-pix_fmt", "yuv420p",
           "-c:a", "aac", "-b:a", "160k", "-movflags", "+faststart", "-shortest", out]
    subprocess.run(cmd, check=True)
    print("wrote", out)


if __name__ == "__main__":
    asyncio.run(render())
    if not sys.argv[1:]:
        mux()

# Renders the README preview GIFs from the two demo videos (palette-optimised).
# GitHub can only play a video inline when it was uploaded through its web editor
# (a user-attachments URL); an animated GIF committed to the repo plays everywhere.
#
#   python make_gifs.py
#
# Needs: imageio-ffmpeg (bundles ffmpeg).
import os
import subprocess

import imageio_ffmpeg

ROOT = os.path.dirname(os.path.abspath(__file__))
FF = imageio_ffmpeg.get_ffmpeg_exe()
WIDTH = 880
FPS = 10
COLORS = 160

PAIRS = [
    ("projv_demo_en.mp4", "demo_preview_en.gif"),
    ("projv_demo.mp4", "demo_preview_zh.gif"),
]

for src, dst in PAIRS:
    src_path = os.path.join(ROOT, src)
    dst_path = os.path.join(ROOT, dst)
    vf = (
        "fps=%d,scale=%d:-1:flags=lanczos,split[a][b];"
        "[a]palettegen=max_colors=%d:stats_mode=diff[p];"
        "[b][p]paletteuse=dither=bayer:bayer_scale=4:diff_mode=rectangle"
    ) % (FPS, WIDTH, COLORS)
    subprocess.run([FF, "-y", "-loglevel", "error", "-i", src_path, "-vf", vf, dst_path], check=True)
    print("%-22s %6.2f MB" % (dst, os.path.getsize(dst_path) / 1048576.0))

#!/usr/bin/env python3
"""Ubah foto kamu jadi icon APK + background HD.

Pakai (butuh: pip install pillow):
    python tools/make_images.py icon_source.jpg background_source.jpg

- icon_source      : gambar apa saja (di-crop persegi dari tengah, atur CROP_Y_SHIFT bila perlu)
- background_source: gambar lebar; di-upscale bertahap ke 2160x1080 + sharpen halus
Hasil ditulis langsung ke app/src/main/res/.
"""
import os, sys
from PIL import Image, ImageFilter

RES = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res")
CROP_Y_SHIFT = 0.0   # -1.0 (atas) .. 1.0 (bawah): geser area crop persegi untuk icon

def make_icon(path):
    im = Image.open(path).convert("RGB")
    w, h = im.size
    s = min(w, h)
    x0 = (w - s) // 2
    y0 = int((h - s) / 2 * (1 + CROP_Y_SHIFT))
    sq = im.crop((x0, y0, x0 + s, y0 + s)).resize((512, 512), Image.LANCZOS)
    for d, px in {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}.items():
        out = os.path.join(RES, "mipmap-" + d)
        os.makedirs(out, exist_ok=True)
        sq.resize((px, px), Image.LANCZOS).save(os.path.join(out, "ic_launcher.png"))
    print("icon OK")

def make_bg(path):
    im = Image.open(path).convert("RGB")
    for target in [(im.width * 2, im.height * 2), (2160, 1080)]:
        im = im.resize(target, Image.LANCZOS)
        im = im.filter(ImageFilter.UnsharpMask(radius=1.6, percent=70, threshold=2))
    im.save(os.path.join(RES, "drawable-nodpi", "bg_launcher.jpg"), quality=90, subsampling=0)
    print("background OK", im.size)

if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    make_icon(sys.argv[1])
    make_bg(sys.argv[2])

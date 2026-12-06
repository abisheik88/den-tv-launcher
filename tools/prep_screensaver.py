"""Crop to 16:9, resize to 1920x1080, darken slightly, save as clean JPEGs (no EXIF)."""
import sys, pathlib
from PIL import Image, ImageEnhance, ImageOps
src, dst = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
dst.mkdir(parents=True, exist_ok=True)
for n, f in enumerate(sorted(p for p in src.iterdir() if p.suffix.lower() in ('.jpg', '.jpeg', '.png', '.webp')), 1):
    im = ImageOps.exif_transpose(Image.open(f)).convert('RGB')
    im = ImageOps.fit(im, (1920, 1080), Image.LANCZOS, centering=(0.5, 0.4))
    im = ImageEnhance.Brightness(im).enhance(0.85)
    out = dst / f"{n:02d}-{f.stem[:40]}.jpg"
    im.save(out, 'JPEG', quality=88, optimize=True, progressive=True)
    print(f"{f.name} {Image.open(f).size} -> {out.name} {out.stat().st_size//1024} KB")

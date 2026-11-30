"""Collect unretouched frames from one successful gallery run for a same-camera art review."""
import argparse
import hashlib
import json
import re
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont


def motion_strip(run, output, stem, log):
    samples = [(name, int(tick)) for name, tick in re.findall(r"FROST_GALLERY_FRAME (gallery-motion-\d+) (\d+)", log)]
    if len(samples) < 6:
        raise ValueError("Six native canopy frames are required")
    strip = Image.new("RGB", (3*340, 2*234), "#172128")
    draw = ImageDraw.Draw(strip)
    for index in range(6):
        name, tick = min(samples, key=lambda pair: abs(pair[1]-index*samples[-1][1]/5))
        path, = (run / "screenshots").glob("*" + name + ".png")
        row, col = divmod(index, 3)
        x, y = 340*col, 234*row
        with Image.open(path) as raw:
            strip.paste(raw.convert("RGB").resize((340,212),Image.Resampling.LANCZOS), (x,y))
        draw.text((x+6,y+213), f"tick {tick}", fill="#e6e9d4", font=ImageFont.load_default(size=15))
    strip.save(output / (stem + "-motion.webp"), quality=94)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("run", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("stem", help="Name identifying this round and lighting profile")
    args = parser.parse_args()
    log = (args.run / "game.log").read_text(encoding="utf8", errors="replace")
    for marker in ("FROST_GALLERY_PASS", "FROST_GALLERY_RITE_PASS", "PIXEL_STATION_STUDY_PASS", "BUILD SUCCESSFUL"):
        if marker not in log:
            raise ValueError(f"{args.run.name}: missing {marker}")
    sequence = [(n, int(t)) for n, t in re.findall(r"FROST_RITE_FRAME (gallery-06-snow-rite-\d+) (\d+)", log)]
    if not sequence:
        raise ValueError("Missing paid rite sequence")
    event, tick = min(sequence, key=lambda pair: abs(pair[1] - 16))
    shots = [
        ("Trailhead", "gallery-01-frost-cirque"), ("Canopy at dusk", "gallery-02-sanctuary-at-dusk"),
        ("Refuge soil", "pixel-study-04-refuge-soil"), ("Crystal vein", "gallery-03-working-crystal-vein"),
        ("Workshop", "gallery-04-ritual-terrace"), (f"Paid rite / tick {tick}", event),
        ("Blocked output", "pixel-study-01-blocked"), ("Delivered output", "pixel-study-02-delivery"),
        ("Focused sector", "pixel-study-03-tuning"),
    ]
    args.output.mkdir(parents=True, exist_ok=True)
    width, height, caption = 480, 300, 28
    sheet = Image.new("RGB", (3 * width, 3 * (height + caption)), "#172128")
    draw = ImageDraw.Draw(sheet)
    font = ImageFont.load_default(size=17)
    manifest = {"run": args.run.name, "photon": "FROST_SHADER_PROFILE_PASS" in log, "frames": []}
    for i, (label, basename) in enumerate(shots):
        files = list((args.run / "screenshots").glob(f"*{basename}.png"))
        if len(files) != 1:
            raise ValueError(f"{basename}: expected one frame, found {len(files)}")
        img = files[0]
        row, col = divmod(i, 3)
        x, y = col * width, row * (height + caption)
        with Image.open(img) as frame:
            if frame.size != (1440, 900):
                raise ValueError(f"{img.name}: unexpected dimensions")
            sheet.paste(frame.convert("RGB").resize((width, height), Image.Resampling.LANCZOS), (x, y))
        draw.text((x + 9, y + height + 3), label, fill="#e6e9d4", font=font)
        manifest["frames"].append({"title": label, "file": img.name, "sha256": hashlib.sha256(img.read_bytes()).hexdigest()})
    sheet.save(args.output / (args.stem + ".webp"), method=4, quality=93)
    motion_strip(args.run, args.output, args.stem, log)
    (args.output / (args.stem + ".json")).write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf8")


if __name__ == "__main__":
    main()

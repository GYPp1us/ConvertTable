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
    detail = Image.new("RGB", (3*302, 2*387), "#172128")
    detail_draw = ImageDraw.Draw(detail)
    frames = []
    for index in range(6):
        name, tick = min(samples, key=lambda pair: abs(pair[1]-index*samples[-1][1]/5))
        path, = (run / "screenshots").glob("*" + name + ".png")
        frames.append({"tick": tick, "file": path.name, "sha256": hashlib.sha256(path.read_bytes()).hexdigest()})
        row, col = divmod(index, 3)
        x, y = 340*col, 234*row
        with Image.open(path) as raw:
            strip.paste(raw.convert("RGB").resize((340,212),Image.Resampling.LANCZOS), (x,y))
            if raw.size != (960, 600):
                raise ValueError("Unexpected field of view for the fixed canopy crop")
            detail.paste(raw.convert("RGB").crop((362,35,664,400)), (col*302, row*387))
        detail_draw.text((col*302+6,row*387+365),f"tick {tick}",fill="#e6e9d4",font=ImageFont.load_default(size=15))
        draw.text((x+6,y+213), f"tick {tick}", fill="#e6e9d4", font=ImageFont.load_default(size=15))
    strip.save(output / (stem + "-motion.webp"), quality=94)
    detail.save(output / (stem + "-canopy.webp"), quality=95)
    return frames


def held_views(run, output, stem):
    hand = list((run / "screenshots").glob("*pixel-study-05-held-staff.png"))
    if not hand:
        return []
    first, = (run / "screenshots").glob("*gallery-05-observe-living-earth.png")
    third, = hand
    views = [("First person / main hand", first), ("Third person / main hand", third)]
    offhand = list((run / "screenshots").glob("*pixel-study-06-offhand-staff.png"))
    if offhand:
        left, = offhand
        side, = (run / "screenshots").glob("*pixel-study-07-offhand-profile.png")
        views.extend([("First person / off hand", left), ("Side view / off hand", side)])
    sheet = Image.new("RGB", (1440, 478 * (len(views)//2)), "#172128")
    draw = ImageDraw.Draw(sheet)
    frames = []
    for index, (label, path) in enumerate(views):
        row, col = divmod(index, 2)
        with Image.open(path) as raw:
            if raw.size != (1440, 900):
                raise ValueError(path)
            sheet.paste(raw.convert("RGB").resize((720, 450), Image.Resampling.LANCZOS), (720 * col, 478 * row))
        draw.text((720 * col + 8, 478 * row + 453), label, fill="#e6e9d4", font=ImageFont.load_default(size=17))
        frames.append({"title": label, "file": path.name, "sha256": hashlib.sha256(path.read_bytes()).hexdigest()})
    sheet.save(output / (stem + "-staff.webp"), quality=94, method=4)
    return frames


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
    manifest["canopyFrames"] = motion_strip(args.run, args.output, args.stem, log)
    manifest["staffViews"] = held_views(args.run, args.output, args.stem)
    (args.output / (args.stem + ".json")).write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf8", newline="\n")


if __name__ == "__main__":
    main()

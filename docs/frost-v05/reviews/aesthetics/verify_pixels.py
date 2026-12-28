#!/usr/bin/env python3
"""Recheck the frozen visual evidence. Reads only the allowlisted image blobs."""
from argparse import ArgumentParser
from collections import Counter
from csv import DictReader
from hashlib import sha256
from io import BytesIO
from pathlib import Path
import subprocess
from PIL import Image, ImageChops

HERE = Path(__file__).resolve().parent
PIN = "ccf3fb75e2edd469550031a480b5bcf82376ae93"
BASE = "docs/frost-v05/art-previews/renders/"
LEGACY = {f"assets/readme/{name}.png" for name in
          ("black_gold", "end", "sculk", "crystal_table", "catalyst_pedestal")}

def records(filename):
    with (HERE / "evidence" / filename).open(encoding="utf-8", newline="") as f:
        return list(DictReader(f))

def lum(color):
    c = [v / 255 for v in color]
    linear = [v / 12.92 if v <= .04045 else ((v + .055) / 1.055) ** 2.4 for v in c]
    return sum(a * b for a, b in zip(linear, (.2126, .7152, .0722)))

def contrast(a, b):
    lo, hi = sorted((lum(a), lum(b)))
    return (hi + .05) / (lo + .05)

def check(repo, pin):
    source = records("sources.csv")
    assert len(source) == 66
    atlas = {}
    for row in source:
        rel = row["frozen_repository_path"]
        assert ((rel.startswith(BASE) and ".." not in Path(rel).parts and
                 rel.endswith((".png", ".webp"))) or rel in LEGACY), rel
        data = subprocess.check_output(["git", "-C", str(repo), "cat-file", "blob", f"{pin}:{rel}"])
        assert sha256(data).hexdigest() == row["sha256"], rel
        with Image.open(BytesIO(data)) as im:
            im.load()
            assert im.size == (int(row["width"]), int(row["height"])), rel
            n=int(row["id"])
            if n in (26,27,31,32,33,34,35,36,37,38,39,40,57,58,59,60):
                atlas[n]=im.convert("RGB")
    for row in records("world-difference.csv"):
        a,b = atlas[int(row["observed_plate"])], atlas[int(row["scene_plate"])]
        if b.size != a.size:
            b = b.resize(a.size, Image.Resampling.BOX)
        diff = ImageChops.difference(a,b)
        box = tuple(int(row[key]) for key in ("x_start","y_start","x_stop_exclusive","y_stop_exclusive"))
        assert diff.getbbox() == box
        changed = sum(1 for px in diff.getdata() if px != (0,0,0))
        assert changed == int(row["changed_pixels"])
        x0,y0,x1,y1=box
        assert a.width*a.height-(x1-x0)*(y1-y0) == int(row["outside_bbox_pixels"])
        assert int(row["outside_bbox_changed_pixels"]) == 0
    for r in records("parchment-contrast.csv"):
        im = atlas[int(r["plate"])]
        box = tuple(int(r[key]) for key in ("x_start","y_start","x_stop_exclusive","y_stop_exclusive"))
        freq=Counter(im.crop(box).getdata())
        paper=freq.most_common(1)[0][0]
        ink={rgb:n for rgb,n in freq.items() if rgb!=paper}
        high=sum(n for rgb,n in ink.items() if contrast(paper,rgb)>=4.5)
        assert high==int(r["pixels_at_least_4.5_to_1"])
        assert sum(ink.values()) == int(r["non_paper_pixels"])
        assert round(max(contrast(paper,rgb) for rgb in ink),4) == float(r["strongest_ratio"])
    print("66/66 original image hashes & dimensions; 4/4 world difference boxes; 10/10 ink samples reproduced.")

if __name__=="__main__":
    p=ArgumentParser(description=__doc__)
    p.add_argument("--repo", type=Path,default=Path.cwd(),help="local Git repo with the frozen input commit")
    p.add_argument("--candidate", default=PIN, choices=[PIN])
    args=p.parse_args()
    check(args.repo,args.candidate)

"""Rasterize the seven hand-pixelled particle animations. Each character is one texel."""
import argparse
import json
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[2] / "src/main/resources/assets/convert_table"
# Ordered from deep outline through body, lit face, and pinpoint reflection.
ART = {
    "frost_shard": (("37596d", "568e9d", "98d9d8", "e1f2db"), (
        ("........","....12..","...142..","..1432..","..1321..",".2321...","..11....","........"),
        (".....2..","....41..","....1...","...231..","..232...","..11....","........","........"),
        ("........",".....3..","........","........","..21....","........","........","........"))),
    "willow_leaf": (("394f44","517964","83ad7a","c0d890"), (
        ("........",".....11.","...1231.","..12321.",".123321.",".12221..","..11....","........"),
        ("........",".....1..","....31..","...321..","..321...","..21....","........","........"),
        ("........","........","....2...","...31...","...1....","........","........","........"))),
    "rite_flake": (("386286","578ba0","99d4d2","f0edd3"), (
        ("...12...",".2.32.2.",".132231.","..3443..","12344321","..2332..",".21..12.","...21..."),
        ("...2....","...32.2.",".2.3.2..","..342...","1234321.","..23.2..",".2..2...","........"),
        ("........","...2....","........","..34....","...32...",".....2..","........","........"))),
    "forge_ember": (("753c32","ad5835","e39846","ffe09a"), (
        ("........","....21..","....32..","..2.321.","..23321.",".234432.","..2321..","...11..."),
        ("....2...","........","....32..","...231..","..342...","..21....","........","........"),
        ("........","...2....","........","....32..","....1...","........","........","........"))),
    "phase_chip": (("534475","785d9c","ac86cf","e0cee1"), (
        ("........","...12...","..1432..",".132.32.","..2..21.","..1321..","...21...","........"),
        ("........","....21..","...43...","..3..2..",".....2..","..21....","........","........"),
        ("........","........","....32..","........","..2.....","........","........","........"))),
    "soul_wick": (("224d60","286c76","50a99e","bce1bb"), (
        ("....21..","...231..","...32...","..2321..",".234321.",".123321.","..121...","........"),
        ("....21..","...32...","....2...","..232...","..341...","...21...","........","........"),
        ("........","....2...","........","...32...","...1....","........","........","........"))),
    "geode_spall": (("51456e","715a91","ad81b3","e6bfd2"), (
        ("........","...21...","..3431..","..3421..","..3221..","...21...","...1....","........"),
        ("........","....31..","...431..","...321..","...21...","..1.....","........","........"),
        ("........",".....2..","........","...32...","...1....","........","........","........"))),
}


def generate(root):
    textures = root / "textures/particle"
    descriptions = root / "particles"
    for directory in (textures, descriptions):
        directory.mkdir(parents=True, exist_ok=True)
    for name, (ramp, poses) in ART.items():
        palette = {str(i): tuple(bytes.fromhex(color)) + (255,) for i, color in enumerate(ramp, 1)}
        palette["."] = (0, 0, 0, 0)
        frames = []
        for index, rows in enumerate(poses):
            if len(rows) != 8 or any(len(row) != 8 for row in rows):
                raise ValueError(f"Invalid 8 by 8 cell in {name} frame {index}")
            image = Image.new("RGBA", (8, 8))
            image.putdata([palette[pixel] for row in rows for pixel in row])
            frame = f"{name}_{index}"
            image.save(textures / (frame + ".png"))
            frames.append("convert_table:" + frame)
        (descriptions / (name + ".json")).write_text(json.dumps({"textures": frames}, indent=2) + "\n", encoding="utf-8", newline="\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=ROOT)
    generate(parser.parse_args().out)

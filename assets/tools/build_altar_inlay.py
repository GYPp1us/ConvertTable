"""Bake the four hand-drawn material tiles used by the stations' moving voxel parts."""
from pathlib import Path
from PIL import Image


TILES = (
    ("cast", ("77776674", "75555553", "65545442", "65445443", "65455442", "65444432", "65333332", "43332221")),
    ("enamel", ("66777765", "66555665", "65555654", "55556554", "45555544", "44455443", "44344433", "33333322")),
    ("shale", ("55554554", "45443354", "44354443", "43555532", "55334443", "43454454", "54433543", "43344432")),
    ("facet", ("66666777", "66667776", "55667765", "55676555", "45665554", "45655544", "45554443", "44544433")),
)


def main():
    out = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/convert_table/textures/block/ritual'
    out.mkdir(parents=True, exist_ok=True)
    color = Image.new('RGBA', (16, 16))
    surface = Image.new('RGBA', color.size)
    normal = Image.new('RGBA', color.size)
    for i, (material, rows) in enumerate(TILES):
        def value(x, y):
            return int(rows[max(0, min(7, y))][max(0, min(7, x))])
        for y in range(8):
            for x in range(8):
                pos = (8 * (i % 2) + x, 8 * (i // 2) + y)
                v = value(x, y)
                channel = (99, 122, 149, 173, 196, 218, 239, 255)[v]
                color.putpixel(pos, (channel, channel, channel, 255))
                normal.putpixel(pos, (128 + 8*(value(x-1, y)-value(x+1, y)), 128 + 8*(value(x, y+1)-value(x, y-1)), 255, 215 + 5*v))
                smooth = {'cast': 121, 'enamel': 154, 'shale': 32, 'facet': 179}[material]
                surface.putpixel(pos, (smooth + 5*v, 230 if material == 'cast' else 12, 0, 255))
    for texture, suffix in ((color, ''), (normal, '_n'), (surface, '_s')):
        texture.save(out / f'inlay{suffix}.png')
    from export_refined_assets import END_SURFACES, fired_end_surface, material_maps, rgba, SOURCES
    source=SOURCES['end']/'textures'
    for name in END_SURFACES:
        diffuse=fired_end_surface(name,rgba(source/f'{name}.png'))
        normal,spec,_,_=material_maps('end',name,diffuse,rgba(source/f'{name}_s.png'))
        for pixels,suffix in ((diffuse,''),(normal,'_n'),(spec,'_s')):
            Image.fromarray(pixels).save(out.parent/'end'/f'{name}{suffix}.png')


if __name__ == '__main__':
    main()

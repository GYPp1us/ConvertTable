"""Author the six physical ground faces and the ritual implements on their native texel grid."""
import json
import random
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
ART = ROOT / "src/main/resources/assets/convert_table"
STAGES = ("moraine", "melt", "heather", "silverfir", "sanctuary", "scar")
GROUND = (
    ("425062", "667480", "919a9e", "b6bfc0", "e6ece8"),
    ("394e55", "52676a", "738982", "9ba997", "d8e7da"),
    ("3b4752", "526959", "70836b", "a5ae8a", "dce7cb"),
    ("384958", "49645f", "708575", "a3ac94", "dbecdc"),
    ("34485a", "436563", "628b7c", "a1bd9d", "dfefd3"),
    ("332f42", "494356", "625967", "85747c", "aaa2a6"),
)
def output(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

def sprite(path, size=16):
    path.parent.mkdir(parents=True, exist_ok=True)
    img = Image.new("RGBA", (size, size))
    return img, ImageDraw.Draw(img)

def ground(stage, side):
    palette = ["#" + color for color in GROUND[stage]]
    path = ART / "textures/block/frost" / (STAGES[stage] + ("_side.png" if side else "_top.png"))
    img, d = sprite(path)
    rng = random.Random(4517 + int(side))
    d.rectangle((0, 0, 15, 15), fill=palette[1])
    for _ in range(53):
        x, y = rng.randrange(16), rng.randrange(16)
        w = rng.choice([1, 2, 2, 3])
        c = rng.choices(palette[:4], weights=[3, 4, 4, 1])[0]
        d.line((x, y, x + w, y), fill=c)
        if w > 1:
            d.point((x + 1, y-1), fill=c)
    if side:
        for x in range(16):
            depth = (2, 2, 3, 2, 1, 1, 2, 3)[x % 8]
            d.line((x, 0, x, depth), fill=palette[3])
            d.point((x, 0), fill=palette[4])
        if stage in (1, 2, 3, 4):
            for x in (2, 9, 13):
                d.line([(x, 1),(x, 4),(x-1, 6),(x-1, 8)], fill="#818a68")
    else:
        for points in [[(0,2),(3,2),(4,1),(7,1)],[(10,14),(13,14),(15,12)],[(0,11),(2,10),(4,10)],[(10,5),(13,5),(15,4)]]:
            d.line(points, fill=palette[4], width=1)
        if stage in (1, 2, 3, 4):
            d.line([(1,13),(4,12),(5,10),(7,10),(9,8),(10,5)], fill="#609497")
            d.line([(3,13),(5,12),(6,11)], fill="#b0e7d1")
        if stage in (2,3,4):
            for x,y in ((2,5),(11,12),(14,3),(5,14)):
                d.line((x-1,y+1,x+1,y-1),fill="#364c51")
                d.point((x-1,y), fill="#aec998")
                d.point((x+1,y-2),fill="#d5a0ad")
        if stage == 4:
            # Fingered moss mats leave a clear mineral socket for the harvest crystals.
            for x,y in ((2,3),(10,10),(4,12),(12,3)):
                d.rectangle((x-1,y,x+2,y+2),fill="#365451")
                d.line([(x-1,y+1),(x,y+1),(x,y),(x+2,y)],fill="#6aab92")
                d.point((x+1,y-1),fill="#b2cba0")
            d.rectangle((6,7,9,9),fill="#35545c")
            d.line([(6,8),(7,8),(7,7),(9,7)],fill="#86b3a4")
            d.point((9,9),fill="#c49b66")
        if stage == 5:
            faults=[[(0,2),(3,2),(3,4),(5,4),(5,6),(7,6),(7,9),(10,9),(10,12),(13,12),(13,15)],
                    [(7,8),(4,8),(4,11),(2,11),(2,12)],[(10,10),(12,10),(12,8),(15,8)]]
            for branch in faults:
                d.line([(x,y-1) for x,y in branch],fill="#916c70",width=2)
                d.line(branch,fill="#292638",width=2)
            for x,y in ((3,4),(6,6),(8,9),(12,12),(4,10),(13,8)):
                d.point((x,y),fill="#ae686e")
    img.save(path)
    substrate_channels(img, path, stage)

def substrate_channels(albedo, path, stage):
    """labPBR 1.3. Melt channels are smooth; the scar and lichen tips carry low emission."""
    normal = Image.new("RGBA", albedo.size)
    specular = Image.new("RGBA", albedo.size)
    def height(x, y):
        r, g, b, _ = albedo.getpixel((x % 16, y % 16))
        return (r*2 + g*5 + b) // 8
    for y in range(16):
        for x in range(16):
            r,g,b,_ = albedo.getpixel((x,y))
            value=height(x,y)
            nx=(height(x-1,y)-height(x+1,y))//8
            ny=(height(x,y+1)-height(x,y-1))//8
            normal.putpixel((x,y),(128+nx,128+ny,211+value//8,232+value//12))
            water=(r,g,b) in ((96,148,151),(176,231,209))
            moss=(r,g,b) in ((174,201,152),(213,160,173))
            ember=stage==5 and (r,g,b)==(174,104,110)
            smoothness=193 if water else 113 if value>188 else 50+value//8
            emission=62 if ember else 32 if moss and stage==4 else 11 if water else 0
            specular.putpixel((x,y),(smoothness,10 if water else 8,12 if water else 36,emission))
    normal.save(path.with_stem(path.stem+"_n"))
    specular.save(path.with_stem(path.stem+"_s"))

def icon(name, painter):
    path = ART / ("textures/item/" + name + ".png")
    img, d = sprite(path, 32)
    painter(d)
    img.save(path)
    output(ART / ("models/item/" + name + ".json"), {
        "parent":"minecraft:item/" + ("handheld" if name == "snow_rite_staff" else "generated"),
        "textures":{"layer0":"convert_table:item/" + name}})
    output(ART / ("items/" + name + ".json"), {"model":{"type":"minecraft:model","model":"convert_table:item/" + name}})

def staff(d):
    # Forked pale antler clasp, aged gold bands and a suspended glacial lens.
    d.line([(3,29),(5,25),(12,18),(18,12),(21,10)], fill="#253441", width=5)
    d.line([(3,28),(7,23),(16,14),(20,11)], fill="#765043", width=3)
    d.line([(4,27),(8,22),(16,14)], fill="#d49a59")
    for x,y in ((7,23),(13,17),(16,14)):
        d.line((x-1,y-2,x+2,y+1),fill="#513d42",width=3)
        d.line((x-1,y-2,x+2,y+1),fill="#efd39b")
    for pts in [[(17,13),(16,8),(18,5),(18,1)],[(18,15),(23,14),(26,11),(30,10)],[(16,8),(13,7),(12,4)],[(24,13),(25,17),(28,18)]]:
        d.line(pts,fill="#344754",width=3)
        d.line(pts,fill="#e4dbb2")
    d.polygon([(19,9),(22,4),(26,2),(25,8),(21,12)],fill="#233e55")
    d.polygon([(20,9),(22,5),(25,3),(24,8),(21,10)],fill="#63c4c7")
    d.line([(21,8),(23,5),(24,4)],fill="#ebfff0")
    d.line([(15,16),(17,18),(16,22),(18,24)],fill="#4c7881",width=2)
    d.point((18,25),fill="#f2cc82")

def crystal(d):
    # Faceted rosette with a warm seed trapped inside the frozen water.
    for shape,colors in [
        ([(4,14),(7,10),(13,14),(16,23),(11,25)],("#456775","#8db5ab")),
        ([(16,24),(19,12),(27,7),(26,17),(21,24)],("#375669","#90c4bc")),
        ([(11,17),(12,7),(17,2),(21,9),(18,22),(14,27)],("#2a4a5c","#bfe7d6"))]:
        d.polygon(shape,fill=colors[0],outline="#293a4a")
        d.polygon([shape[0],shape[1],shape[2],shape[-1]],fill=colors[1])
    d.polygon([(13,9),(17,4),(17,14),(14,21)],fill="#ecffec")
    d.polygon([(17,14),(19,11),(17,21),(14,25)],fill="#77aaad")
    d.polygon([(12,22),(16,16),(18,20),(14,25)],fill="#c78d62")
    d.line((14,22,16,18),fill="#ffdd8f")
    for x,y in ((4,7),(25,3),(27,22),(8,26)):
        d.point((x,y),fill="#f4ecca")
    d.line([(8,25),(12,28),(18,27),(22,24)], fill="#476360", width=2)
    d.line([(10,26),(14,27),(18,26)],fill="#c7bd87")

def block(stage):
    name = STAGES[stage]
    textures = {k:"convert_table:block/frost/" + name + v for k,v in
                (("top","_top"),("side","_side"),("particle","_side"))}
    directions = ("up","down","north","south","east","west")
    base = {"from":[0,0,0],"to":[16,16,16],"faces":{
        face:{"texture":"#top" if face=="up" else "#side","cullface":face} for face in directions}}
    forms = [base]
    # Scree, melt terraces and root hummocks rise by fractions of one native texel.
    ridges = [
        [(2,3,4,2,1),(9,8,3,2,.6),(5,12,3,1,.6),(12,1,2,2,.8)],
        [(2,3,3,2,.4),(10,8,3,2,.4),(3,12,3,1,.3)],
        [(1,4,3,2,.5),(9,11,3,2,.7),(13,2,2,2,.5),(4,13,3,1,.5)],
        [(1,4,4,2,.8),(9,11,3,3,.9),(13,2,2,3,.6),(4,13,3,1,.7)],
        [(2,4,3,2,.8),(10,12,3,2,.9),(13,2,2,3,.8),(5,13,3,1,.7)],
        [(0,2,3,2,.9),(3,5,2,2,1.1),(7,9,3,2,.9),(12,12,2,2,1.2)],
    ]
    for x,z,w,d,h in ridges[stage]:
        forms.append({"from":[x,16,z],"to":[x+w,16+h,z+d],"faces":{
            face:{"texture":"#top","uv":[x,z,x+w,z+d]} for face in directions if face!="down"}})
    if stage >= 2:
        textures["facet"]="convert_table:block/frost/facets"
    def detail(x,y,z,w,h,d,swatch):
        u,v=swatch%4*4,swatch//4*4
        forms.append({"from":[x,y,z],"to":[x+w,y+h,z+d],"faces":{
            face:{"texture":"#facet","uv":[u,v,u+4,v+4]} for face in directions}})
    if stage in (2,3,4):
        # A terraced leaf tuft grows taller with succession. Its amber tips only open in the refuge.
        clusters=[(2,3),(10,11)] if stage==2 else [(2,3),(10,11),(12,3)]
        for i,(x,z) in enumerate(clusters):
            detail(x,16,z,3,1,2,0)
            detail(x,17,z,2,1,1,1)
            if stage>=3:
                detail(x+1,17,z+1,1,2,1,2)
            if stage==4:
                detail(x+1,19,z+1,1,1,1,7)
                detail(x+2,17,z,1,2,1,5)
                detail(x+2,19,z,1,1,1,6)
    if stage==5:
        # Broad broken slabs end in angular, burnt plates instead of upright leaves.
        for x,z,w,d in ((0,3,3,3),(4,6,2,2),(7,9,3,2),(11,12,2,3),(10,6,4,2)):
            detail(x,16,z,w,1,d,8)
            detail(x,17,z,w-1,1,1,9)
            detail(x+w-1,16,z+d-1,1,1,1,11)
        detail(4,16,3,2,2,1,12)
        detail(5,18,3,1,1,1,10)
    return {"parent":"minecraft:block/block","textures":textures,"elements":forms}

def frost_facets():
    path=ART/"textures/block/frost/facets.png"
    image,draw=sprite(path)
    tones=("355955","538a75","7eac85","a6c6a9","3b6472","6a8ba3","aba7c3","d0a66f",
           "403644","5f4950","986760","bd7a68","68535b","8f7474","455c63","8bbcaf")
    for i, tone in enumerate(tones):
        x,y=i%4*4,i//4*4
        rgb=tuple(bytes.fromhex(tone))
        draw.rectangle((x,y,x+3,y+3),fill=rgb)
        draw.line((x,y,x+1,y),fill=tuple(min(255,c+12) for c in rgb))
        draw.point((x+3,y+3),fill=tuple(max(0,c-15) for c in rgb))
    image.save(path)
    substrate_channels(image,path,4)
    path=ART/"textures/entity/frost_lattice.png"
    image,draw=sprite(path)
    draw.rectangle((0,0,15,15),fill="#f1f2f0")
    for box,tone in [((0,0,6,2),"#f9faf6"),((13,7,15,15),"#e5e8e7"),((8,12,12,15),"#e9ebea")]:
        draw.rectangle(box,fill=tone)
    image.save(path)

def main():
    variants = {}
    frost_facets()
    for i, name in enumerate(STAGES):
        ground(i, False)
        ground(i, True)
        output(ART / ("models/block/frost/" + name + ".json"),block(i))
        variants["stage=" + str(i)] = {"model":"convert_table:block/frost/" + name}
    output(ART / "blockstates/frost_habitat.json", {"variants":variants})
    icon("snow_rite_staff", staff)
    icon("terroir_crystal", crystal)

if __name__ == "__main__":
    main()

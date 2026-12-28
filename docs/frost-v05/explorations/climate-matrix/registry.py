"""Capture an original, inspectable inventory of facts from an exact Mojang release.
No jars, world files or copied binary assets are distributed. Python 3.9+, stdlib.
"""
import argparse, collections, csv, hashlib, io, json, pathlib, zipfile
HERE = pathlib.Path(__file__).resolve().parent
VERSION = "26.4.1"
BUNDLE = "20079a472e74225dc17f924ae69eb7710b372f58"
INNER = "806f583879ef42ce53b9f2bc27d4af5334168e1d1a6ce39112cfa5c9421aca5f"
META = "2e78ccd27d8b41f8450ba452a9d47689ee544578"

def require(condition, msg):
    if not condition:
        raise ValueError(msg)

def capture(server, reports):
    raw = pathlib.Path(server).read_bytes()
    require(hashlib.sha1(raw).hexdigest() == BUNDLE, "wrong Mojang server bundle: expected 26.4.1")
    with zipfile.ZipFile(io.BytesIO(raw)) as b:
        inner = b.read(f"META-INF/versions/{VERSION}/server-{VERSION}.jar")
        ver = json.loads(b.read("version.json"))
        require(ver['id'] == VERSION and hashlib.sha256(inner).hexdigest() == INNER, "wrong nested release")
    data = pathlib.Path(reports)
    para = (data/"biome_parameters/minecraft/overworld.json").read_bytes()
    registry = (data/"registries.json").read_bytes()
    counts = collections.Counter(x["biome"] for x in json.loads(para)["biomes"])
    items = sorted(x.removeprefix("minecraft:") for x in json.loads(registry)["minecraft:item"]["entries"] if x.startswith("minecraft:"))
    with zipfile.ZipFile(io.BytesIO(inner)) as z:
        read = lambda path: json.loads(z.read(f"data/minecraft/{path}.json"))
        def resolve(key, path=()):
            require(key not in path, "worldgen tag cycle")
            found = set()
            for ident in read("tags/worldgen/biome/"+key)["values"]:
                if ident.startswith("#minecraft:"):
                    found |= resolve(ident[11:], (*path,key))
                else: found.add(ident)
            return found
        tagged = resolve("is_overworld")
        require(tagged == set(counts), "worldgen report differs from overworld tag")
        bio = {}
        allb = {n.split("/")[-1][:-5] for n in z.namelist() if n.startswith("data/minecraft/worldgen/biome/") and n.endswith(".json")}
        for key in sorted(tagged):
            short = key.split(":")[1]
            v = read("worldgen/biome/"+short)
            fs = [f.split(":")[1] for step in v["features"] for f in step]
            bio[short] = {"temperature":v["temperature"],"downfall":v["downfall"],"parameters":counts[key],"features":sorted(set(fs))}
        dim=read("dimension_type/overworld");floor=dim['min_y'];ceiling=floor+dim['height']-1
        def height(anchor):
            kind,v=next(iter(anchor.items()))
            return {"absolute":v,"above_bottom":floor+v,"below_top":ceiling-v}[kind]
        with (HERE/'geology.tsv').open(encoding='utf-8') as fp:geology=list(csv.DictReader(fp,delimiter='\t'))
        ore_ranges={}
        for k in sorted({o['feature'] for o in geology}):
            pf=read("worldgen/placed_feature/"+k)
            hints=[m['height'] for m in pf['placement'] if m['type']=='minecraft:height_range']
            require(len(hints)==1,k+" unsupported height placement")
            h=hints[0]
            lo=max(floor,height(h['min_inclusive']));hi=min(ceiling,height(h['max_inclusive']))
            require(lo<hi,"no active y range for "+k)
            ore_ranges[k]={"min_y":lo,"max_y":hi,"provider":h['type'],"native_feature":pf["feature"],"probe_y":(lo+hi)//2}
        fishing = {k:sorted(x["name"].split(":")[1] for x in read("loot_table/gameplay/fishing/"+k)["pools"][0]["entries"] if x.get("name","").startswith("minecraft:")) for k in ("fish","junk","treasure")}
    return {"version":VERSION,"world_version":ver["world_version"],"protocol":ver["protocol_version"],
            "mojang_version_metadata_sha1":META,"server_bundle_size":len(raw),"server_bundle_sha1":BUNDLE,
            "server_inner_sha256":INNER,"worldgen_report_sha256":hashlib.sha256(para).hexdigest(),
            "item_report_sha256":hashlib.sha256(registry).hexdigest(),"biomes":bio,"excluded":sorted(allb-set(bio)),
            "vanilla_items":items,"fishing":fishing,"native_ore_heights":ore_ranges,"world_y":[floor,ceiling]}

def main():
    p=argparse.ArgumentParser(description=__doc__); p.add_argument("server",type=pathlib.Path); p.add_argument("reports",type=pathlib.Path)
    p.add_argument("--write",type=pathlib.Path,help="write a candidate inventory instead of comparing"); a=p.parse_args()
    facts=capture(a.server,a.reports); snapshot=HERE/"vanilla-26.4.1.json"
    if a.write:
        a.write.write_text(json.dumps(facts,ensure_ascii=False,indent=1,sort_keys=True)+"\n",encoding="utf-8")
    else:
        require(facts==json.loads(snapshot.read_text(encoding="utf-8")), "inventory differs from shipped snapshot")
    print(f"{VERSION}: {len(facts['biomes'])} overworld / {sum(v['parameters'] for v in facts['biomes'].values())} noise rows / {len(facts['vanilla_items'])} registered items; tag, preset report and IDs matched")
if __name__=="__main__":main()

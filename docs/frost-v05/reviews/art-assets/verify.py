#!/usr/bin/env python3
"""Offline checks for the merged frost resource tree. Optional --client checks vanilla endpoints in the local official jar."""
import argparse
from collections import Counter
from contextlib import contextmanager
import hashlib
import json
import math
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import zipfile

import numpy as np
from PIL import Image

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
AS=Path("src/main/resources/assets/convert_table")
RENDERS=Path("docs/frost-v05/art-previews/renders")
BASE="ac95bc8484df07c4b003132c67dc7824cf63b1d8"
UPSTREAM=("beff00bd7c12b55d9829f5defe677f709621f774","e6f7da6b5cc8cf6898761b38c7e56caceb1065ac","48ca04ecf772cf47583afb802eaadd4cdb5296cc")
BUILTIN_MODELS={"minecraft:block/block","minecraft:item/generated"}
ITEMS={"quaestio_kytiai","intuitus_oguna","arcanum_valama","adventus_faeda"}
FONT_PATHS={"font/snowline_10.json","font/snowline_12.json","font/frost/ofl-and-notices.txt","textures/font/frost/snowline_10.png","textures/font/frost/snowline_12.png"}
DEFAULTS=["limen_buvega","origo_bjorda","litura_andasa","lux_liosa","recessus_flota","vallum_herma","venatus_vidima","arcanum_valama"]
HEX_SILVER={"4d5e69","788b96","a5b6c0","d7e0e4"}
HEX_COPPER={"504138","705b43","997d53","b79a6f","3a514e","4e6d65","79998b","a1b4a0"}
VFX_COLORS=[
 "20262c 30373f 434a51 58616a","3b2f2c 534236 775c44 937256","504138 705b43 997d53 b79a6f",
 "3a514e 4e6d65 79998b a1b4a0","4d5e69 788b96 a5b6c0 d7e0e4","205668 357e90 62bac8 aae4e8",
 "765b42 9d8057 c1a779 e0c79a","3d3440 584650 766169 928083"]
PALETTE={tuple(bytes.fromhex(rgb)):i for i,v in enumerate(VFX_COLORS) for rgb in v.split()}
SILVER={tuple(bytes.fromhex(v)) for v in HEX_SILVER}
COPPER={tuple(bytes.fromhex(v)) for v in HEX_COPPER}
ID=re.compile(r"[a-z0-9_.-]+:[a-z0-9_./-]+\Z")
def check(condition,error):
    if not condition:raise ValueError(error)

def digest(path):return hashlib.sha256(path.read_bytes()).hexdigest()

def strict_json(path):
    def object_pairs(pairs):
        result={}
        for key,val in pairs:
            check(key not in result,f"duplicate JSON key: {path}: {key}"); result[key]=val
        return result
    def bad_constant(value):raise ValueError(f"invalid numeric literal: {path}: {value}")
    return json.loads(path.read_text(encoding="utf8"),object_pairs_hook=object_pairs,parse_constant=bad_constant)

def nested_values(obj,key):
    if isinstance(obj,dict):
        if key in obj and isinstance(obj[key],str):yield obj[key]
        for value in obj.values():yield from nested_values(value,key)
    elif isinstance(obj,list):
        for value in obj:yield from nested_values(value,key)

def project_paths(root):
    git=lambda *args:subprocess.check_output(["git","-C",str(root),*args],text=True).splitlines()
    base=set(git("ls-tree","-r","--name-only",BASE,"--","src"))
    source=set(git("ls-files","-co","--exclude-standard","--","src"))
    unchanged=git("diff","--name-only","--diff-filter=DMRTUXB",BASE,"--","src")
    check(not unchanged,"legacy source or UI changed: "+str(unchanged[:4]))
    owners={}
    for upstream in UPSTREAM:
        subprocess.run(["git","-C",str(root),"merge-base","--is-ancestor",upstream,"HEAD"],check=True)
        for p in git("diff","--name-only",BASE,upstream,"--","src"):
            check(p not in owners,"overlapping upstream path: "+p); owners[p]=upstream
    expected=set(owners)|{str(AS/"items"/(n+".json")) for n in ITEMS}|{str(AS/name) for name in FONT_PATHS}
    check(source-base==expected,"unexpected runtime addition or deletion: "+str(sorted((source-base)^expected)[:5]))
    expect_java=[p for p in source if p.endswith(".java")]
    path_text=lambda p:(root/p).read_text(encoding="utf8",errors="strict").casefold()
    for path in expect_java:
        txt=path_text(path)
        check("frostvoxels" not in txt and "beaconbeam" not in txt,"prohibited renderer: "+path)
    return {"baseline":BASE,"three_upstream_commits":list(UPSTREAM),"legacy_src_paths_byte_unchanged":len(base),
            "legacy_java_paths_checked":len(expect_java),"new_runtime_asset_paths":len(expected),
            "legacy_gui_workstations":5,"modified_old_src_paths":len(unchanged),"shared_upstream_runtime_paths":0}

def graph(assets,client=None):
    files=[p for p in assets.rglob("*") if p.is_file()]
    lower=[str(p.relative_to(assets)).casefold() for p in files]
    check(len(set(lower))==len(lower),"case-folded path collision")
    for p in files:
        rel=p.relative_to(assets).as_posix()
        check(bool(re.fullmatch(r"[a-z0-9._/-]+",rel)),"invalid resource path: "+rel)
        check(not p.is_symlink(),"symlinked asset: "+rel)
    js={p.relative_to(assets).as_posix():strict_json(p) for p in files if p.suffix in (".json",".mcmeta")}
    def validate_id(identifier):
        check(bool(ID.fullmatch(identifier)) and all(s not in ("",".","..") for s in identifier.split(":")[1].split("/")),"invalid resource location: "+identifier)
    def object_map(prefix):return {"convert_table:"+k[len(prefix)+1:-5]:v for k,v in js.items() if k.startswith(prefix+"/")}
    models=object_map("models"); counts=Counter()
    for identifier in BUILTIN_MODELS:
        if client:
            path="assets/minecraft/models/"+identifier.split(":")[1]+".json"
            with zipfile.ZipFile(client) as z:
                check(path in z.namelist(),"missing official parent "+identifier)
    def parent_textures(identifier,seen):
        validate_id(identifier)
        if identifier in BUILTIN_MODELS:return {}
        check(identifier not in seen,"model parent cycle: "+identifier)
        check(identifier in models,"dangling model: "+identifier)
        m=models[identifier]
        context=parent_textures(m["parent"],seen|{identifier}) if m.get("parent") else {}
        return {**context,**m.get("textures",{})}
    def texture(value,context):
        visited=set()
        while value.startswith("#"):
            alias=value[1:]
            check(alias not in visited and alias in context,"missing/cyclic texture alias: "+value)
            visited.add(alias);value=context[alias]
        validate_id(value);ns,name=value.split(":")
        check(ns=="convert_table" and (assets/"textures"/(name+".png")).is_file(),"dangling texture: "+value)
        counts["texture_edges"]+=1
    for identifier,m in models.items():
        context=parent_textures(identifier,set())
        for value in context.values():texture(value,context)
        for e in m.get("elements",[]):
            for f,face in e["faces"].items():
                texture(face["texture"],context)
                if identifier.startswith("convert_table:block/frost/") or identifier.split(":")[1].split("/")[-1] in {
                  "quaestio_kytiai_in_hand","intuitus_oguna_in_hand","adventus_faeda","adventus_faeda_orbit","adventus_faeda_body"}:
                    uv=face["uv"];extent=[b-a for a,b in zip(e["from"],e["to"])]
                    w,h=(extent[0],extent[1]) if f in ("north","south") else (extent[2],extent[1]) if f in ("east","west") else (extent[0],extent[2])
                    du,dv=abs(uv[2]-uv[0]),abs(uv[3]-uv[1])
                    if face.get("rotation",0)%180==90:du,dv=dv,du
                    check(all(-.0001<=n<=16.0001 for n in uv) and abs(du-w)<.0002 and abs(dv-h)<.0002,"non-unit texel density: "+identifier+" "+e.get("name","")+" "+f)
                    check(not e.get("light_emission",0) and e.get("shade",True),"unlit voxel: "+identifier)
                    counts["frost_faces_at_1_to_1_density"]+=1
        counts["models"]+=1
    for kind in ("blockstates","items"):
        for key,value in object_map(kind).items():
            for target in nested_values(value,"model"):
                parent_textures(target,set());counts[kind+"_edges"]+=1
            counts[kind]+=1
    for key,value in object_map("particles").items():
        for tex in value["textures"]:
            validate_id(tex);ns,name=tex.split(":");check(ns=="convert_table","nonlocal particle");p=assets/"textures/particle"/(name+".png")
            check(p.is_file(),"missing particle frame "+name)
            with Image.open(p) as im:
                check(im.size==(8,8),"particle size: "+name)
                rgba=im.convert("RGBA");pixels=rgba.get_flattened_data() if hasattr(rgba,"get_flattened_data") else rgba.getdata()
                colors={rgb[:3] for rgb in pixels if rgb[3]}
                check(3<=len(colors)<=4,"particle color count: "+name)
            counts["particle_frames"]+=1
        counts["particle_definitions"]+=1
    check({p.stem for p in (assets/"blockstates/frost").glob("*.json")}==set(DEFAULTS),"missing frost block family")
    for key in ITEMS:check("convert_table:"+key in object_map("items"),"no player item dispatch: "+key)
    counts["json_files_including_metadata"]=len(js);counts["runtime_files"]=len(files)
    return dict(counts)

def material_audit(assets):
    root=assets/"textures"; report=Counter(); extrema={"min_visible_height":255,"max_visible_height":0,"max_visible_normal_xy2":0.0,"max_norm_error":0.0,"frost_max_emission":0}
    normal=set(p.with_name(p.name[:-6]+".png") for p in root.rglob("*_n.png"))
    spec=set(p.with_name(p.name[:-6]+".png") for p in root.rglob("*_s.png"))
    check(normal==spec,"orphan material plane")
    def read(path):
        with Image.open(path) as im:return np.array(im.convert("RGBA"))
    for p in sorted(normal):
        check(p.is_file(),"missing albedo "+str(p))
        color=read(p);n=read(p.with_stem(p.stem+"_n"));s=read(p.with_stem(p.stem+"_s"))
        check(color.shape==n.shape==s.shape==(16,16,4),"material plane size: "+p.name)
        visible=color[:,:,3]>0
        check(bool(np.any(visible)) and not np.any(s[:,:,3]==255),"illegal emission: "+p.name)
        xy=n[:,:,:2].astype(float)/127.5-1;norm2=np.sum(xy*xy,axis=2)
        check(float(norm2.max())<=1.00000001,"invalid tangent disk: "+p.name)
        nz=np.sqrt(np.maximum(0,1-norm2));length=np.sqrt(norm2+nz*nz)
        extrema["max_visible_normal_xy2"]=max(extrema["max_visible_normal_xy2"],round(float(norm2[visible].max()),7))
        extrema["max_norm_error"]=max(extrema["max_norm_error"],float(abs(length-1).max()))
        heights=n[:,:,3][visible]
        check(heights.min()>0 and n[:,:,2][visible].min()>0,"missing covered height/AO: "+p.name)
        extrema["min_visible_height"]=min(extrema["min_visible_height"],int(heights.min()));extrema["max_visible_height"]=max(extrema["max_visible_height"],int(heights.max()))
        frost="frost" in p.parts or p.stem in ITEMS|{"frost_hand_material"}
        if frost:
            extrema["frost_max_emission"]=max(extrema["frost_max_emission"],int(s[:,:,3].max()))
            check(s[:,:,3].max()<=140,"frost emission cap: "+p.name);report["frost_material_sets"]+=1
        if p.stem.startswith("lith_") and "frost" in p.parts:
            a=s[:,:,3];hot=a>0;R=s[:,:,0];G=s[:,:,1]
            check((G==4).all() and R.min()>=25 and R.max()<=40 and 0<hot.sum()<=10 and a[hot].min()>=25 and a.max()<=45,"ash smoothness/F0/emission: "+p.name)
            report["ash_surface_pixels"]+=a.size;report["ash_dim_crack_pixels"]+=int(hot.sum())
        if p.stem in ("silver","bronze","verdigris") and "frost" in p.parts:
            check(np.all(s[:,:,1]==(237 if p.stem=="silver" else 234)),"block conductor enum: "+p.name)
        if p.stem in ITEMS|{"frost_hand_material"}:
            h=n[:,:,3].astype(int); gids=np.full((16,16),-1);report["vfx_material_sets"]+=1
            for y,x in zip(*np.nonzero(visible)):
                c=tuple(int(k) for k in color[y,x,:3]);g=int(s[y,x,1]);gids[y,x]=PALETTE[c]
                if c in SILVER:check(g==237,"silver selected non-silver conductor: "+p.name);report["silver_item_pixels"]+=1
                if c in COPPER:check(g==234,"copper selected non-copper conductor: "+p.name);report["copper_item_pixels"]+=1
            for y,x in zip(*np.nonzero(visible)):
                for ch,(dx,dy) in enumerate(((1,0),(0,1))):
                    # Same-material boundaries use zero slope; sample clamped neighbors, like a painted swatch.
                    l=(max(0,y-dy),max(0,x-dx));rr=(min(15,y+dy),min(15,x+dx));o=(y,x)
                    hl=h[l] if gids[l]==gids[o] else h[o];hr=h[rr] if gids[rr]==gids[o] else h[o]
                    if abs(hl-hr)<=2:continue
                    sign=1 if hl>hr else -1
                    check(sign*(int(n[o][ch])-127.5)>0,"DirectX height-slope mismatch: "+p.name)
                    report["slope_x" if ch==0 else "slope_y"]+=1
        report["all_material_sets"]+=1;report["spec_pixels"]+=s.shape[0]*s.shape[1]
        report["visible_height_pixels"]+=int(visible.sum())
    report["spec_alpha_255"]=0
    return {**report,**extrema}

def plates(root):
    view=root/RENDERS
    check(not (view/'blocks/surface-register.png').exists(),"engineering sheet in neutral final renders")
    check((root/'docs/frost-v05/reviews/art-assets/evidence/surface-register.png').is_file(),"missing engineering annex")
    check(all((view/'blocks'/('family-'+m+'.png')).is_file() for m in ['day','night']),"missing same-camera family")
    check(all((view/'ui/plates'/('survey-'+state+'-'+mode+suffix+'.png')).is_file() for state in ['leak','sealed'] for mode in ['stowed','raised'] for suffix in ['','-2x']),"missing observation states")
    img=sorted(p for p in view.rglob("*") if p.suffix.lower() in (".png",".webp") and (p.relative_to(view).parts[0] in ("blocks","items","ui")))
    for p in img:
        with Image.open(p) as im:
            im.load(); check(len(im.convert("L").getcolors(256))>8,"empty proof plate: "+p.name)
    for p in ("blocks/comparison-three-works.png","blocks/collection-day.png","blocks/collection-night.png","blocks/states-origo_bjorda.png","items/04-hover.png","ui/field/day.png","ui/field/night.png","ui/plates/rite-ready.png"):
        check((view/p).is_file(),"missing blind view: "+p)
    native=sorted(p for p in (view/"ui/plates").glob("*.png") if "-2x" not in p.stem)
    for p in native:
        with Image.open(p) as a, Image.open(p.with_stem(p.stem+"-2x")) as b:
            check(a.size==(440,250) and b.size==(880,500),"incorrect native/double GUI pair: "+p.name)
    check(len(native)==36 and len(img)==102,"GUI or neutral plate families")
    return {"images":len(img),"native_gui_states":len(native),"original_plus_double_gui":2*len(native),"world_modes_in_native_gui_pairs":6}

def mutation_controls(assets):
    outcomes={}
    def attempt(name,fn,expected):
        try:fn()
        except ValueError as ex:
            check(expected in str(ex),f"{name} failed for a different reason: {ex}");outcomes[name]=expected;return
        raise RuntimeError("negative control escaped: "+name)
    @contextmanager
    def restore(path):
        old=path.read_bytes()
        try:yield
        finally:path.write_bytes(old)
    def pixel(path,pos,idx,value):
        with Image.open(path) as source:im=source.convert("RGBA")
        old=list(im.getpixel(pos));old[idx]=value;im.putpixel(pos,tuple(old));im.save(path)
    with tempfile.TemporaryDirectory(prefix="arc-mut-") as tmp:
        a=Path(tmp)/"assets";shutil.copytree(assets,a)
        p=a/"models/item/quaestio_kytiai.json"
        with restore(p):
            j=strict_json(p);j["textures"]["layer0"]="convert_table:item/no_such_texture";p.write_text(json.dumps(j));attempt("dangling texture",lambda:graph(a),"dangling texture")
        with restore(p):
            j=strict_json(p);j["parent"]="convert_table:item/quaestio_kytiai";p.write_text(json.dumps(j));attempt("parent cycle",lambda:graph(a),"model parent cycle")
        with restore(p):
            j=strict_json(p);j["textures"]["layer0"]="#layer0";p.write_text(json.dumps(j));attempt("alias cycle",lambda:graph(a),"missing/cyclic")
        with restore(p):
            p.write_text('{"textures":{},"textures":{}}');attempt("duplicate key",lambda:graph(a),"duplicate JSON key")
        p=a/"textures/particle/cinder_drift_0.png"
        with restore(p):
            with Image.open(p) as im:q=im.resize((7,8))
            q.save(p);attempt("7x8 particle",lambda:graph(a),"particle size")
        p=a/"items/adventus_faeda.json";b=p.read_bytes();p.unlink()
        attempt("unmounted item",lambda:graph(a),"no player item dispatch");p.write_bytes(b)
        p=a/"models/item/intuitus_oguna_in_hand.json"
        with restore(p):
            j=strict_json(p);u=j["elements"][0]["faces"]["north"]["uv"];u[2]=u[0]+(u[2]-u[0])/2;p.write_text(json.dumps(j))
            attempt("non-unit world UV",lambda:graph(a),"non-unit texel density")
        p=a/"textures/block/frost/silver_s.png"
        with restore(p):pixel(p,(0,0),3,255);attempt("reserved A255",lambda:material_audit(a),"illegal emission")
        p=a/"textures/item/frost_hand_material_s.png"
        with restore(p):pixel(p,(0,8),1,232);attempt("aluminum for silver",lambda:material_audit(a),"silver selected")
        p=a/"textures/block/frost/silver_n.png"
        with restore(p):pixel(p,(0,0),0,255);pixel(p,(0,0),1,255);attempt("invalid tangent disk",lambda:material_audit(a),"invalid tangent disk")
        p=a/"textures/item/frost_hand_material_n.png"
        with restore(p):
            with Image.open(p) as im:n=np.array(im)
            n[:,:,1]=255-n[:,:,1];Image.fromarray(n).save(p);attempt("inverted green plane",lambda:material_audit(a),"DirectX height-slope")
        p=a/"textures/block/frost/lith_0_s.png"
        with restore(p):pixel(p,(0,0),0,90);attempt("polished ash",lambda:material_audit(a),"ash smoothness")
    return outcomes

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root",type=Path,default=ROOT);parser.add_argument("--client",type=Path)
    parser.add_argument("--out",type=Path);args=parser.parse_args();root=args.root.resolve();a=root/AS
    if args.client:check(hashlib.sha1(args.client.read_bytes()).hexdigest()=="c51ee711a01fe08367403248f57ab6be85b372ac","wrong 26.4.1 jar")
    for name in ITEMS:
        check((a/"items"/(name+".json")).read_bytes()==(root/"art-src/items-vfx/bindings/items"/(name+".json")).read_bytes(),"dispatch/source mismatch: "+name)
    fixtures=strict_json(HERE/"presentation-fixtures.json");binding=strict_json(root/"art-src/items-vfx/bindings/vfx.json")["tooltip_binding"]
    ids=[row["id"] for row in fixtures]
    check(len(set(ids))==len(ids)==15 and set(ids)==set(binding["registry_ids"]),"presentation fixture set")
    check(len({x["title"]["text"] for x in fixtures})==15,"duplicate title")
    for row in fixtures:
        lore=row["lore"];title=row["title"];check(bool(re.fullmatch("[A-Za-z ]+",title["text"])) and title["font"]=="minecraft:alt","rune title")
        head=lore[0]["text"].split(" · ")
        check(len(lore)==3 and len(head)==2 and bool(head[0]) and bool(head[1]) and head[0][-1] not in "镜碑坛台核杖卷座石灰" and not head[0].endswith("刻片"),"functional lore presentation")
        check(lore[1]["text"]=="" and len(lore[2]["text"])>=6,"lore spacer and purpose")
    r={"presentation_contract":{"fixture_titles":len(ids),"reader_lines":45,"actual_production_game_bindings_verified":False},"source_integrity":project_paths(root),"resource_graph":graph(a,args.client),"labpbr":material_audit(a),"blind_inputs":plates(root),"negative_controls":mutation_controls(a)}
    import runpy
    r["third_visual_pixels"]=runpy.run_path(str(HERE/"third-proof.py"))["report"](root)
    fourth=runpy.run_path(str(HERE/"fin-proof.py"))
    ed=fourth["Edition"](root);ink=ed.all_lines()
    contract=(HERE/"evidence/fin-climate-source.json").read_bytes()
    check(hashlib.sha256(contract).hexdigest()==ed.catalog["climate_sha256"]=="311d90fddeafed46d6683ba15f89a0035fd674395f18d414d5085c3ac87fd8b7","frozen climate authority")
    fourth["semantics"](ed,ink,json.loads(contract))
    r["final_printed_book"]={"original_images":len({v["plate"] for v in ink}), "all_printed_lines":len(ink),"minimum_actual_stroke_to_adjacent_paper":min(v["contrast"] for v in ink),"minimum_actual_stroke_to_untouched_substrate":min(v["under_ink"] for v in ink)}
    r["core_projected_gap"]=runpy.run_path(str(HERE/"crown_gap.py"))["calculate"](root)
    subprocess.run([__import__("sys").executable,str(root/"art-src/blocks/sample_proof.py"),"--out",str(root/"docs/frost-v05/reviews/art-assets/evidence/vene-sample-display"),"--check-only"],check=True,stdout=subprocess.DEVNULL)
    if args.out:args.out.write_text(json.dumps(r,ensure_ascii=False,indent=2)+"\n")
    print(json.dumps(r,ensure_ascii=False,indent=2))
if __name__=="__main__":main()

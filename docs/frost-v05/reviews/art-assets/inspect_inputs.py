"""Optional auditor: authenticate three upstream edition directories against the supplied private Folio packet, without exporting its contents.
Re-measure the frozen VFX geometry and encoded material failures directly from Git, before versus after integration."""
import argparse,hashlib,io,json,subprocess
from pathlib import Path
from collections import Counter
import numpy as np
from PIL import Image
from verify import ROOT,AS,UPSTREAM,ITEMS,PALETTE,SILVER,digest

def report(rev=None):
    def read(rel):
        return subprocess.check_output(["git","-C",str(ROOT),"show",rev+":"+str(rel)]) if rev else (ROOT/rel).read_bytes()
    s=Counter()
    for ident in ["quaestio_kytiai_in_hand","intuitus_oguna_in_hand","adventus_faeda","adventus_faeda_body","adventus_faeda_orbit"]:
        model=json.loads(read(AS/"models/item"/(ident+".json")))
        for piece in model["elements"]:
            dx,dy,dz=[b-a for a,b in zip(piece["from"],piece["to"])]
            for side,f in piece["faces"].items():
                w,h=(dx,dy) if side in ("north","south") else (dz,dy) if side in ("east","west") else (dx,dz)
                u,v,U,V=f["uv"];du,dv=abs(U-u),abs(V-v)
                if f.get("rotation",0)%180==90:du,dv=dv,du
                s["vfx_face_definitions"]+=1;s["non_unit_face_definitions"]+=int(max(abs(w-du),abs(h-dv))>.0002)
    for ident in sorted(ITEMS|{"frost_hand_material"}):
        group="entity" if ident=="adventus_faeda" else "item"
        def rgba(suffix):
            with Image.open(io.BytesIO(read(AS/"textures"/group/(ident+suffix+".png")))) as im:return np.array(im.convert("RGBA"))
        d,n,spec=rgba(""),rgba("_n"),rgba("_s")
        ids=np.full((16,16),-1)
        for y,x in zip(*np.nonzero(d[:,:,3])):
            rgb=tuple(int(i) for i in d[y,x,:3]);ids[y,x]=PALETTE[rgb]
            if rgb in SILVER:s["silver_pixels"]+=1;s["silver_with_wrong_enum"]+=int(spec[y,x,1]!=237)
        for y,x in zip(*np.nonzero(d[:,:,3])):
            o=(y,x);l=(max(0,y-1),x);r=(min(15,y+1),x)
            h=lambda pt:int(n[pt][3] if ids[pt]==ids[o] else n[o][3])
            slope=h(l)-h(r)
            if abs(slope)>2:
                s["testable_y_slopes"]+=1;s["reversed_y_slopes"]+=int(slope*(int(n[o][1])-127.5)<=0)
    return s
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("--packet",type=Path);p.add_argument("--editions",nargs=3,type=Path);p.add_argument("--out",type=Path)
    a=p.parse_args()
    result={"before_revision":UPSTREAM[1],"before":report(UPSTREAM[1]),"integrated":report()}
    if a.packet and a.editions:
        sources=[]
        for i,folder in zip(json.loads(a.packet.read_bytes())["upstream"],a.editions):
            rows=i["artifact"]["manifest"]
            if any(not (folder/r["path"]).is_file() or (folder/r["path"]).stat().st_size!=r["bytes"] or digest(folder/r["path"])!=r["sha256"] for r in rows):raise ValueError("incoming edition mismatch: "+i["task"])
            sources.append({"task":i["task"],"manifest_files_verified":len(rows),"verified_bytes":sum(x["bytes"] for x in rows)})
        result["upstream_editions"]=sources
    if a.out:a.out.write_text(json.dumps(result,indent=2)+"\n")
    print(json.dumps(result,indent=2))
if __name__=="__main__":main()

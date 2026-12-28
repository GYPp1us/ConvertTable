"""Build a resource-only, reproducible 26.4.1 preview with inspectable item models; no mod, code or world content."""
from pathlib import Path
import argparse,hashlib,json,subprocess,tempfile,zipfile
from verify import AS,BASE,DEFAULTS,ROOT,digest

def build(root,destination):
    prefix=root/"src/main/resources"
    changes=subprocess.check_output(["git","-C",str(root),"diff","--name-only","--diff-filter=A",BASE,"--",str(AS)],text=True).splitlines()
    pending=subprocess.check_output(["git","-C",str(root),"ls-files","--others","--exclude-standard","--",str(AS)],text=True).splitlines()
    paths=sorted(set(changes)|set(pending))
    entries={str((root/s).relative_to(prefix)):(root/s).read_bytes() for s in paths}
    if len(entries)!=243:raise ValueError(f"unexpected runtime entries: {len(entries)}")
    def encoded(obj):return (json.dumps(obj,separators=(",",":"),ensure_ascii=False)+"\n").encode()
    entries["pack.mcmeta"]=encoded({"pack":{"description":"雪线 | Frost assembly · native resource preview","min_format":[104,0],"max_format":[104,0]}})
    info=[]
    for identifier in DEFAULTS:
        base=prefix/"assets/convert_table/models/block/frost"/identifier
        for f in sorted(base.glob("*.json")):
            name=f"{identifier}/{f.stem}";item=f"convert_table:proof/{name}"
            entries[f"assets/convert_table/items/proof/{name}.json"]=encoded({"model":{"type":"minecraft:model","model":"convert_table:block/frost/"+name}})
            info.append({"id":item,"command":"/give @s minecraft:stick[minecraft:item_model='"+item+"']"})
    if len(info)!=23:raise ValueError("23 reachable display states required")
    destination.parent.mkdir(parents=True,exist_ok=True)
    with zipfile.ZipFile(destination,"w") as out:
        for name,data in sorted(entries.items()):
            zi=zipfile.ZipInfo(name,(2026,1,1,0,0,0));zi.compress_type=zipfile.ZIP_DEFLATED;zi.external_attr=0o100644<<16;out.writestr(zi,data)
    with zipfile.ZipFile(destination) as verify:
        if len(verify.namelist())!=len(entries) or any(verify.read(k)!=v for k,v in entries.items()):raise RuntimeError("archive mismatch")
    return {"sha256":digest(destination),"bytes":destination.stat().st_size,"game":"26.4.1","resource_format":[104,0],
      "production_assets":len(paths),"pack_metadata":1,"preview_only_models":len(info),"entries":len(entries),
      "display_items":info,"contains_mod_code":False,"contains_vanilla_files":False}
if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("--out",required=True,type=Path);p.add_argument("--receipt",type=Path);a=p.parse_args()
    receipt=build(ROOT,a.out)
    with tempfile.TemporaryDirectory() as tmp:
        other=build(ROOT,Path(tmp)/"preview.zip");assert other==receipt
    receipt["second_archive_byte_identical"]=True
    if a.receipt:a.receipt.write_text(json.dumps(receipt,ensure_ascii=False,indent=2)+"\n")
    print(receipt["sha256"],receipt["entries"],receipt["bytes"])

"""Deterministically export the complete original-resolution neutral edition and compare every archived byte."""
import argparse,hashlib,json,tempfile,zipfile
from pathlib import Path
from edition import build,listing

def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("zip",type=Path);p.add_argument("--receipt",type=Path);a=p.parse_args()
    originals={r["id"]:r for r in listing()}
    with tempfile.TemporaryDirectory() as tmp:
        directory=Path(tmp);cards=build(directory)
        with zipfile.ZipFile(a.zip,"w",compression=zipfile.ZIP_DEFLATED,compresslevel=6) as z:
            for f in sorted(directory.rglob("*")):
                if f.is_dir():continue
                i=zipfile.ZipInfo(f.relative_to(directory).as_posix(),(2000,1,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;i.external_attr=0o100644<<16
                z.writestr(i,f.read_bytes())
        with zipfile.ZipFile(a.zip) as z:
            assert not z.testzip() and len(z.namelist())==len(cards)+1
            for c in cards:assert hashlib.sha256(z.read(c["url"])).hexdigest()==originals[c["id"]]["sha256"]
            assert z.read("index.html")== (directory/"index.html").read_bytes()
    d={"schema":1,"format":"ZIP / static offline HTML","images":len(originals),"size_bytes":a.zip.stat().st_size,"original_bytes_verified":sum(c["bytes"] for c in originals.values()),"sha256":hashlib.sha256(a.zip.read_bytes()).hexdigest(),"zip_crc_and_all_original_hashes":True}
    if a.receipt:a.receipt.write_text(json.dumps(d,indent=2)+"\n")
    print(d)
if __name__=="__main__":main()

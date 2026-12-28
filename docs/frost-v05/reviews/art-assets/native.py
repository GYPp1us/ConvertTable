"""Read a local Mojang 26.4.1 installation. Do not copy the client or its libraries into the pack."""
import argparse
import hashlib
import json
import os
import subprocess
import tempfile
from collections import defaultdict
from pathlib import Path

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
CLIENT_SHA1="c51ee711a01fe08367403248f57ab6be85b372ac"

def hash1(path):
    return hashlib.sha1(path.read_bytes()).hexdigest()

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--client",type=Path,required=True);p.add_argument("--meta",type=Path,required=True)
    p.add_argument("--jars",nargs="+",type=Path,required=True);p.add_argument("--java",default="java")
    p.add_argument("--out",type=Path);p.add_argument("--pack",type=Path,default=ROOT/"src/main/resources")
    args=p.parse_args();client=args.client.resolve();metadata=json.loads(args.meta.read_text())
    if metadata["id"]!="26.4.1" or metadata["downloads"]["client"]["sha1"]!=CLIENT_SHA1 or hash1(client)!=CLIENT_SHA1:raise SystemExit("Wrong client build")
    jars=defaultdict(list)
    for root in args.jars:
        for file in root.resolve().rglob("*.jar"):jars[file.name].append(file)
    cp=[str(client)]
    for item in metadata["libraries"]:
        dep=item.get("downloads",{}).get("artifact")
        if not dep:continue
        matches=[j for j in jars[Path(dep["path"]).name] if hash1(j)==dep["sha1"]]
        if matches:cp.append(str(matches[0]))
    java=str(Path(args.java).resolve()) if "/" in args.java else args.java
    with tempfile.TemporaryDirectory(prefix="frost-arc-") as tmp:
        proc=subprocess.run([java,"-Xmx600m","--enable-native-access=ALL-UNNAMED","-Djava.awt.headless=true","-cp",os.pathsep.join(cp),
                             str(HERE/"MergedPackProbe.java"),str(args.pack.resolve()),str(HERE/"presentation-fixtures.json")],cwd=tmp,capture_output=True,text=True)
    if proc.returncode:raise SystemExit((proc.stdout+"\n"+proc.stderr)[-4500:])
    out=proc.stdout+"\n"+proc.stderr
    rows=[line.split("ARC_RESULT ",1)[1] for line in out.splitlines() if "ARC_RESULT {" in line]
    if not rows:raise SystemExit("Resource probe emitted no result: "+out[-4000:])
    result=json.loads(rows[-1])
    result.update(client_sha1=CLIENT_SHA1,official_libraries_matched=len(cp)-1)
    print(json.dumps(result))
    if args.out:args.out.write_text(json.dumps(result,indent=2)+"\n")
if __name__=="__main__":main()

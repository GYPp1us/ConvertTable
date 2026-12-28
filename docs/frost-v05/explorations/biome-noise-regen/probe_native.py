"""Re-run measured proposals from official Minecraft, compare bytes; never redistributes game files."""
import argparse, hashlib, io, os, pathlib, shutil, subprocess, tempfile, urllib.request, zipfile

HERE=pathlib.Path(__file__).resolve().parent
URL="https://piston-data.mojang.com/v1/objects/20079a472e74225dc17f924ae69eb7710b372f58/server.jar"
PIN="ca9ff6a1b27e603d4abb3660eb00884019675471f8cfe99a4f4659d2c79ffa96"

def run():
    ap=argparse.ArgumentParser(description=__doc__); src=ap.add_mutually_exclusive_group(required=True)
    src.add_argument("--jar",type=pathlib.Path);src.add_argument("--download",action="store_true")
    ap.add_argument("--jdk",type=pathlib.Path,help="Java 25 installation root")
    args=ap.parse_args()
    java=str(args.jdk/"bin"/"java") if args.jdk else shutil.which("java")
    javac=str(args.jdk/"bin"/"javac") if args.jdk else shutil.which("javac")
    if not java or not javac:ap.error("need JDK 25")
    blob=args.jar.read_bytes() if args.jar else urllib.request.urlopen(URL,timeout=120).read()
    if hashlib.sha256(blob).hexdigest()!=PIN:raise ValueError("game bundle hash mismatch")
    outputs=["columns.csv","columns-holdout.csv","iron-default.csv","ore.csv","oak.csv","vanilla.txt"]
    with tempfile.TemporaryDirectory(prefix="ct-nrg-native-") as t:
        root=pathlib.Path(t); libs=root/"lib";libs.mkdir(); classes=root/"classes";classes.mkdir()
        with zipfile.ZipFile(io.BytesIO(blob)) as z:
            for group in ("versions","libraries"):
                for line in z.read("META-INF/"+group+".list").decode().splitlines():
                    sha,_id,path=line.split("\t"); data=z.read("META-INF/"+group+"/"+path)
                    if hashlib.sha256(data).hexdigest()!=sha:raise ValueError(path)
                    (libs/pathlib.PurePosixPath(path).name).write_bytes(data)
        cp=str(libs/"*")
        subprocess.run([javac,"-cp",cp,"-d",str(classes),*map(str,sorted((HERE/"probe").glob("*.java")))],check=True,cwd=root)
        out=root/"result"
        subprocess.run([java,"-XX:ActiveProcessorCount=2","-Xmx700m","-cp",cp+os.pathsep+str(classes),
                        "VanillaProbe",str(out)],check=True,cwd=root)
        for name in outputs:
            if (out/name).read_bytes()!=(HERE/"evidence"/name).read_bytes():
                raise ValueError("differing native output: "+name)
        print("native replay: 6/6 files identical")

if __name__=="__main__":run()

"""Launch a second offline Fabric client against the isolated multiplayer GameTest.

Run alongside Gradle with the same --directory as -PwitnessDir. Requires psutil.
The host's port and Fabric classpath are produced by the running test.
"""
import argparse
import json
import os
from pathlib import Path
import subprocess
import time
from datetime import datetime

import psutil


def argument(value):
    return '"' + value.replace('\\', '\\\\').replace('"', '\\"') + '"'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--directory", required=True, type=Path)
    parser.add_argument("--assets", required=True, type=Path)
    parser.add_argument("--asset-index", default="34")
    parser.add_argument("--java", default=str(Path(os.environ.get("JAVA_HOME", "")) / "bin/java.exe") if os.name == "nt" else "java")
    args = parser.parse_args()
    root = args.directory.resolve()
    root.mkdir(parents=True, exist_ok=True)
    deadline = time.monotonic() + 900
    while not (root / "port").is_file() or not (root / "launch.json").is_file():
        if time.monotonic() >= deadline:
            raise RuntimeError("The host did not publish the local test endpoint")
        time.sleep(1)
    while True:
        cpu = psutil.cpu_percent(interval=10)
        free = psutil.virtual_memory().available / 2**30
        with (root / "observer-host.jsonl").open("a", encoding="utf8") as log:
            print(json.dumps({"time":datetime.now().astimezone().isoformat(), "cpu10s":cpu, "availableGiB":round(free,2)}), file=log)
        if cpu <= 75 and free >= 4.5:
            break
        if time.monotonic() >= deadline:
            raise RuntimeError("Observer did not have sufficient host resources")
        time.sleep(10)
    launch = json.loads((root / "launch.json").read_text(encoding="utf8"))
    game = root / "observer"
    game.mkdir(exist_ok=True)
    (game / "options.txt").write_text("renderDistance:3\nsimulationDistance:5\nmaxFps:30\nsoundCategory_master:0.0\n", encoding="utf8")
    vm_args = [*launch["vmArgs"], "-Xmx1280m", "-XX:ActiveProcessorCount=3", "-Dconvert_table.milestoneTest=observer",
               "-Dconvert_table.witnessDir=" + str(root), "-cp", launch["classpath"], "net.fabricmc.devlaunchinjector.Main",
               "--gameDir", str(game), "--username", "FrostWitness", "--uuid", "6e2da65f75cf4548a7eff895f27523ec",
               "--accessToken", "0", "--assetsDir", str(args.assets.resolve()), "--assetIndex", args.asset_index]
    argfile = root / "observer-arguments.txt"
    argfile.write_text("\n".join(map(argument, vm_args)), encoding="utf8")
    try:
        with (root / "observer.log").open("wb") as output:
            proc = subprocess.Popen([args.java, "@" + str(argfile)], cwd=game, stdout=output, stderr=subprocess.STDOUT)
            print("Observer started", proc.pid, flush=True)
            try:
                result = proc.wait(timeout=600)
            finally:
                if proc.poll() is None:
                    proc.terminate()
                    try:
                        proc.wait(timeout=10)
                    except subprocess.TimeoutExpired:
                        proc.kill()
                        proc.wait()
            print("Observer exited", proc.pid, proc.returncode, flush=True)
            return result
    finally:
        argfile.unlink(missing_ok=True)
        (root / "launch.json").unlink(missing_ok=True)


if __name__ == "__main__":
    raise SystemExit(main())

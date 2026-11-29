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


def record(path, **fields):
    with path.open("a", encoding="utf8") as output:
        print(json.dumps({"time": datetime.now().astimezone().isoformat(), **fields}), file=output)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--directory", required=True, type=Path)
    parser.add_argument("--assets", required=True, type=Path)
    parser.add_argument("--asset-index", default="34")
    parser.add_argument("--java", default=str(Path(os.environ.get("JAVA_HOME", "")) / "bin/java.exe") if os.name == "nt" else "java")
    args = parser.parse_args()
    root = args.directory.resolve()
    root.mkdir(parents=True, exist_ok=True)
    ledger = root / "observer-host.jsonl"
    deadline = time.monotonic() + 900
    while not (root / "port").is_file() or not (root / "launch.json").is_file():
        if time.monotonic() >= deadline:
            raise RuntimeError("The host did not publish the local test endpoint")
        time.sleep(1)
    while True:
        cpu = psutil.cpu_percent(interval=10)
        free = psutil.virtual_memory().available / 2**30
        record(ledger, cpu10s=cpu, availableGiB=round(free, 2))
        if cpu <= 75 and free >= 4.5:
            break
        if time.monotonic() >= deadline:
            raise RuntimeError("Observer did not have sufficient host resources")
        time.sleep(10)
    launch = json.loads((root / "launch.json").read_text(encoding="utf8"))
    game = root / "observer"
    game.mkdir(exist_ok=True)
    (game / "options.txt").write_text("renderDistance:3\nsimulationDistance:5\nmaxFps:30\nsoundCategory_master:0.0\n"
                                      "onboardAccessibility:false\npauseOnLostFocus:false\nskipMultiplayerWarning:true\n", encoding="utf8")
    # A normal Fabric rendering client receives the host's packets without a second GameTest thread or its Phaser.
    ordinary_args = [arg for arg in launch["vmArgs"] if not arg.startswith("-Dfabric.client.gametest")]
    vm_args = [*ordinary_args, "-Xmx1280m", "-XX:ActiveProcessorCount=3", "-Dconvert_table.ordinaryWitness=true",
               "-Dconvert_table.witnessDir=" + str(root), "-cp", launch["classpath"], "net.fabricmc.devlaunchinjector.Main",
               "--gameDir", str(game), "--username", "FrostWitness", "--uuid", "6e2da65f75cf4548a7eff895f27523ec",
               "--accessToken", "0", "--assetsDir", str(args.assets.resolve()), "--assetIndex", args.asset_index,
               "--width", "960", "--height", "540"]
    argfile = root / "observer-arguments.txt"
    command = [args.java, *vm_args]
    if os.name == "nt" and len(subprocess.list2cmdline(command)) > 32000:
        # Java's Windows argument-file reader uses the active native code page.
        # Prefer CreateProcessW's Unicode argv whenever the command fits.
        import ctypes
        encoding = "cp" + str(ctypes.windll.kernel32.GetACP())
        argfile.write_text("\n".join(map(argument, vm_args)), encoding=encoding)
        command = [args.java, "@" + str(argfile)]
    try:
        with (root / "observer.log").open("wb") as output:
            proc = subprocess.Popen(command, cwd=game, stdout=output, stderr=subprocess.STDOUT)
            created = psutil.Process(proc.pid).create_time()
            record(ledger, event="start", pid=proc.pid, started=created, kind="observer Minecraft")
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
                record(ledger, event="exit", pid=proc.pid, started=created, exited=proc.poll() is not None, exit=proc.returncode)
            print("Observer exited", proc.pid, proc.returncode, flush=True)
            return result or (0 if (root / "observer-passed").is_file() and not (root / "failed").exists() else 1)
    finally:
        argfile.unlink(missing_ok=True)
        (root / "launch.json").unlink(missing_ok=True)


if __name__ == "__main__":
    raise SystemExit(main())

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


def wait_with_native_diagnostics(proc, ledger, timeout):
    """Read Windows debugger events from this child only. Pass JVM-managed first-chance exceptions back unchanged."""
    import ctypes as c
    from ctypes import wintypes as w
    import ntpath

    class ExceptionRecord(c.Structure):
        _fields_ = [("code", w.DWORD), ("flags", w.DWORD), ("nested", c.c_void_p), ("address", c.c_void_p),
                    ("count", w.DWORD), ("parameters", c.c_size_t * 15)]

    class ExceptionEvent(c.Structure):
        _fields_ = [("exception", ExceptionRecord), ("first_chance", w.DWORD)]

    class Payload(c.Union):
        _fields_ = [("exception", ExceptionEvent), ("image_file", w.HANDLE), ("exit_code", w.DWORD)]

    class DebugEvent(c.Structure):
        _fields_ = [("type", w.DWORD), ("pid", w.DWORD), ("tid", w.DWORD), ("data", Payload)]

    kernel = c.WinDLL("kernel32", use_last_error=True)
    kernel.WaitForDebugEvent.argtypes = [c.POINTER(DebugEvent), w.DWORD]
    kernel.ContinueDebugEvent.argtypes = [w.DWORD, w.DWORD, w.DWORD]
    kernel.K32GetMappedFileNameW.argtypes = [w.HANDLE, c.c_void_p, w.LPWSTR, w.DWORD]
    kernel.VirtualQueryEx.argtypes = [w.HANDLE, c.c_void_p, c.c_void_p, c.c_size_t]
    kernel.VirtualQueryEx.restype = c.c_size_t
    kernel.CloseHandle.argtypes = [w.HANDLE]
    first_breakpoint = True
    handled_faults = 0
    end = time.monotonic() + timeout
    event = DebugEvent()
    while time.monotonic() < end:
        if not kernel.WaitForDebugEvent(c.byref(event), 250):
            if c.get_last_error() == 121:  # ERROR_SEM_TIMEOUT
                continue
            raise c.WinError(c.get_last_error())
        resume = 0x00010002  # DBG_CONTINUE
        if event.type == 1:  # EXCEPTION_DEBUG_EVENT
            exc = event.data.exception
            code = exc.exception.code
            if first_breakpoint and code == 0x80000003 and exc.first_chance:
                first_breakpoint = False  # Initial system debugger breakpoint, before Java main.
            else:
                resume = 0x80010001  # DBG_EXCEPTION_NOT_HANDLED lets the child's own exception filters run.
                if exc.first_chance:
                    handled_faults += 1
                else:
                    address = exc.exception.address or 0
                    module = c.create_unicode_buffer(2048)
                    kernel.K32GetMappedFileNameW(proc._handle, address, module, len(module))
                    memory = c.create_string_buffer(64)
                    queried = kernel.VirtualQueryEx(proc._handle, address, memory, len(memory))
                    base = c.c_void_p.from_buffer(memory, c.sizeof(c.c_void_p)).value if queried else None
                    record(ledger, event="unhandled-native-exception", pid=proc.pid, thread=event.tid,
                           code=f"0x{code:08X}", module=ntpath.basename(module.value) or "unmapped",
                           moduleOffset=hex(address-base) if base else None)
        elif event.type in (3, 6) and event.data.image_file:  # CREATE_PROCESS / LOAD_DLL image file handles.
            kernel.CloseHandle(event.data.image_file)
        if not kernel.ContinueDebugEvent(event.pid, event.tid, resume):
            raise c.WinError(c.get_last_error())
        if event.type == 5:  # EXIT_PROCESS_DEBUG_EVENT
            record(ledger, event="native-child-exit", pid=proc.pid, exit=event.data.exit_code,
                   firstChanceEventsPassed=handled_faults)
            return proc.wait(timeout=10)
    raise subprocess.TimeoutExpired("Minecraft observer", timeout)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--directory", required=True, type=Path)
    parser.add_argument("--assets", required=True, type=Path)
    parser.add_argument("--asset-index", default="34")
    parser.add_argument("--backend", choices=("default", "opengl", "vulkan"), default="default")
    parser.add_argument("--driver", choices=("gametest", "ordinary"), default="gametest")
    parser.add_argument("--production-jar", type=Path, help="Load the release JAR in the ordinary client instead of the development class directories")
    parser.add_argument("--native-diagnostics", action="store_true", help="On Windows, record unhandled native exceptions from this observer")
    parser.add_argument("--keep-host-on-failure", action="store_true", help="Leave a host waiting for a replacement observer")
    parser.add_argument("--java", help="Override the host's exact Java executable")
    args = parser.parse_args()
    if args.native_diagnostics and os.name != "nt":
        parser.error("--native-diagnostics requires Windows")
    if args.production_jar and (args.driver != "ordinary" or not args.production_jar.is_file()):
        parser.error("--production-jar requires an existing release JAR and --driver ordinary")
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
    (game / "options.txt").write_text(f'preferredGraphicsBackend:"{args.backend}"\n'
                                      "renderDistance:5\nsimulationDistance:5\nmaxFps:30\nsoundCategory_master:0.0\n"
                                      'renderClouds:"false"\nchunkSectionFadeInTime:0.0\nsoundCategory_music:0.0\n'
                                      "onboardAccessibility:false\npauseOnLostFocus:false\nskipMultiplayerWarning:true\n", encoding="utf8")
    platform_args = launch["vmArgs"]
    classpath = launch["classpath"]
    entrypoint = "net.fabricmc.devlaunchinjector.Main"
    driver = "-Dconvert_table.milestoneTest=observer"
    if args.driver == "ordinary":
        platform_args = [arg for arg in platform_args if not arg.startswith("-Dfabric.client.gametest")]
        driver = "-Dconvert_table.ordinaryWitness=true"
    if args.production_jar:
        # Launch KnotClient directly so the development injector cannot add the four exploded mod roots again.
        release = args.production_jar.resolve()
        roots = {Path(path).resolve() for path in launch["productionRoots"]}
        entries = [Path(path).resolve() for path in classpath.split(os.pathsep)]
        if roots.isdisjoint(entries):
            raise RuntimeError("The host classpath does not expose its declared production mod roots")
        classpath = os.pathsep.join(map(str, [release, *(entry for entry in entries if entry not in roots)]))
        platform_args = [arg for arg in platform_args if not arg.startswith("-Dfabric.dli.")]
        properties = launch["loaderProperties"].copy()
        groups = properties.get("fabric.classPathGroups", "").split(os.pathsep * 2)
        remaining = [os.pathsep.join(p for p in group.split(os.pathsep) if p and Path(p).resolve() not in roots) for group in groups]
        properties["fabric.classPathGroups"] = (os.pathsep * 2).join(group for group in remaining if group)
        platform_args.extend("-D" + key + "=" + value for key, value in properties.items())
        platform_args.append("-Dconvert_table.witnessJar=" + str(release))
        entrypoint = "net.fabricmc.loader.impl.launch.knot.KnotClient"
    backend = ["-Dconvert_table.testBackend=" + args.backend] if args.backend != "default" else []
    vm_args = [*platform_args, *backend, "-Xmx1280m", "-XX:ActiveProcessorCount=3", "-XX:ErrorFile=" + str(root / "observer-hs-err-%p.log"), driver,
               "-Dconvert_table.witnessDir=" + str(root), "-cp", classpath, entrypoint,
               "--gameDir", str(game), "--username", "FrostWitness", "--uuid", "6e2da65f75cf4548a7eff895f27523ec",
               "--accessToken", "0", "--assetsDir", str(args.assets.resolve()), "--assetIndex", args.asset_index,
               "--width", "960", "--height", "540"]
    argfile = root / "observer-arguments.txt"
    java = args.java or launch["java"]
    command = [java, *vm_args]
    if os.name == "nt" and len(subprocess.list2cmdline(command)) > 32000:
        # Java's Windows argument-file reader uses the active native code page.
        # Prefer CreateProcessW's Unicode argv whenever the command fits.
        import ctypes
        encoding = "cp" + str(ctypes.windll.kernel32.GetACP())
        argfile.write_text("\n".join(map(argument, vm_args)), encoding=encoding)
        command = [java, "@" + str(argfile)]
    try:
        with (root / "observer.log").open("wb") as output:
            flags = 0x00000002 if args.native_diagnostics else 0  # DEBUG_ONLY_THIS_PROCESS
            proc = subprocess.Popen(command, cwd=game, stdout=output, stderr=subprocess.STDOUT, creationflags=flags)
            created = psutil.Process(proc.pid).create_time()
            record(ledger, event="start", pid=proc.pid, started=created, kind="observer Minecraft")
            print("Observer started", proc.pid, flush=True)
            try:
                result = wait_with_native_diagnostics(proc, ledger, 600) if args.native_diagnostics else proc.wait(timeout=600)
            finally:
                if proc.poll() is None:
                    if args.native_diagnostics:
                        import ctypes
                        ctypes.windll.kernel32.DebugActiveProcessStop(proc.pid)
                    proc.terminate()
                    try:
                        proc.wait(timeout=10)
                    except subprocess.TimeoutExpired:
                        proc.kill()
                        proc.wait()
                record(ledger, event="exit", pid=proc.pid, started=created, exited=proc.poll() is not None, exit=proc.returncode)
            print("Observer exited", proc.pid, proc.returncode, flush=True)
            passed = (root / "observer-passed").is_file() and not (root / "failed").exists()
            if (result or not passed) and not args.keep_host_on_failure and not (root / "failed").exists():
                temporary = root / "observer-failure.writing"
                temporary.write_text(f"Observer process exited with {result} before completing the remote checks", encoding="utf8")
                temporary.replace(root / "failed")
            return result or (0 if passed else 1)
    finally:
        argfile.unlink(missing_ok=True)
        if not args.keep_host_on_failure or (root / "observer-passed").exists():
            (root / "launch.json").unlink(missing_ok=True)


if __name__ == "__main__":
    raise SystemExit(main())

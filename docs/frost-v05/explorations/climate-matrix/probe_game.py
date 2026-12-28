"""Optional live, local Vanilla 26.4.1 probe (no Fabric, account, RCON, EULA change or production world).
Runs Mojang's GameTest launcher in a fresh tmp directory. Explicitly verifies independent score counters,
not the vacuous dummy test that only keeps the world loaded. Stdlib. Java 25, exact release bundle.
"""
import argparse,hashlib,json,re,subprocess,tempfile
from pathlib import Path
from climate import *
from registry import BUNDLE
def write(root,rel,body):
    p=root/rel;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body if isinstance(body,str) else json.dumps(body),encoding="utf-8")
def run(jar,java,work):
    need(hashlib.sha1(jar.read_bytes()).hexdigest()==BUNDLE,"expected exact vanilla server bundle")
    pack=work/"packs"/"climate_probe"; pos="8 64 8"
    write(pack,"pack.mcmeta",{"pack":{"description":"Climate registry and source checks (temporary)","min_format":[129,0],"max_format":[129,0]}})
    write(pack,"data/frost_probe/test_environment/bench.json",{"type":"minecraft:function","setup":"frost_probe:prepare"})
    write(pack,"data/frost_probe/test_instance/bench.json",{"type":"minecraft:function","function":"minecraft:always_pass","structure":"minecraft:empty","environment":"frost_probe:bench","max_ticks":10,"setup_ticks":120,"required":True})
    write(pack,"data/frost_probe/function/prepare.mcfunction","forceload add 0 0\nschedule function frost_probe:ready 2t\n")
    write(pack,"data/frost_probe/function/ready.mcfunction",f"execute if loaded {pos} run function frost_probe:run\nexecute unless loaded {pos} run schedule function frost_probe:ready 2t\n")
    items=sorted(check_registry() | {r['key'] for r in ROW})
    commands=["scoreboard objectives add clm dummy", f"setblock {pos} minecraft:barrel"]
    for k in ("biomes","items","negative","loot"):commands+=["scoreboard players set #"+k+" clm 0"]
    for b in sorted(IDX):
        commands += [f"fillbiome 0 56 0 15 72 15 minecraft:{b}",f"execute if biome {pos} minecraft:{b} run scoreboard players add #biomes clm 1"]
    for i in items:
        commands += [f"item replace block {pos} container.0 with minecraft:{i}",f"execute if items block {pos} container.0 minecraft:{i} run scoreboard players add #items clm 1"]
    commands += [f"execute unless biome {pos} minecraft:the_end run scoreboard players add #negative clm 1",
                 f"execute unless items block {pos} container.0 minecraft:nether_star run scoreboard players add #negative clm 1"]
    fixture="10 64 8"; loot=read_tsv("loot-probes.tsv")
    for rr in loot:
        tool="minecraft:"+rr["tool"]
        commands += [f"setblock {fixture} minecraft:{rr['block']}",f"item replace block {pos} container.1 with minecraft:stick",
            f"loot replace block {pos} container.1 1 mine {fixture} {tool}",
            f"execute {'if' if rr['mode']=='present' else 'unless'} items block {pos} container.1 minecraft:{rr['want']} run scoreboard players add #loot clm 1"]
    for q,n in [('biomes',len(IDX)),('items',len(items)),('negative',2),('loot',len(loot))]:
        commands += [f"execute if score #{q} clm matches {n} run say CLM_{q.upper()}_{n}_PASS"]
    write(pack,"data/frost_probe/function/run.mcfunction","\n".join(commands)+"\n")
    opts=[java,"-Xmx768m","-XX:ActiveProcessorCount=2","-DbundlerMainClass=net.minecraft.gametest.Main","-jar",str(jar),
           "--universe",str(work/"fresh-world"),"--packs",str(work/"packs"),"--tests","frost_probe:bench","--report",str(work/"probe.xml")]
    cp=subprocess.run(opts,cwd=work,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=180,text=True)
    (work/"probe.log").write_text(cp.stdout,encoding="utf-8")
    tags={f"CLM_{q}_{n}_PASS" for q,n in [('BIOMES',57),('ITEMS',len(items)),('NEGATIVE',2),('LOOT',len(loot))]}
    seen={t for t in tags if re.search(r'\[Server\] '+t+r'\s*$',cp.stdout,re.M)}
    if cp.returncode or seen!=tags:
        raise ValueError("live probe did not verify: "+str(tags-seen)+"\n"+"\n".join(cp.stdout.splitlines()[-20:])+"\nwork: "+str(work))
    return {"server_sha1":BUNDLE,"version":"26.4.1","biome_set_readback":len(IDX),"vanilla_item_stack_readback":len(items),"negative_mismatches":2,"mine_loot_probes":len(loot),"mine_loot_negative":sum(x["mode"]=="absent" for x in loot),
            "observed_lines":[l for l in cp.stdout.splitlines() if any(t in l for t in seen)],"launcher_returned":cp.returncode}
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('jar',type=Path);p.add_argument('--java',default='java');p.add_argument('--output',type=Path);p.add_argument('--temp-parent',type=Path)
    a=p.parse_args();jar=a.jar.resolve();java=str(Path(a.java).resolve()) if '/' in a.java else a.java
    # GameTest unconditionally replaces its universe. Never accept a user-provided universe; create our own.
    with tempfile.TemporaryDirectory(prefix="clm-vanilla-",dir=a.temp_parent) as tmp:
        result=run(jar,java,Path(tmp))
    if a.output:a.output.write_text(json.dumps(result,indent=2)+"\n",encoding="utf-8")
    print(json.dumps(result,ensure_ascii=False))
if __name__=="__main__":main()

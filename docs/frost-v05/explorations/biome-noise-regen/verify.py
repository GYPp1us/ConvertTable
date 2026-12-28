"""Default: recompute all simulations, verify frozen CSV and results, and test safety invariants."""
import argparse, csv, hashlib, io, json, random, statistics, time
from pathlib import Path
from economy import Eco, Stones, simulate, earning_area, artificial_summit, HarvestBook, prime_summit, snowball_probability
from terrain import *
from figure import figure

HERE=Path(__file__).resolve().parent
FILES=HERE/"evidence"

def read_csv(file):
    with (FILES/file).open(newline="") as f:return list(csv.DictReader(f))

def csv_text(header,rows):
    out=io.StringIO(); w=csv.writer(out,lineterminator="\n"); w.writerow(header);w.writerows(rows);return out.getvalue()

def serial(obj):
    return json.dumps(obj,ensure_ascii=False,sort_keys=True,indent=2)+"\n"

def scene():
    ore_rows=read_csv("ore.csv")
    native=[tuple(int(r[k]) for k in ("x","y","z")) for r in ore_rows]
    flagged=next(p for p,r in zip(native,ore_rows) if r["protected_interior"]=="1")
    cols={(int(r["x"]),int(r["z"])):int(r["vanilla_solid_top_y"]) for r in read_csv("columns.csv")}
    oak={tuple(int(r[k]) for k in ("x","y","z")):r["block"] for r in read_csv("oak.csv")}
    return native,flagged,cols,oak

def checks():
    checks=[]
    def check(claim,condition):
        if not condition:raise AssertionError(claim)
        checks.append(claim)
    native,flagged,cols,oak=scene()
    v=dict(line.split("=") for line in (FILES/"vanilla.txt").read_text().splitlines())
    check("verified native fixtures: release, column count, ore count",v["release"]=="26.4.1" and len(cols)==289 and len(native)==int(v["raw_ore"]))
    check("generic setter misses real vein; interior veto falls through",v["generic_level_writes"]=="0" and v["interior_veto_ignored"]=="true" and flagged in native)
    check("real oak fixture includes trunks and foliage; schedules cannot run on live world",int(v["oak_logs"])==5 and int(v["oak_leaves"])==53 and int(v["oak_scheduled_ticks"])>0)
    w=ScratchMap();p=(1,14,1)
    job=propose(w,p,"ore");w.set(p,"stone","player")
    check("same material placed between snapshot and commit",not commit(w,[job])[0] and w.get(p).origin=="player")
    w=ScratchMap(); job=propose(w,p,"ore");w.set((1,15,1),"wire","player")
    check("new redstone or load-bearing neighbor invalidates a stale proposal",not commit(w,[job])[0])
    w=ScratchMap(); job=propose(w,p,"ore");w.occupied.add(p)
    check("a player entering after plan cannot be buried",not commit(w,[job])[0])
    w=ScratchMap(); check("malicious or unsupported feature output remains inert",not commit(w,[propose(w,p,"lava")])[0])
    w=ScratchMap(); w.set((2,15,2),"piston","player")
    check("diagonal building support has an exclusion halo",not commit(w,[propose(w,p,"ore")])[0])
    w=ScratchMap(); job=propose(w,p,"ore");w.claim_epoch+=1
    check("boundary edit cancels old snapshot",not commit(w,[job])[0])
    w=ScratchMap(); job=propose(w,p,"ore");w.owner="B"
    check("two cores cannot replay against each other's claim",not commit(w,[job])[0])
    w=ScratchMap(); job=propose(w,(15,9,0),"ore");w.unloaded.add((1,0))
    check("cross-border support read waits without forced loads",not commit(w,[job])[0] and w.committed==0)
    w=ScratchMap();w.set(p,"air","player");check("deliberate room stays hollow",not commit(w,[propose(w,p,"stone","regen")])[0])
    w=ScratchMap();w.set(p,"air","harvest-void")
    check("only registered harvest void can be repaired in the regrowth pass",not commit(w,[propose(w,p,"stone")])[0] and commit(w,[propose(w,p,"stone","regen")])[0]=={p})
    w=ScratchMap();job=propose(w,p,"ore");one,_=commit(w,[job]);two,_=commit(w,[job])
    check("double delivery is idempotent",one=={p} and not two)
    w=ScratchMap()
    for pos in native:w.set(pos,"stone","worldgen")
    w.set(flagged,"stone","player")
    projected,_=commit(w,[propose(w,pos,"ore") for pos in native],"ore")
    check("real 4-chunk vein keeps at least 70% while interior and support ring survive",len(projected)>=.70*len(native) and not projected.intersection([flagged,*adj(flagged)]))
    w=ScratchMap()
    for pos in native:w.set(pos,"stone","worldgen")
    w.set(flagged,"stone","player"); vein=PaidVein(w,native)
    delayed=vein.queue[7];w.set(delayed,"stone","player");n=0
    for minute in range(1,61):
        n+=vein.tick(w,minute,4)   # 256 columns, 1/4 of 16 work/min reserved for ore
        assert vein.tick(w,minute,4)==0
    check("real vein pays per placed block across 60 minutes, with zero free duplicate or stale writes",
          n==60 and vein.spent==240 and w.get(delayed).origin=="player" and w.get(flagged).origin=="player")
    w.claim_epoch+=1
    check("claim rollback cancels remaining ore budget",vein.tick(w,74,400)==0)
    w=ScratchMap();tiny=[(1,7,0),(2,7,0)];w.set(tiny[0],"concrete","worldgen")
    check("a clipped vein below minimum fraction produces no confetti",not commit(w,[propose(w,q,"ore") for q in tiny],"ore")[0])
    w=ScratchMap(); pset=sorted(oak)
    for pos in pset:w.set(pos,"air" if pos[1]>=16 else "dirt","worldgen")
    plant=[propose(w,pos,"tree:"+oak[pos],"plant") for pos in pset];got,_=commit(w,plant,"plant")
    check("whole native oak footprint commits in a clear field",len(got)==len(pset))
    w=ScratchMap()
    for pos in pset:w.set(pos,"air" if pos[1]>=16 else "dirt","worldgen")
    w.set(pset[-1],"glass","player");plant=[propose(w,pos,"tree:"+oak[pos],"plant") for pos in pset]
    check("native oak overlaps one roof: no partial stem or canopy",not commit(w,plant,"plant")[0] and w.committed==0)
    w=ScratchMap();check("thin rim and ceiling are not a target",not commit(w,[propose(w,(24,31,0),"moss"),propose(w,(25,9,0),"moss")])[0])
    w=ScratchMap(); leak=(26,10,0); job=propose(w,leak,"moss","middle")
    check("outflow does not silently grant new territory",not commit(w,[job])[0])
    w.allowed_outflow.add(leak);w.claim_epoch+=1
    check("a newly authorized, loaded leak footprint can pass; old proposal is stale",
          not commit(w,[job])[0] and commit(w,[propose(w,leak,"moss","middle")])[0]=={leak})
    w=ScratchMap();w.allowed_outflow.add(leak);w.set(leak,"stone","player")
    check("ring escape never grants permission over a house outside the shell",not commit(w,[propose(w,leak,"moss","middle")])[0])
    check("near habitat preserves role, far dissolves only different roles, unknown skips",
          middle("grass","forest",1)=="podzol" and middle("grass","badlands",2)=="ash"
          and middle("deepslate","badlands",3) is None and middle("chest","forest",0) is None)
    w=ScratchMap();w.set(p,"grass","worldgen");tk=middle_pass(w,p,"badlands",2,5,True)
    check("distant climate leaves visible ash for two loaded minutes and requires the inner ring",
          tk is not None and w.get(p).block=="ash" and not mature_ash(w,tk,6,True,"badlands") and
          not mature_ash(w,tk,8,False,"badlands") and mature_ash(w,tk,8,True,"badlands","sandstone") and not mature_ash(w,tk,9,True,"badlands"))
    w=ScratchMap();w.set(p,"grass","worldgen");tk=middle_pass(w,p,"badlands",2,5,True);w.set(p,"stone","player")
    check("a player repairing an ash cell overrides its old redevelopment ticket",not mature_ash(w,tk,12,True,"badlands"))
    w=ScratchMap();w.set(p,"grass","worldgen");tk=middle_pass(w,p,"badlands",2,5,True);w.claim_epoch+=1
    check("a foreign habitat or revised claim cannot reuse ash from an old ticket",not mature_ash(w,tk,12,True,"lush"))
    terrain=terrain_heights(cols);check("projected terrain has relief with no sheer cut or roof penetration",
        min(terrain.values())<16<max(terrain.values()) and max(abs(y-16) for y in terrain.values())<=2 and
        all(y<=ScratchMap.roof(x,z)-2 for (x,z),y in terrain.items()))
    book=HarvestBook();book.available[p]=(3,"ore")
    check("full hopper, stale sample, then exactly one successful weighted debit",
          (book.finish(p,3,"ore",auto=True,inserted=False),book.finish(p,2,"ore"),book.finish(p,3,"ore",auto=True),
           book.finish(p,3,"ore"),book.debit)==(0,0,4,0,4))
    core=[("b",{(1,1),(1,2)}),("a",{(1,1),(3,4)})]
    check("overlapping/stacked productive footprint is counted exactly once",earning_area(core)=={"a":2,"b":1}==earning_area(list(reversed(core))))
    e=Eco.mature(256,Stones(harvesters=6));e.step(manual=40);snapshot=e.save()
    for _ in range(100):e.step(manual=60,automated=True,free_output=30,loaded=False)
    check("unloaded time mints nothing",snapshot==e.save())
    r=Eco.restore(snapshot)
    for i in range(60):
        ops=(4*(i%3),i%2==0,5*(i%4));e.step(*ops);r.step(*ops)
    check("checkpoint, resume, H/ash/stock/remainders are replay-equivalent",r.save()==e.save())
    e=Eco.mature(256); e.ash=e.area;e.stock=e.credit=0.;e.dormant=True
    for _ in range(160):e.step()
    check("full ash & zero stock can recover without a seed payout",not e.dormant and e.ash==0 and e.credit==e.buffer)
    e1=Eco.mature(256,Stones(guard=1));e16=Eco.mature(256,Stones(guard=16))
    check("Vallum does not stack",e1.buffer==e16.buffer and all(e1.step(40)==e16.step(40) for _ in range(40)))
    a=Eco.mature(256,Stones(lux=3));b=Eco.mature(256,Stones(lux=33))
    check("Lux bounded under spam",all(a.step(20)==b.step(20) for _ in range(40)) and a.stones.front==b.stones.front)
    pad={(x,z) for x in range(-2,3) for z in range(-2,3)}
    check("warm overworld summit fits; a level too low fails; natural cold bypasses built summit",
        artificial_summit(127,63,-64,320,pad) and not artificial_summit(126,63,-64,320,pad) and artificial_summit(10,63,-64,320,[],True))
    check("24 columns, a vertical pile, sparse disconnected snow and outside-7×7 stock do not pass",
        all(not artificial_summit(127,63,-64,320,s) for s in (list(sorted(pad))[:-1],[(0,0)]*60,
             {(x,z) for x in range(-5,6) for z in range(-5,6) if (x+z)%2==0}, {(x+7,z) for x,z in pad})))
    check("short custom build height uses relative threshold with ceiling headroom",
        artificial_summit(84,63,0,96,pad) and not artificial_summit(94,63,0,96,pad))
    check("registered iron preset uses real ore host tags and produces a separate normal-scale result",
          int(v["registered_iron_size9_blocks"])==len(read_csv("iron-default.csv"))>0)
    check("optional costed snow bootstrap cannot transform unapproved water; 24/25-minute gate",
           not prime_summit(127,63,-64,320,pad,25,False) and
           not artificial_summit(127,63,-64,320,prime_summit(127,63,-64,320,pad,24,True)) and
           artificial_summit(127,63,-64,320,prime_summit(127,63,-64,320,pad,25,True)))
    check("hot-biome snow golem loot is possible but not a deterministic first source",
           snowball_probability(8,60)<.52 and .97<snowball_probability(12,60)<.98)
    hcols={(int(r["x"]),int(r["z"])):int(r["vanilla_solid_top_y"]) for r in read_csv("columns-holdout.csv")}
    h=terrain_heights(hcols)
    check("second real seed and distant region keep relief bounded incl. quiet/flat ground",
          hcols!=cols and len(hcols)==289 and all(abs(y-16)<=2 and y<=ScratchMap.roof(*p)-2 for p,y in h.items()))
    return checks

def compute():
    tests=checks();native,center,columns,_=scene();protection=safety_matrix(native,center)
    def stats(p):
        s=[r for r in protection if r[1]==p]
        return {"scenes":len(s),"proposals":len(s)*len(native),"committed":sum(x[2] for x in s),"protected_overwrites":sum(x[3] for x in s)}
    allrows=[];summaries={}
    for n in ("gentle","mine","recover","auto_full","output_full","guarded","lux","slow","freeze"):
        rows,r=simulate(n);allrows.extend(rows);summaries[n]=r
    assert summaries["gentle"]["first_recession"] is None and summaries["gentle"]["slabs"]>0
    for n in ("mine","auto_full"):assert summaries[n]["first_recession"] and summaries[n]["ash_peak"]>0 and summaries[n]["slabs"]==0
    assert summaries["recover"]["end_health"]==1 and summaries["recover"]["end_ash"]==0
    assert summaries["output_full"]["harvest_work"]==0 and summaries["output_full"]["end_health"]==1
    assert summaries["guarded"]["ash_peak"]<summaries["mine"]["ash_peak"]
    assert all(summaries[n]["regrowth_work"]==summaries["gentle"]["regrowth_work"] for n in ("slow","freeze"))
    sizes=[]
    for area in (16,32,64,128,256,512,1024,4096):
        o=simulate("gentle",600,area)[1]
        sizes.append([area,o["regrowth_work"],o["slabs"],round(o["regrowth_work"]/area,5)])
    assert len({r[-1] for r in sizes})==1 and sizes[0][2]>=0
    bounded=terrain_heights(columns); native_inside=[columns[p] for p in bounded]
    holdout={(int(r["x"]),int(r["z"])):int(r["vanilla_solid_top_y"]) for r in read_csv("columns-holdout.csv")}
    h=terrain_heights(holdout)
    ablate=simulate("mine",protect_young=False)[1]
    assert ablate["harvest_work"]>summaries["mine"]["harvest_work"] and ablate["end_health"]>.9
    result={"ablation_mine_no_young_stock_guard":ablate,"checks":tests,"safety":{p:stats(p) for p in ("blacklist","whitelist","owned")},
        "terrain":{"native_all":[min(columns.values()),max(columns.values())],"inside_native":[min(native_inside),max(native_inside)],
             "applied_height":[min(bounded.values()),max(bounded.values())],"footprint_sample_count":len(bounded),"holdout_native":[min(holdout.values()),max(holdout.values())],"holdout_projected":[min(h.values()),max(h.values())]},
        "series":summaries, "measured_cost_unit":"harvest/regrowth in weighted work; areas in horizontal columns; times in loaded minutes"}
    return {"field-sheet.svg":figure(columns,bounded,allrows),"results.json":serial(result),
       "series.csv":csv_text(["case","minute","health","ash","reserve","dormant","hand","auto","regrowth","slabs"],allrows),
       "linearity.csv":csv_text(["area","regrowth_at_600_min","slabs","regrowth_per_area"],sizes),
       "protection.csv":csv_text(["map_seed_offset","policy","accepted","protected_overwrites"],protection)}

def main():
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument("--emit",action="store_true");parser.add_argument("--bench",action="store_true")
    args=parser.parse_args(); start=time.monotonic(); data=compute()
    for name,content in data.items():
        p=FILES/name
        if args.emit:p.write_bytes(content.encode("utf-8"))
        elif p.read_bytes()!=content.encode("utf-8"):raise AssertionError("evidence differs: "+name)
    print("PASS: 26.4.1 fixtures × protective journal, economic ledger, thresholds and deterministic replay.")
    print(f"{len(checks())} explicit invariants; 40 × 3 competing policies; 9 scenarios × 120 min; 8 plot sizes × 600 min.")
    if args.bench:
        native,center,_,_=scene(); runs=[]
        for _ in range(9):
            end=time.perf_counter_ns();safety_matrix(native,center);runs.append((time.perf_counter_ns()-end)/1e6)
        print(f"120 maps × {len(native)} proposals, Python single process : median {statistics.median(runs):.2f} ms / batch; max {max(runs):.2f} ms")
        print("Not server tick cost. Native API replay is separate; wall",round(time.monotonic()-start,2),"s")
if __name__=="__main__":main()

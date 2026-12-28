"""A tiny playable, deterministic ecology assembly preview. Does not drop items for free:
an emitted specimen is a *pending natural patch* subject to substrate/tool/health checks.
"""
import hashlib, json
from collections import Counter
from climate import *
class Terrarium:
    def __init__(self,seed):
        self.core=Core(seed);self.samples={};self.lithology={}
    def tick(self,pool,*,key=None,healthy=True,site_ok=True):
        if not healthy or not site_ok:return None
        biome=self.core.select(pool,key); row=IDX[biome]
        # Rotate eligible showcase beds independently of the visible climate deck.
        # Geology requires native height/material; never blocks ordinary coastal/forest succession.
        cmd=self.samples.get(biome,0)
        mat=tuple(sorted(harvest_list(row))); cycle,index=divmod(cmd,len(mat))
        def rank(pair):
            message=json.dumps(["frost-sample/1",self.core.seed,biome,cycle,*pair],separators=(",",":")).encode("ascii")
            return hashlib.sha256(message).digest(),pair
        specimen,tool=sorted(mat,key=rank)[index]
        self.samples[biome]=cmd+1;self.core.complete(pool,key)
        return {"biome":biome,"sample":specimen,"tool":tool or "ordinary","slate":SLATE[row["slate"]]}
    def ore_tick(self,biome,beds):
        # beds: real signed Y of a compatible bed, keyed by site class. No Y-independent ores.
        def at_height(g):
            pts=beds.get(g["bed"],())
            lo,hi=R["native_ore_heights"][g["feature"]]["min_y"],R["native_ore_heights"][g["feature"]]["max_y"]
            return any(lo<=y<=hi for y in pts)
        eligible=[g for g in ORE if g["source"]==biome and at_height(g)]
        if not eligible:return []
        # Credits external to this scheduler limit throughput. A single budget unit funds at most one patch.
        # Independent bed counters + oldest eligible first avoids resetting the queue on bed changes.
        def k(g):return g["source"]+"/"+g["feature"]+"/"+g["harvest"]
        def rank(g):return self.lithology.get(k(g),0),k(g)
        g=min(eligible,key=rank);self.lithology[k(g)]=self.lithology.get(k(g),0)+1
        return [g["harvest"]]
    def save(self):return json.dumps({"v":1,"core":json.loads(self.core.snapshot()),"samples":self.samples,"lithology":self.lithology},sort_keys=True)
    @classmethod
    def load(cls,blob):
        v=json.loads(blob);need(v['v']==1,"invalid field version");o=cls(v["core"]["seed"]);o.core=Core.restore(json.dumps(v["core"]))
        need(set(v["samples"])<=set(IDX),"invalid specimen counter")
        need(set(v["lithology"])<={g["source"]+"/"+g["feature"]+"/"+g["harvest"] for g in ORE},"invalid mineral counter")
        need(all(type(c)==int and c>=0 for c in [*v["samples"].values(),*v["lithology"].values()]),"invalid negative specimen counter")
        o.samples=v["samples"];o.lithology=v["lithology"];return o

def actual_sequence():
    goals=check_registry(); history=[];allbeds={}
    for g in ORE:allbeds.setdefault(g["bed"],[]).append(R["native_ore_heights"][g["feature"]]["probe_y"])
    for seed in range(32):
        t=Terrarium(seed);visits=Counter();crops=set();ores=set();time=0
        for p,biomes in POOL.items():
            n=max(len(list(harvest_list(IDX[b]))) for b in biomes)
            ore_n=max(sum(x["source"]==b for x in ORE) for b in biomes)
            for k in range(len(biomes)*max(n,ore_n)):
                event=t.tick(p);b=event['biome'];crops.add(event["sample"]);visits[b]+=1;time+=1
                ores.update(t.ore_tick(b,allbeds))
                if k%11==1:t=Terrarium.load(t.save())
            need(all(visits[b]>=len(list(harvest_list(IDX[b]))) for b in biomes),"palette fairness")
        need(crops|ores==goals,f"event replay missing {goals-(crops|ores)}")
        snapshot=t.save()
        for p in POOL:t.tick(p,healthy=False);t.tick(p,site_ok=False)
        need(t.save()==snapshot,"stressed habitat printed specimens")
        need(t.ore_tick("badlands",{})==[],"ore escaped geology bed")
        need(t.ore_tick("dripstone_caves",{"exposed_geode":[160]})==[],"geode above its real cap")
        history.append(time)
    return {"worlds":len(history),"funded_ecology_events_per_world":history[0],"funded_ecology_events_total":sum(history),
        "all_declared_harvests_exposed_per_world":len(goals),"habitats_per_world":len(IDX),
        "physical_scope":"Event scheduler offered ready specimens in eligible test beds; does not measure game ticks or pre-world resource placement."}

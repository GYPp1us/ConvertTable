"""Finite proposal / conditional commit protocol. The masks are fixtures, not the ring/BFS engine."""
from dataclasses import dataclass, replace
from collections import Counter
from math import hypot
from random import Random

NEIGHBORS=tuple((x,y,z) for x in (-1,0,1) for y in (-1,0,1) for z in (-1,0,1) if (x,y,z)!=(0,0,0))
NATURAL={"stone","deepslate","dirt","grass","podzol","sandstone","ore","ash","moss","rooted_dirt","air","flower"}
HARD={"glass","bedrock","concrete","iron_block","core","chest","crafting_table","wire","piston","water","lava","gravel","sand"}
TARGETS=NATURAL|{"tree:minecraft:dirt","tree:minecraft:oak_log","tree:minecraft:oak_leaves"}
ORIGINS={"worldgen","eco","harvest-void"}
def adj(p):
    x,y,z=p
    return [(x+a,y+b,z+c) for a,b,c in NEIGHBORS]
def chunk(p):
    return (p[0]//16,p[2]//16)

@dataclass(frozen=True)
class Cell:
    block:str
    origin:str
    revision:int=0
    entity:bool=False

class ScratchMap:
    def __init__(self):
        self.edits={}
        self.unloaded=set()
        self.occupied=set()
        self.allowed_outflow=set()  # paid, already loaded positions tagged by the upstream ring
        self.claim_epoch=1
        self.owner="A"
        self.committed=0
    def get(self,p):
        return self.edits.get(p,Cell("stone" if p[1]<=16 else "air","worldgen"))
    def set(self,p,b,origin):
        self.edits[p]=Cell(b,origin,self.get(p).revision+1)
    def interior(self,p):
        x,y,z=p
        # Upstream says where the ring reaches; our additional inset leaves the seal untouched.
        return ((x*x+z*z<=24**2 and 1<=y<=self.roof(x,z)-2) or p in self.allowed_outflow)
    @staticmethod
    def roof(x,z):
        return 35-round(hypot(x,z)/3)
    def snapshot(self,p):
        return (self.claim_epoch,self.owner,self.get(p),tuple(self.get(q) for q in adj(p)))

@dataclass(frozen=True)
class Edit:
    at:tuple
    new:str
    tag:str
    expected:tuple

def propose(w,p,new,tag="geology"):
    return Edit(p,new,tag,w.snapshot(p))

def check(w,edit,policy="owned",owner="A"):
    p=edit.at; c=w.get(p)
    if not w.interior(p):return "outside"
    if any(chunk(q) in w.unloaded for q in [p,*adj(p)]):return "unloaded"
    if policy=="blacklist": return "hard" if c.block in HARD or c.entity else "ok"
    if edit.new not in TARGETS:return "untested-output"
    if c.block not in NATURAL or c.block in HARD or c.entity:return "not-whitelisted"
    if policy=="whitelist":return "ok"  # deliberately weak control
    if w.owner!=owner or edit.expected!=w.snapshot(p):return "stale"
    if p in w.occupied:return "occupied"
    if edit.new=="air" and edit.tag!="contour":return "unknown-excavation"
    if c.origin not in ORIGINS:return "unowned"
    if any((n:=w.get(q)).origin not in ORIGINS or n.entity or n.block in HARD for q in adj(p)):return "protected-neighbor"
    if c.block==edit.new:return "same"
    if c.block=="air" and c.origin=="harvest-void" and edit.tag not in ("regen","plant"):
        return "deliberate-clearance"
    if c.block=="air" and edit.new=="ore":return "ore-needs-rock"
    # Ordinary native or unknown air under an existing house is never adoptable on the basis of air alone.
    return "ok"

def commit(w,edits,mode="point",policy="owned"):
    # Evaluate all against the SAME generation before mutation; serialize this short commit on game thread.
    # No neighbor/scheduled-physics/callback/entity actions are replayed by this reference.
    if len({e.at for e in edits})!=len(edits):raise ValueError("overlapping edits in one journal")
    decisions=[check(w,e,policy) for e in edits]; eligible=[e for e,d in zip(edits,decisions) if d=="ok"]
    if mode=="plant" and len(eligible)!=len(edits):eligible=[]
    if mode=="ore" and len(eligible)<.70*len(edits):eligible=[]
    for e in eligible:
        w.set(e.at,e.new,"eco");w.committed+=1
    return {e.at for e in eligible},Counter(decisions)

ROLES={"grass":"surface","podzol":"surface","moss":"surface","dirt":"subsoil","rooted_dirt":"subsoil","stone":"rock","deepslate":"deep","sandstone":"rock"}
FAMILIES={"forest":{"surface":"podzol","subsoil":"rooted_dirt","rock":"stone","deep":"deepslate"},
          "lush":{"surface":"moss","subsoil":"rooted_dirt","rock":"stone","deep":"deepslate"},
          "badlands":{"rock":"sandstone","deep":"deepslate"}}
def middle(block,target,axes_changed):
    """axes_changed: number (0..3) of incompatible moisture/thermal/substrate bands from upstream."""
    role=ROLES.get(block)
    if role is None:return None
    # No op if material role already fits; never dissolve every stone in a climate transition.
    counterpart=FAMILIES[target].get(role)
    if counterpart==block:return None
    if axes_changed>=2 or counterpart is None:return "ash"
    return counterpart

def terrain_heights(columns):
    """Project a bounded relief anomaly, not the absolute sea-level terrain, onto the local bed."""
    ref=columns[(0,0)]; result={}
    for (x,z),h in columns.items():
        if hypot(x,z)>24:continue
        taper=max(0.,min(1.,(24-hypot(x,z))/6.))
        delta=round(max(-2,min(2,(h-ref)/2))*taper)
        y=min(16+delta,ScratchMap.roof(x,z)-2); result[x,z]=y
    return result

def safety_matrix(positions,interior):
    rows=[]
    for rep in range(40):
        rng=Random(7203+rep)
        picks=rng.sample(sorted(set(positions)-{interior}),10)
        for policy in ("blacklist","whitelist","owned"):
            w=ScratchMap()
            # All hosts are genuine stone harvested from the native vein proposal, incl. identical
            # player stone, a protected hollow to preserve, old untracked stone, and a modded block entity.
            for p in positions:w.set(p,"stone","worldgen")
            for p in [interior,*picks[:4]]:w.set(p,"stone","player")
            for p in picks[4:6]:w.set(p,"stone","unknown")
            for p in picks[6:8]:w.set(p,"air","player")
            w.edits[picks[8]]=Cell("stone","worldgen",21,True)
            w.set(picks[9],"wire","player")
            all_edits=[propose(w,p,"ore") for p in positions]
            actual,counters=commit(w,all_edits,"point",policy)
            vulnerable=set([interior,*picks]); damaged=len(actual & vulnerable)
            rows.append((rep,policy,len(actual),damaged))
            if policy=="owned":assert not damaged and len(actual)>0
    return rows

@dataclass(frozen=True)
class AshTicket:
    at:tuple
    prior:Cell
    prior_owner:str
    allocation_epoch:int
    target:str
    ready:int
    ash_version:int


def middle_pass(w,point,target,axis_distance,minute,mid_reached):
    prior=w.get(point)
    block=middle(prior.block,target,axis_distance)
    if not mid_reached or block is None: return None
    accepted,_=commit(w,[propose(w,point,block,"middle")])
    if point not in accepted or block!="ash": return None
    return AshTicket(point,prior,w.owner,w.claim_epoch,target,minute+2,w.get(point).revision)


def mature_ash(w,ticket,minute,inner_reached,target,environment_block="stone"):
    if not ticket or not inner_reached or minute<ticket.ready:return False
    if (w.owner,w.claim_epoch,target)!=(ticket.prior_owner,ticket.allocation_epoch,ticket.target):return False
    c=w.get(ticket.at)
    if (c.block,c.origin,c.revision)!=("ash","eco",ticket.ash_version):return False
    ok,_=commit(w,[propose(w,ticket.at,environment_block,"regen")])
    return bool(ok)

def connected_order(cells):
    """6-neighbor breadth-first within each native vein island, deterministic on reload."""
    remaining=set(cells);out=[]
    while remaining:
        first=min(remaining,key=lambda p:(sum(v*v for v in p),p))
        remaining.remove(first); queue=[first]
        for p in queue:
            out.append(p);x,y,z=p
            face=((x-1,y,z),(x+1,y,z),(x,y-1,z),(x,y+1,z),(x,y,z-1),(x,y,z+1))
            for q in face:
                if q in remaining:remaining.remove(q);queue.append(q)
    return out


class PaidVein:
    """One paid lane owned by a plot. repeated servicing of the same minute mints no tokens."""
    def __init__(self,w,positions):
        self.epoch=w.claim_epoch;self.owner=w.owner
        allowed=[p for p in positions if check(w,propose(w,p,"ore"))=="ok"]
        self.queue=connected_order(allowed) if len(allowed)>=.70*len(positions) else []
        self.original={p:w.get(p) for p in self.queue}
        self.index=0;self.carry=0.;self.spent=0.;self.last=0
    def tick(self,w,loaded_minute,new_allocation):
        if new_allocation < 0:raise ValueError("negative allocation")
        if self.epoch!=w.claim_epoch or self.owner!=w.owner or loaded_minute<=self.last:return 0
        self.last=loaded_minute
        self.carry=min(self.carry+new_allocation,max(4.,2*new_allocation))
        done=0
        while self.carry>=4 and self.index<len(self.queue):
            p=self.queue[self.index]; self.index+=1
            if w.get(p)!=self.original[p]:continue
            applied,_=commit(w,[propose(w,p,"ore")])
            if applied:self.carry-=4;self.spent+=4;done+=1
        return done

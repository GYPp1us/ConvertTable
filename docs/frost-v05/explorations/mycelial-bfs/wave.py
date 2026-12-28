"""Exact 6-face wave on Minecraft 16^3 sections. Integer coordinates include negatives."""
from collections import defaultdict
from dataclasses import dataclass, field
from itertools import product
import time

N = 16
ALL = (1 << 4096) - 1
FACE = [sum(1 << i for i in range(4096) if (i >> shift) & 15 == 0)
        for shift in (0, 8, 4)]  # x, y, z; index = (y*16+z)*16+x
DIR = ((-1,0,0), (1,0,0), (0,-1,0), (0,1,0), (0,0,-1), (0,0,1))
ADV = (1,256,16)
START, PERIOD = (0,10,20), (2,2,5)

def add(p, q):
    return (p[0]+q[0],p[1]+q[1],p[2]+q[2])

def sect(p):
    return (p[0]//16,p[1]//16,p[2]//16)

def bit(p):
    return 1 << ((p[0]&15) | ((p[2]&15)<<4) | ((p[1]&15)<<8))

def xyz(s, i):
    return (16*s[0]+(i&15),16*s[1]+(i>>8),16*s[2]+((i>>4)&15))

def indices(mask):
    while mask:
        low = mask & -mask
        yield low.bit_length()-1
        mask ^= low

def or_at(dst, k, v):
    if v:
        dst[k] = dst.get(k,0) | v

def neighbors(s, m):
    """Section-local face dilation plus up to six exact nonwrapping face transfers."""
    mid = 0
    for axis,step in enumerate(ADV):
        lo = FACE[axis]
        hi = lo << (15*step)
        mid |= ((m & ~hi) << step) | ((m & ~lo) >> step)
        if m & lo:
            yield add(s,DIR[axis*2]), (m & lo) << (15*step)
        if m & hi:
            yield add(s,DIR[axis*2+1]), (m & hi) >> (15*step)
    if mid:
        yield s, mid

@dataclass
class World:
    # Hard absolute section limits here are an explicit world/policy limit, not evidence of sealing.
    lo: tuple = (-3,-2,-3)
    hi: tuple = (2,1,2)
    walls: dict = field(default_factory=dict)
    off: set = field(default_factory=set)
    # Optional active reservation. A stopped face is parked, not confused with a wall.
    soft: tuple | None = None
    def inside(self,s):
        return all(self.lo[a] <= s[a] <= self.hi[a] for a in range(3))
    def loaded(self,s):
        return (s[0],s[2]) not in self.off and (self.soft is None or
                all(self.soft[0][i]<=s[i]<=self.soft[1][i] for i in range(3)))
    def wall(self,p):
        return bool(self.walls.get(sect(p),0)&bit(p))
    def put(self,p,value=True):
        s=sect(p)
        if value: or_at(self.walls,s,bit(p))
        else: self.walls[s]=self.walls.get(s,0)&~bit(p)
    def box(self,a,b,openings=()):
        openings=set(openings)
        for p in product(*(range(x,y+1) for x,y in zip(a,b))):
            if p not in openings and any(p[k] in (a[k],b[k]) for k in range(3)):
                self.put(p)

class SectionLayer:
    """Each ring has independent visited sets, wavefront, parked ingress and logical clock."""
    def __init__(self,roots):
        self.roots=dict(roots)
        self.seen={c:{} for c in self.roots}
        self.front={c:{} for c in self.roots}
        self.wait={c:{} for c in self.roots}
        self.occupied={}
        self.initial=True
    def radius(self,world):
        # Generation is transactional with respect to the caller: only next generation is visible.
        occupied_add={}
        fresh={c:{} for c in self.roots}
        parked_add={c:{} for c in self.roots}
        awakened={c:[] for c in self.roots}
        for c in sorted(self.roots):
            offers={}
            if self.initial:
                p=self.roots[c]; or_at(offers,sect(p),bit(p))
            for s,mask in self.front[c].items():
                if not world.loaded(s):
                    # The source itself slept. Hold its outgoing moves at the *source*, see unload fence.
                    raise ValueError("source unloaded: call unload() at a generation boundary")
                for dst, bits in neighbors(s,mask & ~world.walls.get(s,0)):
                    or_at(offers,dst,bits)
                yield
            for s,bits in self.wait[c].items():
                if world.loaded(s):
                    # Parked target candidates do not cross a wall built meanwhile.
                    # Neighbors in another sleeping chunk cannot authorize propagation yet.
                    ready=0; had_sleeping=False
                    for src,possible in neighbors(s,bits):
                        if not world.inside(src): continue
                        if not world.loaded(src): had_sleeping=True; continue
                        origin=possible & self.seen[c].get(src,0) & ~world.walls.get(src,0)
                        if origin:
                            for dst,child in neighbors(src,origin):
                                if dst==s: ready|=child & bits
                    or_at(offers,s,ready)
                    # An initial core planted in a sleeping chunk resumes from its actual root.
                    if sect(self.roots[c])==s: or_at(offers,s,bit(self.roots[c]) & bits)
                    if (not had_sleeping) or ready==bits: awakened[c].append(s)
                yield
            for s,m in offers.items():
                if world.inside(s):
                    if not world.loaded(s): or_at(parked_add[c],s,m)
                    else:
                        delta=m & ~(self.occupied.get(s,0)|world.walls.get(s,0)|occupied_add.get(s,0))
                        if delta:
                            fresh[c][s]=delta; or_at(occupied_add,s,delta)
                yield
        for c in self.roots:
            for s in awakened[c]: self.wait[c].pop(s,None)
            for s,m in parked_add[c].items(): or_at(self.wait[c],s,m)
            for s,m in fresh[c].items(): or_at(self.seen[c],s,m)
        for s,m in occupied_add.items(): or_at(self.occupied,s,m)
        self.front=fresh
        self.initial=False
    def reopen(self,world,p):
        # Revisit neighbors, not the entire volume, when a player removes a barrier.
        for d in DIR:
            n=add(p,d); s=sect(n); b=bit(n)
            for c,seen in self.seen.items():
                if seen.get(s,0)&b: or_at(self.front[c],s,b)
    def maskmap(self,attr,c):
        return getattr(self,attr)[c]
    def count(self):
        return sum(m.bit_count() for m in self.occupied.values())

class VoxelLayer:
    """Independent, slow reference: x,y,z hash cells, explicit six-neighbor wave."""
    def __init__(self,roots):
        self.roots=dict(roots); self.owner={}
        self.front={c:set() for c in self.roots}
        self.wait={c:set() for c in self.roots}
        self.initial=True
    def radius(self,world):
        fresh={c:set() for c in self.roots}
        delta={}; parked={c:set() for c in self.roots}; wake={c:set() for c in self.roots}
        for c in sorted(self.roots):
            candidate={self.roots[c]} if self.initial else set()
            for i,p in enumerate(self.front[c]):
                if not world.loaded(sect(p)): raise ValueError("use boundary unload")
                if not world.wall(p): candidate.update(add(p,d) for d in DIR)
                if not i%128: yield
            for i,p in enumerate(self.wait[c]):
                if world.loaded(sect(p)):
                    around=[add(p,d) for d in DIR]
                    live=(p==self.roots[c] or any(world.loaded(sect(n)) and self.owner.get(n)==c
                                                 and not world.wall(n) for n in around))
                    if live: candidate.add(p); wake[c].add(p)
                    elif all(not world.inside(sect(q)) or world.loaded(sect(q)) for q in around): wake[c].add(p)
                if not i%128: yield
            for i,p in enumerate(candidate):
                s=sect(p)
                if world.inside(s):
                    if not world.loaded(s): parked[c].add(p)
                    elif p not in self.owner and p not in delta and not world.wall(p):
                        fresh[c].add(p); delta[p]=c
                if not i%128: yield
        self.owner.update(delta); self.front=fresh
        for c in self.roots:
            self.wait[c].difference_update(wake[c]); self.wait[c].update(parked[c])
        self.initial=False
    def reopen(self,world,p):
        for d in DIR:
            n=add(p,d)
            if n in self.owner:self.front[self.owner[n]].add(n)
    def maskmap(self,attr,c):
        pts=(p for p,v in self.owner.items() if v==c) if attr=='seen' else getattr(self,attr)[c]
        out={}
        for p in pts: or_at(out,sect(p),bit(p))
        return out
    def count(self): return len(self.owner)

class Engine:
    def __init__(self, kind, world, roots):
        self.kind=kind; self.world=world; self.roots=dict(roots)
        cls={'section':SectionLayer,'voxel':VoxelLayer}[kind]
        self.rings=[cls(roots) for _ in range(3)]
        self.tick=0
        # Unloaded source frontiers are suspended separately from *incoming* unvisited points.
        self.sleep=[{c:{} for c in self.roots} for _ in self.rings]
    def advance(self):
        for i,r in enumerate(self.rings):
            if self.tick >= START[i] and not (self.tick-START[i])%PERIOD[i]:
                yield from r.radius(self.world)
        self.tick+=1
    def run(self,n):
        for _ in range(n):
            for _ in self.advance(): pass
    def unload(self,column):
        self.world.off.add(column)
        for i,r in enumerate(self.rings):
            for c in r.roots:
                masks=r.maskmap('front',c)
                for s,m in list(masks.items()):
                    if (s[0],s[2])==column:
                        or_at(self.sleep[i][c],s,m)
                        if self.kind=='section': r.front[c].pop(s)
                        else: r.front[c].difference_update(xyz(s,j) for j in indices(m))
    def load(self,column):
        self.world.off.discard(column)
        for i,r in enumerate(self.rings):
            for c in r.roots:
                for s,m in list(self.sleep[i][c].items()):
                    if (s[0],s[2])==column:
                        del self.sleep[i][c][s]
                        if self.kind=='section': or_at(r.front[c],s,m)
                        else: r.front[c].update(xyz(s,j) for j in indices(m))
    def widen(self,lo,hi):
        if any(a>b for a,b in zip(lo,hi)):raise ValueError("invalid reservation")
        if self.world.soft:
            old_lo,old_hi=self.world.soft
            if any(lo[i]>old_lo[i] or hi[i]<old_hi[i] for i in range(3)):
                raise ValueError("widen only; shrinking requires explicit frontier suspension")
        self.world.soft=(tuple(lo),tuple(hi))

    def edit(self,p,sealed):
        self.world.put(p,sealed)
        if not sealed:
            for r in self.rings:r.reopen(self.world,p)
            for col in list(self.world.off):
                if any((sect(add(p,d))[0],sect(add(p,d))[2])==col for d in DIR):self.unload(col)
    def members(self,ring,p):
        r=self.rings[ring]
        if self.kind=='voxel':return r.owner.get(p)
        return next((c for c in r.roots if r.seen[c].get(sect(p),0)&bit(p)),None)

def slices(engine,n,budget_ms=None):
    """One physical tick = one service call. Stall logical time rather than catch-up bursts.
    A generator yields after <=1 section / 128 reference positions; timings include final commit.
    """
    end=engine.tick+n; result=[]; work=None
    while engine.tick<end:
        start=time.perf_counter_ns()
        if work is None:work=engine.advance()
        deadline=start+int((budget_ms or 1e12)*1e6)
        while True:
            try: next(work)
            except StopIteration:work=None; break
            if time.perf_counter_ns()>=deadline:break
        result.append((time.perf_counter_ns()-start)/1e6)
    return result

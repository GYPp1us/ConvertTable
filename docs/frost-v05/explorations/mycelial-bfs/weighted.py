"""Optional isotropic comparison. Synchronous loaded epoch only; all proper cube
substeps have to be open: corner and edge contacts are not touching passages."""
from itertools import product,combinations
from heapq import heappush,heappop
from collections import defaultdict
from time import perf_counter
import json,math
from pathlib import Path
from wave import ALL,ADV,FACE,DIR,World,add,sect,bit,or_at,xyz,indices,Engine
STEPS=[]
for d in product((-1,0,1),repeat=3):
    axes=[a for a in range(3) if d[a]]
    if not axes:continue
    checks=[tuple(d[a] if a in group else 0 for a in range(3)) for n in range(1,len(axes)+1)
            for group in combinations(axes,n)]
    STEPS.append((d,(0,10,14,17)[len(axes)],checks))

def shift(s,m,d):
    pieces=[(s,m)]
    for a,sg in enumerate(d):
        if not sg:continue
        k=ADV[a]; step=DIR[2*a+(sg==1)]; edge=FACE[a]<<(15*k if sg>0 else 0);out=[]
        for v,b in pieces:
            main=(b & ~edge) << k if sg>0 else (b & ~edge) >> k
            wrap=(b & edge) >> (15*k) if sg>0 else (b & edge) << (15*k)
            if main:out.append((v,main))
            if wrap:out.append((add(v,step),wrap))
        pieces=out
    return pieces

def weighted_sections(w,root,rad):
    cache={};bins=defaultdict(dict);cut=rad*10;seen={};or_at(bins[0],sect(root),bit(root))
    if w.wall(root) or not w.inside(sect(root)) or not w.loaded(sect(root)):return {}
    for t in range(cut+1):
        offers=bins.pop(t,{})
        for s,m in offers.items():
            m &= ~seen.get(s,0)
            if not m:continue
            or_at(seen,s,m)
            for d,cost,checks in STEPS:
                if t+cost>cut:continue
                key=(s,d)
                allow=cache.get(key)
                if allow is None:
                    bad=w.walls.get(s,0)
                    for off in checks:
                        for dst,region in shift(s,ALL,off):
                            hits=region if not w.inside(dst) or not w.loaded(dst) else w.walls.get(dst,0)&region
                            if hits:
                                for src,b in shift(dst,hits,tuple(-n for n in off)):
                                    if s==src:bad|=b
                    allow=ALL^bad;cache[key]=allow
                open_mask=m&allow
                if open_mask:
                    for dst,b in shift(s,open_mask,d):
                        or_at(bins[t+cost],dst,b & ~seen.get(dst,0))
    return seen

def oracle(w,root,rad):
    if w.wall(root) or not w.inside(sect(root)) or not w.loaded(sect(root)):return {}
    done=set();heap=[(0,root)];masks={};best={root:0}
    while heap:
        t,p=heappop(heap)
        if p in done:continue
        done.add(p);or_at(masks,sect(p),bit(p))
        for d,cost,checks in STEPS:
            target=add(p,d);when=t+cost
            if when>rad*10 or when>=best.get(target,10**9):continue
            if any(not w.inside(sect(n)) or not w.loaded(sect(n)) or w.wall(n) for n in (add(p,v) for v in checks)):continue
            best[target]=when;heappush(heap,(when,target))
    return masks

def geometry():
    import random
    for seed in (413,821):
        w=World((-1,-1,-1),(0,0,0));r=random.Random(seed);root=(-1,0,1)
        for _ in range(340): w.put(tuple(r.randrange(-7,8) for _ in range(3)))
        w.put(root,False);assert weighted_sections(w,root,10)==oracle(w,root,10)
    # A 3-axis contact across sealed faces has no route.
    w=World((0,0,0),(0,0,0));root=(4,4,4);w.walls[(0,0,0)]=ALL ^ bit(root) ^ bit((5,5,5))
    assert sum(m.bit_count() for m in weighted_sections(w,root,4).values())==1
    data=[]
    for radius in (12,24,40):
        w=World((-4,-4,-4),(3,3,3));p0=(0,0,0)
        for kind in ('axis','chamfer'):
            t=perf_counter()
            if kind=='axis':
                # Single ring; no middle/inner scheduling in shape comparisons.
                e=Engine('section',w,{1:p0});r=e.rings[0]
                for _ in range(radius+1):
                    for _ in r.radius(w):pass
                masks=r.seen[1]
            else:masks=weighted_sections(w,p0,radius)
            sec=perf_counter()-t
            dirs=[(1,0,0),(1,1,0),(1,1,1),(2,1,0),(3,2,1)]
            ext=[]
            for d in dirs:
                j=0
                while True:
                    j+=1;p=tuple(i*j for i in d)
                    if not masks.get(sect(p),0)&bit(p):break
                ext.append(round((j-1)*math.sqrt(sum(i*i for i in d)),3))
            data.append({'radius':radius,'method':kind,'voxels':sum(v.bit_count() for v in masks.values()),'seconds':round(sec,6),'sample_ray_lengths':ext})
    return {'units':'block / seconds, headless CPU, one core and layer','directions':dirs,'weighted_oracle_seeds':[413,821],'diagonal_seal':True,'rows':data}
if __name__=='__main__':
    import sys
    o=geometry()
    if len(sys.argv)>1:Path(sys.argv[1]).write_text(json.dumps(o,indent=2)+'\n')
    else:print(json.dumps(o,indent=2))

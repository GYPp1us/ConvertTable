"""Observer only: no world writes, never guesses intent from a one-block hole alone."""
from collections import deque
from dataclasses import dataclass
from wave import add,sect

@dataclass(frozen=True)
class Reading:
    status:str
    cells:tuple=()
    examined:int=0

def inspect(world,p,inner,outside,*,declared=frozenset(),max_cells=9):
    """p is a cross-boundary candidate. inner/outside are proven one-sided witnesses
    (membership alone does not establish an enclosure). Unknown/off never means air."""
    if not world.inside(sect(p)) or not world.loaded(sect(p)):return Reading('UNLOADED')
    if world.wall(p):return Reading('SEALED_HERE')
    known_open=False; unknown=False
    for axis in range(3):
        norm=[0,0,0];norm[axis]=1
        a=add(p,norm); b=add(p,[-v for v in norm])
        if not (world.inside(sect(a)) and world.inside(sect(b)) and world.loaded(sect(a)) and world.loaded(sect(b))):
            unknown=True;continue
        if not ((a in inner and b in outside) or (b in inner and a in outside)):continue
        if world.wall(a) or world.wall(b):continue
        tangent=[]
        for ax in range(3):
            if ax==axis:continue
            for d in (-1,1):
                v=[0,0,0];v[ax]=d;tangent.append(v)
        patch={p};q=deque([p]);bounded=True;uncertain=False
        while q and bounded:
            v=q.popleft()
            for d in tangent:
                n=add(v,d)
                if not world.inside(sect(n)) or not world.loaded(sect(n)):
                    uncertain=True;bounded=False;break
                if n in patch or world.wall(n):continue
                patch.add(n)
                if len(patch)>max_cells:bounded=False;break
                q.append(n)
        if uncertain:unknown=True;continue
        if bounded:
            status='DECLARED_OPEN' if patch & declared else 'LIKELY_BREACH'
            return Reading(status,tuple(sorted(patch)),len(patch))
        known_open=True
    if unknown:return Reading('UNKNOWN')
    return Reading('OPEN_SPACE' if known_open else 'NO_SEPARATING_WITNESS')

def diagnose(world,p,core,exterior,*,declared=frozenset(),budget=4096):
    """Run a bounded virtual-plug counterfactual only after the cheap local filter.
    exterior = known exterior witness, never the mere fact that a chunk isn't loaded.
    Two openings cannot certify each other as the unique cause; report ambiguity."""
    from wave import DIR
    exterior=set(exterior); cost=0
    if not exterior:return Reading('UNKNOWN')
    broad=False; unknown=False
    def flood(start,blocked,goals):
        nonlocal cost
        if start in blocked or world.wall(start):return set(),False,False
        seen={start};q=deque([start]);lost=False
        while q:
            pos=q.popleft();cost+=1
            if cost>budget:return seen,True,False
            if pos in goals:return seen,lost,True
            for d in DIR:
                n=add(pos,d)
                if n in seen or n in blocked:continue
                if not world.inside(sect(n)) or not world.loaded(sect(n)):
                    lost=True;continue
                if world.wall(n): continue
                seen.add(n);q.append(n)
        return seen,lost,False
    for axis in range(3):
        a=add(p,DIR[axis*2]);b=add(p,DIR[axis*2+1])
        shape=inspect(world,p,{a},{b},declared=declared)
        if shape.status=='SEALED_HERE':return shape
        if shape.status in ('UNKNOWN','UNLOADED'):unknown=True;continue
        if shape.status=='OPEN_SPACE':broad=True;continue
        if shape.status not in ('LIKELY_BREACH','DECLARED_OPEN'):continue
        patch=set(shape.cells)
        interior,lost,other=flood(core,patch,exterior)
        if other:return Reading('OTHER_EXIT_OR_BAFFLE',shape.cells,cost)
        if lost or cost>=budget:unknown=True;continue
        if (a in interior)==(b in interior):continue
        _,lost,opens=flood(b if a in interior else a,patch,exterior)
        if opens:return Reading(shape.status,shape.cells,cost)
        if lost:unknown=True
    return Reading('UNKNOWN' if unknown else 'OPEN_SPACE' if broad else 'NO_SEPARATING_WITNESS',examined=cost)

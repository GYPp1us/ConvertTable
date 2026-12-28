"""Reproducible CPython snapshot/throughput experiment. Each row in a fresh OS process."""
import argparse, gc, hashlib, json, math, os, platform, resource, statistics, subprocess, sys, time
from pathlib import Path
from tempfile import TemporaryDirectory
from persistence import ColdIndex,restore,save
from wave import Engine,World,slices,indices

def p(xs,q):
    a=sorted(xs);return round(a[min(len(a)-1,math.ceil(len(a)*q)-1)],4)

def retained(o,seen=None):
    if seen is None:seen=set()
    if id(o) in seen:return 0
    seen.add(id(o));n=sys.getsizeof(o)
    if isinstance(o,dict):return n+sum(retained(k,seen)+retained(v,seen) for k,v in o.items())
    if isinstance(o,(tuple,list,set)):return n+sum(retained(v,seen) for v in o)
    if hasattr(o,'__dict__'):return n+retained(vars(o),seen)
    return n

def scenario(name):
    w=World((-4,-3,-4),(3,2,3)); roots={17:(-2,0,0)};n=93
    if name=='sealed':
        w.box((-16,-13,-16),(15,12,15))
    elif name=='leaking':
        w.box((-16,-13,-16),(15,12,15),[(15,1,0)])
    elif name=='two_cores':
        roots={17:(-7,1,-4),4:(12,-3,8)}
        for z in range(-23,24):
            for y in range(-17,17):
                if not (-1<=z<=1 and y==3): w.put((3,y,z))
        n=87
    elif name=='unloaded':
        w.off={(x,z) for x in (0,1,2,3) for z in range(-4,4)}
    elif name=='large_open':
        w=World((-16,-16,-16),(15,15,15));n=329 # R=164; 3-layer ~11 million claims
    elif name!='open':raise ValueError(name)
    return w,roots,n

def canonical(e):
    h=hashlib.sha256()
    for i,r in enumerate(e.rings):
        for c in sorted(e.roots):
            for k in ('seen','front','wait'):
                h.update(str((i,c,k)).encode())
                for s,m in sorted(r.maskmap(k,c).items()):
                    h.update(repr(s).encode());h.update(m.to_bytes(512,'little'))
    return h.hexdigest()

def worker(name,kind,budget):
    w,roots,n=scenario(name);e=Engine(kind,w,roots)
    gc.collect();t=time.perf_counter();times=slices(e,n,budget);elapsed=time.perf_counter()-t
    total=sum(r.count() for r in e.rings)
    rss=resource.getrusage(resource.RUSAGE_SELF).ru_maxrss # Linux KiB; before serialization/measurement aids
    heap=retained(e);digest=canonical(e)
    with TemporaryDirectory() as temp:
        path=Path(temp)/'checkpoint.sqlite';t=time.perf_counter();save(e,path);save_ms=1000*(time.perf_counter()-t)
        disk=path.stat().st_size;t=time.perf_counter();rest=restore(path);read_ms=1000*(time.perf_counter()-t)
        assert canonical(rest)==digest
        coldms=None
        if kind=='section':
            cold=ColdIndex(path,16);asks=0;t=time.perf_counter()
            for i,r in enumerate(e.rings):
                for c in e.roots:
                    for s,m in r.maskmap('seen',c).items():
                        assert cold.peek(i,c,s)==m;asks+=1
            coldms=(time.perf_counter()-t)*1e6/max(asks,1);cold.close()
    return dict(scene=name,kind=kind,budget_ms=budget,logical_ticks=n,service_calls=len(times),
                ring_claims=[r.count() for r in e.rings],claims=total,claims_sec=round(total/elapsed),
                simulated_p50=p(times,.5),simulated_p95=p(times,.95),simulated_p99=p(times,.99),simulated_max=round(max(times),4),
                seconds=round(elapsed,5),retained_bytes=heap,peak_run_rss_KiB=rss,
                sqlite_bytes=disk,save_ms=round(save_ms,3),full_restore_ms=round(read_ms,3),
                cold_us_per_row=None if coldms is None else round(coldms,3),digest=digest)

if __name__=='__main__':
    ap=argparse.ArgumentParser()
    ap.add_argument('--row',nargs=2);ap.add_argument('--budget',type=float);ap.add_argument('--reps',type=int,default=2)
    ap.add_argument('--out',default='evidence/sim.json');ap.add_argument('--large',action='store_true');opts=ap.parse_args()
    if opts.row: print(json.dumps(worker(*opts.row,opts.budget)));sys.exit()
    cases=[(s,k,None) for s in ('sealed','leaking','open','two_cores','unloaded') for k in ('voxel','section')]
    cases += [('open','section',.75)]
    if opts.large:cases+=[('large_open','section',.75)]
    result={'schema':1,'runtime':sys.version,'system':platform.platform(),'rows':[]}
    dst=Path(opts.out);dst.parent.mkdir(parents=True,exist_ok=True)
    for rep in range(opts.reps):
        for s,k,b in (cases if not rep%2 else reversed(cases)):
            args=[sys.executable,__file__,'--row',s,k]+(['--budget',str(b)] if b else [])
            row=json.loads(subprocess.check_output(args));row['rep']=rep+1;result['rows'].append(row)
            dst.write_text(json.dumps(result,indent=2)+'\n');print(rep+1,s,k,row['claims_sec'],flush=True)
    for name in {r['scene'] for r in result['rows']}:
        assert len({r['digest'] for r in result['rows'] if r['scene']==name})==1,'differential geometry mismatch: '+name

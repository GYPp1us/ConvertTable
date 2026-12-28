"""Cold resume versus full in-memory restore; cross-check an actual continued generation."""
import hashlib,json,sys,time
from pathlib import Path
from tempfile import TemporaryDirectory
from bench import scenario,canonical,retained
from wave import Engine
from paged import PagedRun
from persistence import save,restore
def clock(fn):
    t=time.perf_counter();value=fn();return value,round((time.perf_counter()-t)*1000,3)
def measure():
    rows=[]
    for scene in ['leaking','large_open']:
        w,roots,n=scenario(scene);ref=Engine('section',w,roots);ref.run(n)
        with TemporaryDirectory() as tmp:
            path=Path(tmp)/'snap.db';save(ref,path)
            eager,tfull=clock(lambda:restore(path))
            lazy,topen=clock(lambda:PagedRun(path,64))
            opens=lazy.host.reads
            # Lazy retained size includes live tails and wall copies. Avoid following sqlite engine internals.
            live_heap=retained((lazy.previous,lazy.engine.sleep,lazy.engine.world.walls,
                    [(r.front,r.wait) for r in lazy.engine.rings]))
            _,ta=clock(lambda:eager.run(2));_,tb=clock(lambda:lazy.engine.run(2))
            edits=len(lazy.host.dirty);cold=lazy.host.reads
            writes,twrite=clock(lazy.commit);lazy.close()
            restored=restore(path);assert canonical(eager)==canonical(restored)
            rows.append(dict(scene=scene,logical_start=n,full_open_ms=tfull,paged_open_ms=topen,open_historical_reads=opens,
                full_owned_heap_B=retained(eager),initial_live_heap_B=live_heap,LRU_pages=64,two_ticks_eager_ms=ta,
                two_ticks_paged_ms=tb,db_mask_reads=cold,changed_historical_rows=edits,transaction_upserts=writes,
                transaction_ms=twrite,continued_digest=canonical(restored)))
    return rows
if __name__=='__main__':
    rows=measure()
    if len(sys.argv)>1:Path(sys.argv[1]).write_text(json.dumps(rows,indent=2)+'\n')
    else:print(json.dumps(rows,indent=2))

import copy
from itertools import product
import os
import random
import sqlite3
from tempfile import TemporaryDirectory
import unittest
from aperture import diagnose
from persistence import ColdIndex,encode,decode,restore,save
from wave import *

def signature(e):
    return tuple((i,c,k,tuple(sorted(r.maskmap(k,c).items()))) for i,r in enumerate(e.rings)
                 for c in sorted(e.roots) for k in ('seen','front','wait')) + (
            e.tick,tuple(tuple((c,tuple(sorted(v.items()))) for c,v in sorted(d.items())) for d in e.sleep))

def bounds(): return World((-1,-1,-1),(0,0,0))
def paired(world,roots):
    return [Engine(k,copy.deepcopy(world),roots) for k in ('voxel','section')]

class Tests(unittest.TestCase):
    def test_coalesced_tracking_fairness_and_retries(self):
        from sync import Outbox
        q=Outbox(wait=4,bytes_per_tick=160,max_chunks=2)
        for j in range(30):q.note((0,0),10,j,45)
        q.note((1,0),10,1,40);q.note((2,0),9,1,100)
        tracked=lambda s:2 if s!=(2,0) else 0;loaded=lambda s:True
        self.assertEqual(q.take(13,tracked,loaded)[0],[])
        first,charge=q.take(14,tracked,loaded);self.assertEqual(first,[((0,0),29)]);self.assertEqual(charge,90)
        q.note((0,0),14,30,45);q.ack(first);self.assertIn((0,0),q.items)
        retry,_=q.take(15,tracked,loaded);self.assertEqual(retry,[((1,0),1)]);q.ack(retry)
        follow,charge=q.take(16,tracked,loaded);self.assertEqual(follow,[((0,0),30)]);q.ack(follow)
        self.assertFalse(q.items)
        q.note((4,5),10,2,380)
        self.assertEqual(q.take(20,tracked,loaded)[1],760)
        self.assertEqual(q.take(20,tracked,lambda _:False)[0],[])

    def test_mask_faces_one_voxel_including_negative(self):
        for p in product((-17,-16,-1,0,15,16,31),repeat=3):
            observed={xyz(s,i) for s,m in neighbors(sect(p),bit(p)) for i in indices(m)}
            self.assertEqual({add(p,d) for d in DIR},observed)

    def test_edit_permissions_are_not_traversal(self):
        from effects import propose
        e=Engine('section',bounds(),{1:(0,0,0)})
        e.run(31);p=(0,0,0)
        self.assertEqual(propose(e,0,p,player_placed=True),('final-biome-id',1))
        for i in (1,2):
            self.assertIsNone(propose(e,i,p,player_placed=True))
            self.assertIsNone(propose(e,i,p,protected=True))
            self.assertIsNone(propose(e,i,p,natural=False))
        self.assertEqual(propose(e,1,p,corresponding=False),('black-ash',1))
        self.assertEqual(propose(e,2,p),('terrain-proposal',1))
        e.edit(p,True);self.assertIsNone(propose(e,0,p))
    def test_rates_and_axis(self):
        e=Engine('section',World((-5,-4,-4),(4,3,3)),{1:(0,0,0)})
        e.run(81)
        for r,x in enumerate((40,35,12)):
            self.assertEqual(e.members(r,(x,0,0)),1); self.assertIsNone(e.members(r,(x+1,0,0)))
        e.run(10)
        for r,x in enumerate((45,40,14)):self.assertEqual(e.members(r,(x,0,0)),1)
        # 6-connectivity is a geodesic L1 metric; the implementation does *not* promise a Euclidean sphere.
        self.assertIsNone(e.members(0,(27,27,0)))

    def test_seal_then_reopen(self):
        w=bounds();p=(4,0,0);w.box((-4,-4,-4),(4,4,4))
        pair=paired(w,{1:(0,0,0)})
        for e in pair:
            e.run(100)
            self.assertEqual([r.count() for r in e.rings],[343]*3)
            e.edit(p,False);e.run(35)
            for i in range(3): self.assertEqual(e.members(i,(5,0,0)),1)
        self.assertEqual(signature(pair[0]),signature(pair[1]))

    def test_unload_resume_offline_hole_and_reseal(self):
        w=bounds();w.box((-6,-4,-4),(0,4,4),[(-0,1,1)])
        # Ingress from x=-1 across a chunk plane at 0; build a seal there while chunk sleeps.
        for k in ('voxel','section'):
            e=Engine(k,copy.deepcopy(w),{1:(-2,1,1)});e.unload((0,0));e.run(18)
            self.assertTrue(bool(e.rings[0].maskmap('wait',1)))
            self.assertIsNone(e.members(0,(1,1,1)))
            e.edit((0,1,1),True); e.load((0,0));e.run(35)
            self.assertIsNone(e.members(0,(1,1,1)))

    def test_offline_source_blocks_stale_parked_claim(self):
        for k in ('voxel','section'):
            w=World((-1,0,0),(0,0,0)); w.walls={(-1,0,0): ALL ^ bit((-1,3,3)),(0,0,0):ALL ^ bit((0,3,3))}
            e=Engine(k,w,{1:(-1,3,3)});e.unload((0,0));e.run(5)
            e.edit((-1,3,3),True);e.load((0,0));e.run(10)
            self.assertIsNone(e.members(0,(0,3,3)))

    def test_multi_core_same_tick_order(self):
        w=bounds();roots={18:(3,0,0),2:(-3,0,0)}; engines=paired(w,roots)
        for e in engines:
            e.run(31);self.assertEqual(e.members(0,(0,0,0)),2)
            self.assertEqual(e.members(0,(1,0,0)),18);self.assertEqual(e.members(0,(-1,0,0)),2)
        inv=Engine('section',copy.deepcopy(w),dict(reversed(list(roots.items()))));inv.run(31)
        self.assertEqual(signature(engines[0]),signature(inv));self.assertEqual(signature(engines[1]),signature(inv))

    def test_no_diagonal_tunnelling(self):
        w=World((0,0,0),(0,0,0));w.walls[(0,0,0)]=ALL ^ bit((4,4,4)) ^ bit((5,4,5))
        for e in paired(w,{2:(4,4,4)}):
            e.run(38);self.assertEqual([r.count() for r in e.rings],[1,1,1])

    def test_unbounded_sky_pauses_and_resumes_without_forcing_columns(self):
        w=World((-100,-100,-100),(100,100,100),soft=((0,0,0),(0,0,0)))
        for k in ('voxel','section'):
            e=Engine(k,copy.deepcopy(w),{1:(7,7,7)});e.run(65)
            self.assertEqual(e.rings[0].count(),4096)
            self.assertGreater(sum(m.bit_count() for m in e.rings[0].maskmap('wait',1).values()),0)
            with TemporaryDirectory() as d:
                save(e,d+'/s.db');e=restore(d+'/s.db')
                self.assertFalse(e.world.loaded((1,0,0)))
            e.widen((0,0,0),(1,0,0));e.run(8)
            self.assertEqual(e.members(0,(17,7,7)),1)
            self.assertIsNone(e.members(0,(-1,7,7)))

    def test_page_codec_negative_controls(self):
        rng=random.Random(184347)
        for n in (0,1,2,7,41,256,1024,4095,4096):
            bits=sum(1<<i for i in rng.sample(range(4096),n))
            self.assertEqual(decode(encode(bits)),bits)
        for bad in (b'X',b'F!',b'Bxxx',b'Sx',b'S\x00\x10',b'S\x00\x01\x00\x01'):
            with self.assertRaises(ValueError):decode(bad)

    def test_checkpoint_restart_unloaded_and_crash(self):
        w=bounds()
        for k in ('voxel','section'):
            with TemporaryDirectory() as d:
                e=Engine(k,copy.deepcopy(w),{4:(-1,-1,0),9:(4,-1,1)});e.run(12)
                e.unload((0,0));e.run(15);p=d+'/w.sqlite';save(e,p)
                snap=signature(e);again=restore(p);self.assertEqual(signature(again),snap)
                e.run(2)
                with self.assertRaises(InterruptedError):save(e,p,interrupt=True)
                self.assertEqual(signature(restore(p)),snap)
                a=restore(p); a.load((0,0));again.load((0,0))
                a.run(40);again.run(40);self.assertEqual(signature(a),signature(again))
                if k=='section':
                    cold=ColdIndex(p,2)
                    for s in product(range(-1,1),repeat=3):
                        self.assertEqual(cold.peek(0,4,s),dict(snap[0][3]).get(s,0));self.assertLessEqual(len(cold.cache),2)
                    cold.close()
                    with sqlite3.connect(p) as db: db.execute("update masks set crc=crc+1 where k='seen'")
                    with self.assertRaises(ValueError):restore(p)

    def test_process_dies_before_commit_keeps_previous_generation(self):
        import subprocess,sys
        with TemporaryDirectory() as d:
            path=d+'/s.db';e=Engine('section',bounds(),{1:(0,0,0)});e.run(9);save(e,path)
            result=subprocess.run([sys.executable,'-c',
                "import sqlite3,os,sys; d=sqlite3.connect(sys.argv[1]); d.execute('begin immediate'); "
                "d.execute('delete from masks'); d.execute('delete from meta'); os._exit(73)",path])
            self.assertEqual(result.returncode,73);self.assertEqual(signature(restore(path)),signature(e))

    def test_live_paged_resume_crash_and_extend(self):
        from paged import PagedRun
        w=bounds();ref=Engine('section',w,{1:(-3,0,0),3:(5,0,2)})
        w.box((-7,-5,-6),(6,5,6),[(6,1,2)])
        ref.run(23);ref.unload((0,0));ref.run(4)
        with TemporaryDirectory() as tmp:
            path=tmp+'/q.sqlite';save(ref,path)
            run=PagedRun(path,2)
            self.assertEqual(run.host.reads,0)
            for n in (2,8):
                ref.run(n);run.engine.run(n);writes=run.commit();self.assertLessEqual(len(run.host.cache),2)
                self.assertEqual(signature(ref),signature(restore(path)))
            run.engine.load((0,0));ref.load((0,0));run.engine.run(9);ref.run(9)
            with self.assertRaises(InterruptedError):run.commit(interrupt=True)
            self.assertLess(restore(path).tick,ref.tick)
            run.commit();run.close()
            again=PagedRun(path,3);again.engine.run(4);ref.run(4);again.commit();again.close()
            self.assertEqual(signature(restore(path)),signature(ref))

    def test_holdout_random_topology_and_budget(self):
        for seed in (391,727,14389):
            rng=random.Random(seed);w=bounds()
            for _ in range(400):w.put(tuple(rng.randint(-6,6) for _ in range(3)))
            w.put((-4,0,-2),False);w.put((4,0,2),False)
            a,b=paired(w,{14:(4,0,2),2:(-4,0,-2)});a.run(35);slices(b,35,.15)
            self.assertEqual(signature(a),signature(b))

    def test_oguna_classifies_uncertain_not_red(self):
        p=(4,0,0); inside=(0,0,0);outside={(5,0,0)}
        w=bounds();w.box((-4,-4,-4),(4,4,4),[p])
        self.assertEqual(diagnose(w,p,inside,outside).status,'LIKELY_BREACH')
        self.assertEqual(diagnose(w,p,inside,outside,declared={p}).status,'DECLARED_OPEN')
        self.assertEqual(diagnose(w,p,inside,outside,budget=25).status,'UNKNOWN')
        w.put((4,0,1),False);self.assertEqual(len(diagnose(w,p,inside,outside).cells),2)
        w.put((4,2,2),False);self.assertEqual(diagnose(w,p,inside,outside).status,'OTHER_EXIT_OR_BAFFLE')
        w.off.add((0,0));self.assertIn(diagnose(w,p,inside,outside).status,('UNKNOWN','UNLOADED'))
        self.assertEqual(diagnose(bounds(),p,inside,outside).status,'OPEN_SPACE')

if __name__=='__main__':unittest.main(verbosity=2)

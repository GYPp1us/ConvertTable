"""Self-contained user entry. Cached historical evidence is never substituted for a live run."""
import argparse,csv,hashlib,json,os,subprocess,sys,tempfile
from pathlib import Path
from xml.etree import ElementTree as ET
from bench import worker
from summarize import emit
from diagram import diagram
from wave import Engine,World
from weighted import oracle,weighted_sections
from paged import PagedRun

HERE=Path(__file__).resolve().parent

def archived():
    evidence=HERE/'evidence'
    for k in ('rep1','rep2'):
        folder=evidence/k
        tree=ET.parse(folder/'gametest.xml')
        names=[x.get('name') for x in tree.iter('testcase')]
        assert 'minecraft:always_pass' in names and any(x.startswith('frost_mycelium_probe:') for x in names)
        assert all(not list(tree.iter(tag)) for tag in ('failure','error','skipped'))
        receipt=(folder/'myc-receipt.txt').read_text()
        assert all(v in receipt for v in ('runtime=26.4.1','loader=0.20.1','fabric-api=0.170.0+26.4.1',
                                         'adjacentFenceUnchanged=true','roundtripChecked=4096','singleHoleAcrossChunk=true','resealed=true'))
        sync=list(csv.DictReader((folder/'myc-ticks.csv').open()))
        fronts=list(csv.DictReader((folder/'myc-frontier-ticks.csv').open()))
        assert len(sync)==302 and len(fronts)==481
        advances=[[int(r['growth']) for r in fronts if int(r['engine'])==k] for k in range(3)]
        assert len(advances[0])==160 and advances[0]==advances[1]==advances[2] and sum(advances[0])>100000
        assert sum(int(r['simulated_watcher_packets']) for r in sync if r['phase']=='1')>sum(int(r['simulated_watcher_packets']) for r in sync if r['phase']=='2')
    data=json.loads((evidence/'sim.json').read_text())['rows']
    assert len(data)==24
    for s in {r['scene'] for r in data}:
        assert len({r['digest'] for r in data if r['scene']==s})==1
    for r in json.loads((evidence/'paging.json').read_text()):
        assert r['open_historical_reads']==0 and r['LRU_pages']<=64 and r['changed_historical_rows']>0
    assert (evidence/'wave.svg').read_text()==diagram()
    assert (HERE/'RESULTS.md').read_text()==emit()

def main():
    p=argparse.ArgumentParser();p.add_argument('--live',action='store_true');p.add_argument('--bench',action='store_true')
    p.add_argument('--out',type=Path);p.add_argument('--cache',type=Path);a=p.parse_args()
    subprocess.run([sys.executable,'-m','unittest','-v','test_wave'],cwd=HERE,check=True)
    # Independent paths regenerated, with the snapshot restored and signature compared by worker().
    arow=worker('sealed','voxel',None);brow=worker('sealed','section',.75)
    assert arow['digest']==brow['digest']
    w=World((-1,-1,-1),(0,0,0));w.box((-5,-4,-5),(5,4,5),[(5,1,0)])
    assert weighted_sections(w,(1,1,1),9)==oracle(w,(1,1,1),9)
    archived()
    print('PASS: live CPU differential, restart/negative tests, held-out weighted map; archived Java evidence verified.',flush=True)
    if not (a.live or a.bench):return
    out=a.out.resolve() if a.out else Path(tempfile.mkdtemp(prefix='frost-myc-evidence-'))
    if out==HERE or HERE in out.parents:
        raise SystemExit('Use an output directory outside committed evidence.')
    out.mkdir(parents=True,exist_ok=True)
    if any(out.iterdir()):raise SystemExit('Choose an empty --out directory.')
    if a.bench:
        subprocess.run([sys.executable,'bench.py','--reps','2','--large','--out',out/'sim.json'],cwd=HERE,check=True)
        subprocess.run([sys.executable,'cache_probe.py',out/'paging.json'],cwd=HERE,check=True)
        subprocess.run([sys.executable,'weighted.py',out/'weighted.json'],cwd=HERE,check=True)
    if a.live:
        args=[sys.executable,str(HERE/'probe/run.py'),'--out',str(out/'live')]
        if a.cache:args+=['--cache',str(a.cache.resolve())]
        subprocess.run(args,cwd=HERE,check=True)
    print('New evidence:',out)
if __name__=='__main__':main()

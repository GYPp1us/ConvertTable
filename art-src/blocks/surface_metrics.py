"""Area-weighted emissive coverage on the exterior, not on a contact sheet of tiles."""
import argparse,json
from pathlib import Path
import numpy as np
from PIL import Image
ROOT=Path(__file__).resolve().parents[2]
def measure(root):
    a=root/'src/main/resources/assets/convert_table';m=a/'models/block/frost';tm=a/'textures/block/frost'
    channels={p.stem[:-2]:np.asarray(Image.open(p).getchannel('A')) for p in tm.glob('*_s.png')}
    rows={}
    for folder in sorted(p for p in m.iterdir() if p.is_dir() and p.name!='parts'):
        rows[folder.name]={}
        for path in sorted(folder.glob('*.json')):
            model=json.loads(path.read_text());cells=lit=weighted=0
            for e in model['elements']:
                for f in e['faces'].values():
                    al=channels[model['textures'][f['texture'][1:]].split('/')[-1]];u,v,U,V=f['uv']
                    cols=round(abs(U-u)*2);nrows=round(abs(V-v)*2)
                    if not cols or not nrows:continue
                    xs=np.clip((u+(np.arange(cols)+.5)*(U-u)/cols).astype(int),0,15)
                    ys=np.clip((v+(np.arange(nrows)+.5)*(V-v)/nrows).astype(int),0,15)
                    alpha=al[ys[:,None],xs[None,:]]
                    cells+=alpha.size;lit+=int(np.count_nonzero(alpha));weighted+=int(alpha.sum())
            rows[folder.name][path.stem]={'exterior_px2':cells/4,'emitting_area_percent':round(lit/cells*100,2),
                                          'area_mean_emission_0_254':round(weighted/cells,2)}
    return rows
if __name__=='__main__':
    pa=argparse.ArgumentParser();pa.add_argument('--output',type=Path);args=pa.parse_args();r=measure(ROOT)
    values=[(x['emitting_area_percent'],fam,k) for fam,v in r.items() for k,x in v.items()];print(max(values))
    if args.output:args.output.write_text(json.dumps(r,indent=2)+'\n')

#!/usr/bin/env python3
"""Independently compare the retained sprite source indices against the 21 original git objects."""
from pathlib import Path
from PIL import Image
import argparse,subprocess,io,hashlib,json
from build import rgb,pixels
H=Path(__file__).resolve().parent
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--repo',type=Path,default=H.parents[1]);p.add_argument('--receipt',type=Path);a=p.parse_args()
ref=json.loads((H/'legacy-particles.json').read_text());rev=ref['commit'];blobs={}
assert subprocess.check_output(['git','-C',str(a.repo),'rev-parse',rev+'^{commit}'],text=True).strip()==rev
for k,frames in ref['groups'].items():
    for i,f in enumerate(frames):
        path=f'src/main/resources/assets/convert_table/textures/particle/{k}_{i}.png'
        blob=subprocess.check_output(['git','-C',str(a.repo),'show',rev+':'+path]);sha=hashlib.sha256(blob).hexdigest();assert sha==f['source_sha256']
        im=Image.open(io.BytesIO(blob)).convert('RGBA')
        old=[(0,0,0,0) if ch=='.' else rgb(f['colors'][int(ch)])+(255,) for row in f['rows'] for ch in row]
        assert im.size==(8,8) and all((pa==pb or pa[3]==pb[3]==0) for pa,pb in zip(pixels(im),old))
        blobs[f'{k}_{i}.png']=sha
e={'source_commit':rev,'source_blob_sha256':blobs,'complete_rgba_grids_matched':len(blobs)}
print(f"Verified {len(blobs)} historic PNG hashes and their decoded RGBA grids.")
if a.receipt:a.receipt.write_text(json.dumps(e,indent=2)+'\n')

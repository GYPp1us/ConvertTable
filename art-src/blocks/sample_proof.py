"""Rebuild the two offscreen-only sample displays from the editable source.

The normal build never includes these models. At runtime the block entity
should display the actual selected item (or nothing), not use these fixtures.
"""
from pathlib import Path
import argparse,hashlib,json,tempfile
from build import native,dump,ROOT
from forms import venatus

def prove(out,check_only=False):
    actual=ROOT/'src/main/resources/assets/convert_table/models/block/frost/venatus_vidima'
    rows={}
    with tempfile.TemporaryDirectory() as tmp:
        for state in ('paused','working'):
            p=Path(tmp)/(state+'.json');dump(p,native(venatus(state,True).boxes))
            q=out/p.name;normal=json.loads((actual/p.name).read_text())
            assert 'cinder_ice' not in normal['textures'],'frozen fixture leaked into live sample window'
            assert 'cinder_ice' in json.loads(p.read_text())['textures']
            if check_only:assert q.read_bytes()==p.read_bytes()
            else:q.parent.mkdir(parents=True,exist_ok=True);q.write_bytes(p.read_bytes())
            rows[state]={'render_model_sha256':hashlib.sha256(p.read_bytes()).hexdigest(),'production_sample_window_remains_generic':True}
    return rows
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--out',type=Path,required=True);p.add_argument('--check-only',action='store_true');a=p.parse_args();print(json.dumps(prove(a.out,a.check_only),indent=2))

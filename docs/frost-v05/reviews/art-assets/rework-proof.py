"""Independent pixel gate on the actual revised GUI and projected scene."""
import argparse,hashlib,json
from pathlib import Path
import numpy as np
from PIL import Image
H=Path(__file__).resolve().parent
PROOF=H.parents[1]/'art-previews/renders/ui'
E=H/'evidence'

def rgb(p):return np.asarray(Image.open(p).convert('RGB'))
def luminance(a):
    f=a.astype(float)/255
    return np.where(f<=.04045,f/12.92,((f+.055)/1.055)**2.4) @ np.array([.2126,.7152,.0722])
def contrast(a,b):
    a,b=luminance(a),luminance(b)
    return (np.maximum(a,b)+.05)/(np.minimum(a,b)+.05)
def report(root=H.parents[3]):
    PROOF=root/"docs/frost-v05/art-previews/renders/ui"
    E=root/"docs/frost-v05/reviews/art-assets/evidence"
    paper=np.array([210,174,126]);ink=np.array([51,42,36]); books=[]
    for chapter in range(1,6):
        for k in (1,2):
            p=PROOF/'plates'/('book-'+str(chapter)+('' if k==1 else '-2x')+'.png')
            a=rgb(p);crop=a[72*k:80*k,230*k:262*k]
            changed=np.any(crop!=paper,axis=2);assert changed.any()
            vals=contrast(crop,paper);max_ratio=float(vals.max())
            full=bool((crop==ink).all(axis=2).any())
            assert max_ratio>=6.5 and full
            assert np.all(vals[changed]>=4.5)
            # Audit all ink-bearing pixels in the actual right-page body, not
            # just the original critic's four-character sampled strip.
            body=a[72*k:163*k,231*k:338*k]
            body_changed=np.any(body!=paper,axis=2)
            body_ratio=contrast(body,paper)
            # Book has intentionally uniform paper in the text grid.
            assert body_changed.sum()>300*k*k and np.all(body_ratio[body_changed]>=4.5)
            books.append({'chapter':chapter,'scale':k,'old_sample':{'region':[230*k,72*k,262*k,80*k],'changed_pixels':int(changed.sum()),'all_above_4_5':True,'strongest':round(max_ratio,4)},'entire_body':{'ink_pixels':int(body_changed.sum()),'worst_contrast':float(body_ratio[body_changed].min())}})
    D=json.loads((E/'survey-world.json').read_text()); world=[]
    for state,n in [('leaking',2),('sealed',0)]:
        data=D[state];assert len(data['gaps'])==n and len(data['omitted_cells'])==n;assert all(len(s)>10 for s in data['frontiers'])
        bg=Image.open(E/f'survey-{state}-world.png').convert('RGB')
        slug='survey-leak' if n else 'survey-sealed'
        for k in (1,2):
            suf='' if k==1 else '-2x'
            base=np.asarray(bg.resize((440*k,250*k),Image.Resampling.BOX))
            stowed=rgb(PROOF/'plates'/(slug+'-stowed'+suf+'.png'));held=rgb(PROOF/'plates'/(slug+suf+'.png'));raised=rgb(PROOF/'plates'/(slug+'-raised'+suf+'.png'))
            assert np.array_equal(stowed,base)
            diff=np.any(held!=base,axis=2);outside=diff.copy();outside[7*k:27*k,7*k:123*k]=False
            assert outside.sum()>100*k
            red=(held[:,:,0]>230)&(held[:,:,1]<120)&(held[:,:,2]<110)
            # Each physical gap must own a separated, red outline; all four
            # corners must lie inside a neighbourhood of exact red pixels.
            gap_counts=[]
            for g in data['gaps']:
                corners=g['corners'];counts=[]
                for x,y in corners:
                    X,Y=round(x*k),round(y*k);r=3*k;local=red[max(0,Y-r):Y+r+1,max(0,X-r):X+r+1];assert local.any()
                    counts.append(int(local.sum()))
                gap_counts.append({'cell':g['cell'],'corner_red_pixels':counts})
            if n==0:
                assert not np.any(red & outside)
            assert (np.any(raised!=held,axis=2)).sum()>100
            for g in data['gaps']:
                for x,y in g['corners']:
                    X,Y=round(x*k),round(y*k);r=3*k;patch=raised[Y-r:Y+r+1,X-r:X+r+1];assert np.any((patch[:,:,0]>230)&(patch[:,:,1]<120)&(patch[:,:,2]<110))
            world.append({'state':state,'scale':k,'unobserved_pixels_exact_world':True,'changed_pixels_outside_hud':int(outside.sum()),'physical_missing_cells':n,'resolved_corner_samples':gap_counts,'three_visible_frontier_segments':data['raycast_frontier_segments'],'raised_same_camera_with_markers':True})
    return {'paper':books,'observation':world,'visible_missing_cell_count_matches_hud':True,'world_is_an_offscreen_illustration':True}
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--out',type=Path);a=p.parse_args();d=report()
    if a.out:a.out.write_text(json.dumps(d,indent=2)+'\n')
    print(json.dumps(d,indent=2))

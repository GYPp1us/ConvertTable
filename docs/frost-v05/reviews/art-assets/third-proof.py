"""Third independent hard-gate: exact painted glyphs, the actual expanded optics,
authoritative guide coverage, and the observed material illustrations.
"""
from pathlib import Path
import argparse,json,hashlib
from collections import defaultdict
from PIL import Image,ImageColor
import numpy as np

H=Path(__file__).resolve().parent
def image(p):return np.asarray(Image.open(p).convert('RGB'))
def ratio(a,b):
 def lum(v):
    v=np.asarray(v,float)/255
    return np.sum(np.where(v<=.04045,v/12.92,((v+.055)/1.055)**2.4)*np.array([.2126,.7152,.0722]),axis=-1)
 u,v=lum(a),lum(b);return (np.maximum(u,v)+.05)/(np.minimum(u,v)+.05)

def report(root=H.parents[3]):
    D=root/'docs/frost-v05/reviews/art-assets/evidence';UI=root/'docs/frost-v05/art-previews/renders/ui';A=root/'src/main/resources/assets/convert_table'
    layout=json.loads((UI/'ui_layout_coords.json').read_text())['screens'];data=json.loads((UI/'typesetting.json').read_text())
    catalog=json.loads((root/'art-src/ui/guide-catalog.json').read_text());fonts={}
    for size in (10,12):
        j=json.loads((A/f'font/snowline_{size}.json').read_text());m=j['providers'][1];atlas=np.asarray(Image.open(A/'textures'/(m['file'].split(':')[1])).convert('RGBA'))[:,:,3]
        glyphs={}
        for y,row in enumerate(m['chars']):
            for x,c in enumerate(row):
                if c=='\0':continue
                mask=atlas[y*size:(y+1)*size,x*size:(x+1)*size]>0
                right=np.where(mask)[1].max()+1
                glyphs[c]=(mask[:,:right],right+1)
        fonts[size]=glyphs
    def mask_of(txt,size):
        total=0;arr=[]
        for char in txt:
            if char in (' ','　'):
                a=size//2 if char==' ' else size;arr.append((None,a));total+=a;continue
            g,adv=fonts[size][char];arr.append((g,adv));total+=adv
        out=np.zeros((size,total),bool);x=0
        for g,w in arr:
            if g is not None:out[:,x:x+g.shape[1]]=g
            x+=w
        return out
    mapping={(a,b):(slug,c) for a,b,slug,c in data['captures']}
    for row in data['catalog_captures']:mapping[('arcanum_valama','catalog:'+row['pool'])]=('book-catalog-'+row['pool'],'day')
    cache={};seen=set();cells=0;all_ink=0;book_body=[];guide_seen=defaultdict(list);catalog_keys=set()
    for row in data['measurements']:
        k=(row['screen'],row['state'],row['region'],tuple(row['lines']),row['x'],row['y'])
        if k in seen:continue
        seen.add(k);size=row['font_height'];color=np.array(ImageColor.getrgb(row['rgb']))
        region=row['region'];slug,_=mapping[k[:2]];ww,hh=layout[k[0]]['size']
        ox,oy=(7,7) if k[0]=='intuitus_oguna_hud' else ((440-ww)//2,(250-hh)//2)
        for scale in (1,2):
            key=(slug,scale)
            if key not in cache:cache[key]=image(UI/'plates'/(slug+('' if scale==1 else '-2x')+'.png'))
            frame=cache[key]
            for q,line in enumerate(row['lines']):
                if not line:continue
                mask=mask_of(line,size)
                if not mask.any():continue
                mask=np.repeat(np.repeat(mask,scale,axis=0),scale,axis=1)
                X=(ox+row['x'])*scale;Y=(oy+row['y']+q*row['line_height'])*scale
                crop=frame[Y:Y+mask.shape[0],X:X+mask.shape[1]]
                assert crop.shape[:2]==mask.shape and (crop[mask]==color).all(),(slug,region,line,scale,int(np.sum(np.any(crop[mask]!=color,axis=1))))
                cells+=1;all_ink+=int(mask.sum())
                if region=='body' and k[0]=='arcanum_valama' and not k[1].startswith('catalog:'):
                    book_body.append({'state':k[1],'scale':scale,'line':q,'min_paper_contrast':float(np.min(ratio(crop[mask],(210,174,126))))})
        if region in ('catalog_key','catalog_biome'):
            guide_seen[k[1],region].extend(row['lines'])
        if region in ('actual_seal_example','stone_verb'):catalog_keys.update(row['lines'])
    for pool in catalog['pools']:
        key='catalog:'+pool['pool']
        assert guide_seen[key,'catalog_key']==[r['key_label'] for r in pool['members']]
        assert guide_seen[key,'catalog_biome']==[r['target'] for r in pool['members']]
    assert {x['label'] for x in catalog['seal_examples']}<=catalog_keys
    for e in catalog['seal_examples']:assert (e['id'] in catalog['seal_ids'])==e['seals']
    assert {x['verb'] for x in catalog['stones']}<=catalog_keys
    assert {(r['state'],r['scale']) for r in book_body}=={(str(i),k) for i in range(5) for k in (1,2)} and min(r['min_paper_contrast'] for r in book_body)>=6.7
    facts=json.loads((D/'survey-world.json').read_text());observed=[]
    for state,n in [('leaking',2),('sealed',0)]:
        v=facts[state];h=v['views']['held'];r=v['views']['raised']
        assert h['camera_location']==r['camera_location'] and h['camera_rotation']==r['camera_rotation']
        assert h['lens']==31 and r['lens']==18 and len(v['new_landmarks'])>=2
        assert v['seal_material'] in catalog['seal_ids']
        assert len(h['gaps'])==len(r['gaps'])==n
        assert [x['world_corners'] for x in h['gaps']]==[x['world_corners'] for x in r['gaps']]
        assert all(len(s)>5 for s in h['frontiers']) and all(len(s)>5 for s in r['frontiers'])
        b=Image.open(D/f'survey-{state}-world.png').convert('RGB');wide=Image.open(D/f'survey-{state}-raised-world.png').convert('RGB')
        name='survey-leak' if n else 'survey-sealed'
        for k in (1,2):
            suf='' if k==1 else '-2x';a=np.asarray(b.resize((440*k,250*k),Image.Resampling.BOX));b1=np.asarray(wide.resize((440*k,250*k),Image.Resampling.BOX))
            stowed=image(UI/'plates'/(name+'-stowed'+suf+'.png'));held=image(UI/'plates'/(name+suf+'.png'));raised=image(UI/'plates'/(name+'-raised'+suf+'.png'))
            assert np.array_equal(a,stowed)
            central=(slice(86*k,197*k),slice(96*k,351*k))
            changed=np.any(held[central]!=raised[central],axis=2);physical=np.any(a[central]!=b1[central],axis=2)
            assert changed.mean()>.85 and physical.mean()>.85
            red_counts=[]
            for frame,view in ((held,h),(raised,r)):
                red=(frame[:,:,0]>230)&(frame[:,:,1]<120)&(frame[:,:,2]<110)
                for gap in view['gaps']:
                    counts=[]
                    for x,y in gap['corners']:
                        X,Y=round(x*k),round(y*k);rr=3*k
                        m=red[Y-rr:Y+rr+1,X-rr:X+rr+1];assert m.any();counts.append(int(m.sum()))
                    red_counts.append(counts)
            outside=np.any(held!=a,axis=2);outside[7*k:27*k,7*k:123*k]=False
            assert int(outside.sum())>100
            observed.append({'state':state,'scale':k,'new_landmarks':v['new_landmarks'],'same_world_gap_ids':v['omitted_cells'],'physical_fov_central_changes':int(physical.sum()),'visual_fov_central_changes':int(changed.sum()),'central_pixels':int(changed.size),'gap_corner_color_counts':red_counts,'stowed_exact_base':True})
    return {'font_actual_drawn_lines_matching_atlas_at_both_sizes':cells,'actual_ink_pixels_exact':all_ink,'font_cells':{size:len(v) for size,v in fonts.items()},'all_layout_measurements':len(seen),'book_dark_ink_min':min(r['min_paper_contrast'] for r in book_body),'guide_actual_pairs':catalog['members'],'guide_actual_pools':len(catalog['pools']),'seal_whitelist_size':len(catalog['seal_ids']),'seal_examples_verified':len(catalog['seal_examples']),'stone_examples_verified':len(catalog['stones']),'observation':observed}
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--out',type=Path);a=p.parse_args();d=report()
    if a.out:a.out.write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n')
    print(json.dumps(d,ensure_ascii=False,indent=2))

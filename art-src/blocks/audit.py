"""Validate the shipped files, independently of the generator. Exit nonzero on failure."""
import argparse,base64,hashlib,itertools,json,math,tempfile
from collections import Counter
from pathlib import Path
from PIL import Image
import numpy as np

ROOT=Path(__file__).resolve().parents[2]; AS=ROOT/'src/main/resources/assets/convert_table'
IDS={"limen_buvega":(16,14,16),"origo_bjorda":(16,16,16),"litura_andasa":(16,16,16),
     "lux_liosa":(14,3,14),"recessus_flota":(14,3,14),"vallum_herma":(14,16,14),
     "venatus_vidima":(14,20,14),"arcanum_valama":(12,2,14)}
PROPS={"limen_buvega":{"ready":"false true"},"origo_bjorda":{"phase":"idle expanding stable withering","climate":"cold temperate hot"},
       "litura_andasa":{},"lux_liosa":{"active":"false true"},"recessus_flota":{"phase":"off slow frozen"},"vallum_herma":{"active":"false true"},
       "venatus_vidima":{"phase":"idle working paused","facing":"north east south west"},"arcanum_valama":{"facing":"north east south west"}}
FACES=("west","east","down","up","north","south")
DIRECTIONS={f:(i//2,1 if i%2 else -1) for i,f in enumerate(FACES)}
def require(pred,message):
    if not pred:raise ValueError(message)
def img(p):
    with Image.open(p) as im:
        require(im.size==(16,16),f"size: {p.name} = {im.size}");return im.copy()
def texture(base):
    diffuse,norm,spec=[img(base.with_name(base.stem+s+".png")) for s in ("","_n","_s")]
    require(diffuse.mode=="RGB" and norm.mode==spec.mode=="RGBA",f"channels: {base}")
    n,s=np.array(norm),np.array(spec);m=s[:,:,:];A=m[:,:,3];glow=np.count_nonzero(A)
    require(not np.any(A==255),f"255 spec alpha: {base.name}")
    require(A.max()<=140,f"emission exceeds cap: {base.name}")
    require(np.all(n[:,:,2]>0) and np.all(n[:,:,3]>0),f"AO or height uninitialized: {base.name}")
    xy=n[:,:,:2]/127.5-1;require(np.max(np.sum(xy*xy,axis=2))<=1.,f"impossible tangent normal: {base.name}")
    height=n[:,:,3].astype(float)
    for axis,c in ((1,0),(0,1)):
        slope=np.roll(height,1,axis=axis)-np.roll(height,-1,axis=axis)
        nz=np.abs(slope)>2
        require(np.all(np.sign(xy[:,:,c][nz])==np.sign(slope[nz])),f"LabPBR DirectX normal sign: {base.name}")
    if base.stem in ("silver","bronze","verdigris"):
        require(np.all(s[:,:,1]==(237 if base.stem=="silver" else 234)),f"undefined or wrong conductor ID: {base.name}")
    if base.stem in ("chalk","shale","silver","verdigris","bronze","vellum","star_chart","sun_off"):
        require(glow==0,f"unlit material emits: {base.name}")
    if base.stem.startswith("lith_"):
        require(0<glow<=10 and np.all((A[A>0]>=25)&(A[A>0]<=45)),f"ash crack extent/intensity: {base}")
        require(np.all(m[:,:,0]>=25)&np.all(m[:,:,0]<=40)&np.all(m[:,:,1]==4),f"ash roughness/F0: {base}")
    return int(A.max()),int(glow)
def uvcheck(lo,hi,f,uv,label):
    ax,_=DIRECTIONS[f]
    xy=[(hi[2]-lo[2],hi[1]-lo[1]),(hi[0]-lo[0],hi[2]-lo[2]),(hi[0]-lo[0],hi[1]-lo[1])][ax]
    require(len(uv)==4 and min(uv)>=0 and max(uv)<=16,f"UV out of sprite: {label}:{f}:{uv}")
    require(np.allclose([abs(uv[2]-uv[0]),abs(uv[3]-uv[1])],xy),f"pixel density: {label}:{f}:{uv} vs {xy}")
def bbox(elements):
    return np.min([e['from'] for e in elements],axis=0),np.max([e['to'] for e in elements],axis=0)
def cube_union(elements):
    vol=np.zeros((32,40,32),dtype=np.int32)
    for i,e in enumerate(elements):
        x,y,z=np.rint(np.array(e['from'])*2).astype(int);X,Y,Z=np.rint(np.array(e['to'])*2).astype(int)
        vol[x:X,y:Y,z:Z]=i+1
    return vol
def correct_surfaces(src,native):
    """Compare every half-texel of every external face with the independent editable source.
    This catches hidden/coincident faces, missed holes, flipped side selection and UV stretches."""
    vol=cube_union(src['elements'])
    materials=[t['name'].removesuffix('.png') for t in src['textures']]
    painted={}
    for e in native['elements']:
        lo=np.array(e['from']);hi=np.array(e['to']);require(len(e['faces'])==1,"expected exterior quad")
        f,face=next(iter(e['faces'].items()));ax,sign=DIRECTIONS[f];rest=[a for a in range(3) if a!=ax]
        uvcheck(lo,hi,f,face['uv'],'runtime')
        require(lo[ax]==hi[ax],"nonplanar emitted face")
        value=face['texture'].removeprefix('#');plane=int(lo[ax]*2)
        for a in range(int(lo[rest[0]]*2),int(hi[rest[0]]*2)):
            for b in range(int(lo[rest[1]]*2),int(hi[rest[1]]*2)):
                key=(f,plane,a,b);require(key not in painted,"coincident exterior quads");painted[key]=value
    for f,(ax,sign) in DIRECTIONS.items():
        g=np.moveaxis(vol,ax,0)
        bymat=[""]+[materials[e['faces'][f]['texture']] for e in src['elements']]
        for i,layer in enumerate(g):
            j=i+sign;view=(np.where(g[j]==0,layer,0) if 0<=j<len(g) else layer)
            for a,b in np.argwhere(view!=0):
                k=(f,i+(sign>0),a,b);require(painted.pop(k,None)==bymat[view[a,b]],f"source/solid mismatch at {k}")
    require(not painted,"unexplained faces after matching")
def evaluate_variants(d,props):
    parsed={k:dict(pair.split('=',1) for pair in k.split(',') if pair) for k in d}
    keys=list(props)
    for vals in itertools.product(*(props[k].split() for k in keys)):
        state=dict(zip(keys,vals));hits=[k for k,c in parsed.items() if all(state.get(p)==v for p,v in c.items())]
        require(len(hits)==1,f"actual state {state}: {hits}")
def surfaces_ok(native,asdir,parts=False):
    require(native['elements'] and native['ambientocclusion'],"empty model or lost world lighting")
    for e in native['elements']:
        require('light_emission' not in e and e.get('shade',True),"unshaded/fullbright face")
        lo=e['from'];hi=e['to']
        for f,fd in e['faces'].items():
            uvcheck(lo,hi,f,fd['uv'],'part' if parts else 'product')
            ref=fd['texture'].removeprefix('#');path=native['textures'][ref]
            require(path.startswith('convert_table:block/frost/') and (asdir/'textures'/(path.split(':')[1]+'.png')).is_file(),f"missing texture {path}")
            if fd.get('cullface'):
                ax,sgn=DIRECTIONS[f];require(fd['cullface']==f and lo[ax]==hi[ax]==(16 if sgn>0 else 0),"cullface is not on a block border")
def audit(root=ROOT):
    a=root/'src/main/resources/assets/convert_table';models=a/'models/block/frost';states=a/'blockstates/frost';tex=a/'textures/block/frost';sources=root/'art-src/blocks/sources'
    files=list(p for p in tex.glob('*.png') if not p.stem.endswith(('_n','_s')));image_stats={p.stem:texture(p) for p in files}
    require(len(list(tex.glob('*.png')))==len(files)*3,"orphan PBR files")
    require(set(IDS)=={p.stem for p in states.glob('*.json')},"family count / extra states")
    stats={}
    for name,size in IDS.items():
        vq=json.loads((states/(name+'.json')).read_text())['variants'];evaluate_variants(vq,PROPS[name])
        target_paths=set()
        for value in vq.values():
            items=value if isinstance(value,list) else [value]
            for entry in items:
                require(entry.get('y',0) in (0,90,180,270) and entry.get('weight',1)>0,"invalid native variant")
                pp=a/'models'/(entry['model'].split(':')[1]+'.json');require(pp.is_file(),f"state unresolved: {pp}");target_paths.add(pp)
        require(target_paths==set((models/name).glob('*.json')),"unreachable model in "+name)
        phase_stats={}
        for p in sorted(target_paths):
            nd=json.loads(p.read_text());surfaces_ok(nd,a)
            bbpath=sources/name/(p.stem+'.bbmodel');src=json.loads(bbpath.read_text()); smap=src['elements'];so,st=bbox(smap)
            require(np.allclose(st-so,size),f"envelope {name}/{p.stem}: {(st-so).tolist()} wanted {size}")
            require(np.allclose(bbox(nd['elements']),(so,st)),f"source/runtime bounds: {p}")
            for t in src['textures']:
                data=base64.b64decode(t['source'].split(',',1)[1]);require(data==(tex/t['name']).read_bytes(),f"embedded texture drift: {t['name']}")
            for e in smap:
                for f,face in e['faces'].items():uvcheck(e['from'],e['to'],f,face['uv'],'editable')
            correct_surfaces(src,nd)
            group_names={g['name'] for g in src['outliner']};vol=cube_union(smap)
            if name=='origo_bjorda':
                require({'outer_ring','meridian','crystal'}<=group_names,"source ring hierarchy missing")
                groups={g['name']:set(g['children']) for g in src['outliner']}
                group=[e for e in smap if e['uuid'] in groups['crystal']];lo,hi=bbox(group);require(np.allclose(hi-lo,[4,6,4]),"incorrect core crystal extent")
                for g in ('outer_ring','meridian'):
                    require(all(np.array_equal(np.array(e['to'])-np.array(e['from']),[1,1,1]) for e in smap if e['uuid'] in groups[g]),f"{g} not one-pixel wire")
                    require((models/'parts'/name/p.stem/(g+'.json')).exists(),"no separately addressable ring")
            if name=='venatus_vidima':
                require(not np.any(vol[10:22,12:18,4:10]),"sample window aperture blocked")
            phase_stats[p.stem]=len(nd['elements'])
        stats[name]=phase_stats
    ash=[(tex/f'lith_{i}.png').read_bytes() for i in range(4)]
    require(len(set(ash))==4,"identical ash textures")
    for p in models.glob('parts/**/*.json'):surfaces_ok(json.loads(p.read_text()),a,True)
    return {'families':len(stats),'reachable_models':sum(map(len,stats.values())),'runtime_quads_by_family_and_state':stats,
            'texture_triplets':len(files),'component_models':len(list(models.glob('parts/**/*.json'))),
            'channel_alpha_max':max(i[0] for i in image_stats.values()),'emissive_ash_texels_per_256':{k:v[1] for k,v in image_stats.items() if k.startswith('lith_')}}
def negative_controls():
    count=0
    with tempfile.TemporaryDirectory() as dr:
        from shutil import copyfile
        d=Path(dr);p=AS/'textures/block/frost/lith_0.png'
        for s in ('','_n','_s'):copyfile(p.with_name('lith_0'+s+'.png'),d/('lith_0'+s+'.png'))
        sp=d/'lith_0_s.png';im=Image.open(sp);x=im.getpixel((0,0));im.putpixel((0,0),(*x[:3],255));im.save(sp)
        controls=[lambda:texture(d/'lith_0.png'),lambda:evaluate_variants({'phase=idle':{}},{'phase':'idle active'}),
                  lambda:uvcheck([0,0,0],[4,4,0],'north',[0,0,16,16],'mutation')]
        src=json.loads((ROOT/'art-src/blocks/sources/lux_liosa/on.bbmodel').read_text())
        nd=json.loads((AS/'models/block/frost/lux_liosa/on.json').read_text())
        nd['elements'].append(nd['elements'][0]);controls.append(lambda:correct_surfaces(src,nd))
        for fn in controls:
            try:fn()
            except ValueError:count+=1
    require(count==4,'failed to reject negative control')
    return count
if __name__=='__main__':
    parser=argparse.ArgumentParser();parser.add_argument('--json',type=Path);opts=parser.parse_args()
    r=audit();r['negative_controls_rejected']=negative_controls()
    print(json.dumps(r,indent=2))
    if opts.json:opts.json.write_text(json.dumps(r,indent=2)+'\n')

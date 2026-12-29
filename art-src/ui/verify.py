"""Independent geometry, palette, worst-case contrast and reproducibility checks.

python3 art-src/ui/verify.py   # ordinary player assets + evidence; offline
"""
from pathlib import Path
import argparse,copy,hashlib,json,subprocess,sys,tempfile
from PIL import Image,ImageColor
from itertools import combinations
H=Path(__file__).resolve().parent;ROOT=H.parents[1]
AS=Path('src/main/resources/assets/convert_table/textures/gui/frost');D=Path('docs/frost-v05/art-previews/renders/ui')
BASE='ac95bc8484df07c4b003132c67dc7824cf63b1d8'
DIM={'limen_buvega_gui':(176,166),'origo_bjorda_gui':(196,192),'venatus_vidima_gui':(176,158),'arcanum_valama':(276,188),'intuitus_oguna_hud':(116,20)}
PLATES={'snow_rites','leading_the_seed','three_frontiers','armillary','stones_and_transfer'}
def must(value,msg):
    if not value:raise ValueError(msg)
def rect(b,size):
    x,y,w,h=b;return min(x,y)>=0 and min(w,h)>0 and x+w<=size[0] and y+h<=size[1]
def overlap(a,b):
    return a[0]<b[0]+b[2] and b[0]<a[0]+a[2] and a[1]<b[1]+b[3] and b[1]<a[1]+a[3]
def box(b):x,y,w,h=b;return x,y,x+w,y+h
def lum(v):
    def linear(i):
        i=i/255
        return i/12.92 if i<=.04045 else ((i+.055)/1.055)**2.4
    return sum(k*linear(n) for k,n in zip((.2126,.7152,.0722),v[:3]))
def contrast(a,b):
    x,y=sorted([lum(a),lum(b)]);return (y+.05)/(x+.05)
def data(im):return im.get_flattened_data() if hasattr(im,'get_flattened_data') else im.getdata()
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def expected_slots(name):
    out={}
    if name not in list(DIM)[:3]:return out
    left,top,hot={'limen_buvega_gui':(7,84,142),'origo_bjorda_gui':(17,109,167),'venatus_vidima_gui':(7,75,135)}[name]
    for ix in range(36):
        xx=left+(ix%9)*18;yy=hot if ix<9 else top+((ix-9)//9)*18
        out['player_'+str(ix)]=(xx,yy,'hotbar' if ix<9 else 'inventory')
    if name=='limen_buvega_gui':out.update(left_tablet=(24,28,'input'),right_tablet=(130,28,'input'),offering=(79,24,'input'))
    if name=='origo_bjorda_gui':out.update(catalyst=(101,34,'input'),condensate=(169,54,'extract_only'))
    if name=='venatus_vidima_gui':
        out['sample']=(13,24,'sample')
        for i in range(9):out['output_'+str(i)]=(112+i%3*18,11+i//3*18,'extract_only')
    return out
def geometry(root,m):
    stats={'slot_count':0,'machine_slots':0,'text_regions':0,'text_contrast_min':100,'contrast':{},'control_cells':0,'woodcuts':5}
    must(set(m['screens'])==set(DIM),'screen set')
    for name,size in DIM.items():
        v=m['screens'][name]; im=Image.open(root/AS/(name+'.png')).convert('RGBA')
        must(size==im.size==tuple(v['size']),name+' size')
        exp=expected_slots(name);slots=v['slots'];must(len(slots)==len(exp) and {s['id'] for s in slots}==set(exp),name+' missing/duplicate slots')
        for entry in slots:
            idx=entry['id'];x,y,role=exp[idx];bb=entry['box'];ib=entry['item']
            must(bb==[x,y,18,18] and ib==[x+1,y+1,16,16] and entry['role']==role and rect(bb,size),idx+' slot geometry')
            must(not any(overlap(bb,s['box']) for s in slots if s is not entry),idx+' slot overlap')
            # Independent link from the integration coordinate to actual texture paint.
            rim=im.getpixel((x+7,y));back=im.getpixel((x+1,y+4));shine=im.getpixel((x+7,y+17))
            must(len({rim,back,shine})==3 and min(rim[3],back[3],shine[3])==255,idx+' visible well')
            stats['slot_count']+=1;stats['machine_slots']+=not idx.startswith('player_')
        actions=v['actions']
        for id,a in actions.items():
            must(rect(a['box'],size),id+' out of bounds')
            if a['kind']=='flow':continue
            must(not any(overlap(a['box'],s['box']) for s in slots),id+' overlaps slot')
        for id,b in v['anchors'].items():must(rect(b,size),id+' anchor')
        for (n1,t1),(n2,t2) in combinations(v['text'].items(),2):
            must(not overlap(t1['box'],t2['box']),name+' overlaps labels '+n1+' '+n2)
        for region,t in v['text'].items():
            bb=t['box'];must(rect(bb,size),name+' '+region+' text outside')
            must(not any(overlap(bb,s['box']) for s in slots),name+' text/slot '+region)
            samples=set(data(im.crop(box(bb))));fg=ImageColor.getrgb(t['rgb'])
            ratios=[]
            for rr,gg,bb_,alpha in samples:
                # White and black bound the background luminance for fixed alpha.
                for extreme in (0,255):
                    px=[round(c*alpha/255+extreme*(255-alpha)/255) for c in (rr,gg,bb_)]
                    ratios.append(contrast(fg,px))
            worst=min(ratios);must(worst>=4.5,f'{name}.{region} {worst:.3f}:1')
            stats['contrast'][name+'.'+region]=round(worst,3);stats['text_contrast_min']=min(stats['text_contrast_min'],worst);stats['text_regions']+=1
    atlas=Image.open(root/AS/m['states_atlas']).convert('RGBA');cells=m['states']['cells'];must(atlas.size==(256,128)==tuple(m['states']['size']),'atlas extent')
    needed={'ready','missing','locked','unlocked','mismatch','running','paused','full','healthy','strained','withering','load','leak','sealed','bar_healthy','bar_strained','bar_withering','map_sealed','map_leaking'}
    needed|={f'{g}_{st}' for g in ('sunstone','slowstone','wardstone','gatherstone') for st in ('active','inactive')}
    needed|={f'{typ}_{d}_{st}' for typ in ('axis','page') for d in ('left','right') for st in ('normal','hover','pressed','focused','disabled')}
    needed|={f'tab_{g}_{st}' for g in ('hill','escort','rings','globe','stone') for st in ('normal','focused','selected')}
    must(set(cells)==needed,'missing sprite state')
    for k,b in cells.items():
        must(rect(b,atlas.size) and atlas.crop(box(b)).getchannel('A').getbbox(),k+' empty/outside')
        for other,bb in cells.items():
            if other!=k:must(not overlap(b,bb),'atlas collisions')
        x,y,w,h=b
        for c,d in [(x-1,y),(x,y-1),(x+w,y),(x,y+h)]:must(atlas.getpixel((c,d))[3]==0,k+' atlas bleed')
    stats['control_cells']=len(cells)
    for typ in ('axis','page'):
        for direction in ('left','right'):
            variants=[atlas.crop(box(cells[f'{typ}_{direction}_{s}'])).tobytes() for s in ('normal','hover','pressed','focused','disabled')]
            must(len(set(variants))>=4,'indistinguishable interactive states '+typ+'_'+direction)
    cutfiles={Path(r).stem for r in m['woodcuts']};must(cutfiles==PLATES,'missing illustration')
    hashes=[]
    for p in m['woodcuts']:
        im=Image.open(root/AS/p);must(im.size==(112,84) and im.mode=='RGBA','print dims')
        colors=im.getcolors(20);must(colors is not None and 3<=len(colors)<=9,'native limited ink palette')
        must(set(data(im.getchannel('A')))=={0,255},'unexpected antialiasing on cut')
        hashes.append(sha(root/AS/p))
    must(len(set(hashes))==5,'duplicate engraving');stats['text_contrast_min']=round(stats['text_contrast_min'],3)
    return stats
def run(root,record=None):
    api=json.loads((root/D/'ui_layout_coords.json').read_text());checks=geometry(root,api)
    with tempfile.TemporaryDirectory() as t:
        t=Path(t);subprocess.run([sys.executable,str(H/'build.py'),'--out',str(t)],check=True)
        rel=sorted(str(p.relative_to(root)) for p in (root/AS).rglob('*.png'))+[str(D/'ui_layout_coords.json')]
        for p in rel:must(sha(root/p)==sha(t/p),'not reproducible '+p)
    checks['identical_rebuild_files']=len(rel)
    negatives={
        'misplaced well':lambda a:a['screens']['limen_buvega_gui']['slots'][0]['box'].__setitem__(0,23),
        'text contrast':lambda a:a['screens']['arcanum_valama']['text']['heading'].__setitem__('rgb','#cda97b'),
        'no focus state':lambda a:a['states']['cells'].pop('axis_left_focused'),
        'missing engraving':lambda a:a['woodcuts'].pop(),
        'intersecting labels':lambda a:a['screens']['limen_buvega_gui']['text']['condition'].__setitem__('box',[13,8,45,9])}
    for name,mutate in negatives.items():
        a=copy.deepcopy(api);mutate(a)
        try:geometry(root,a)
        except (ValueError,KeyError):continue
        raise ValueError('negative control passed: '+name)
    checks['negative_controls']=list(negatives)
    ty=json.loads((root/D/'typesetting.json').read_text())
    pairs=ty['captures'];must(len(pairs)==16,'missing state scenes')
    catalog=ty['catalog_captures'];must(len(catalog)==16 and sum(len(x['members']) for x in catalog)==57,'incomplete guide catalog')
    for p0 in catalog:
        slug='book-catalog-'+p0['pool']
        for suf,extent in [('',(440,250)),('-2x',(880,500))]:
            im=Image.open(root/D/'plates'/(slug+suf+'.png'));must(im.size==extent,'invalid native catalog plate')
    for id,state,slug,bg in pairs:
        imgs=[Image.open(root/D/'plates'/(slug+s+'.png')) for s in ('','-2x')]
        must([p.size for p in imgs]==[(440,250),(880,500)],'1x or 2x scene absent')
        must(all(p.convert('RGB').getextrema()!=((0,0),(0,0),(0,0)) for p in imgs),'empty proof')
    for row in ty['measurements']:must(row['used_width']<=row['room'] and row['lines'],'overflow: '+row['region'])
    checks.update(state_scenes=len(pairs),paired_scene_files=2*len(pairs),guide_pools=len(catalog),guide_native_pairs=len(catalog)*2,typeset_regions_measured=len(ty['measurements']))
    if (root/'.git').exists():
        cmd=['git','-C',str(root)]
        parent=subprocess.run(cmd+['cat-file','-e',BASE+'^{tree}'],capture_output=True)
        if parent.returncode==0:
            merged=root/'docs/frost-v05/reviews/art-assets/verify.py'
            if merged.is_file():
                # An assembled candidate contains three frozen upstream branches, not
                # just this UI branch. Check every allowed merged path and untouched
                # legacy file with the same strict scope ledger as the aggregate.
                import runpy
                runpy.run_path(str(merged))['project_paths'](root)
            else:
                changed=subprocess.check_output(cmd+['diff','--name-only',BASE,'--','src/main'],text=True).splitlines()
                must(all(n.startswith(str(AS)+'/') for n in changed),'changed existing GUI or another runtime path')
    print('11 PNG textures, %d slots, %d states, %d text regions (min %.3f:1), %d 1×/2× plates, %d width checks; exact rebuild and %d negative controls pass.'%(checks['slot_count'],checks['control_cells'],checks['text_regions'],checks['text_contrast_min'],checks['paired_scene_files'],checks['typeset_regions_measured'],len(negatives)))
    if record:record.write_text(json.dumps(checks,ensure_ascii=False,indent=2)+'\n')
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--root',type=Path,default=ROOT);p.add_argument('--out',type=Path);a=p.parse_args();run(a.root.resolve(),a.out)

#!/usr/bin/env python3
"""Offline replay and structural/visual contract checks. Run from any working directory."""
from pathlib import Path
from tempfile import TemporaryDirectory
import argparse,hashlib,io,json,zipfile,math
from PIL import Image,ImageChops
import build as b
from plates import nine
HERE=Path(__file__).resolve().parent
def check(condition,message):
    if not condition: raise ValueError(message)
def digest(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def load(p):return json.loads(p.read_text())
def image(p):return Image.open(p).convert('RGBA')
def validate(root):
    r=root/b.BASE;a=root/'art-src/items-vfx';bind=load(a/'bindings/vfx.json')
    include=bind['tooltip_binding']['registry_ids'];check(len(set(include))==15 and {'unwrought_facet','boughbound_reverie','stillwater_palimpsest','unbroken_cognizance'}.issubset(include),'lost existing tooltip consumers')
    check(bind['tooltip_binding']['value']=='convert_table:frost_silver','wrong style key')
    n=0;same=0;changed=0;shape_edits=0;frame_changes=[]
    ref=load(HERE/'legacy-particles.json')['groups'];source_pals={}
    for k,meta in bind['particles'].items():
        ps=load(r/'particles'/(k+'.json'))['textures']
        check(ps==[f'convert_table:{k}_{i}' for i in range(meta['frames'])] and 3<=len(ps)<=4,'wrong effect frame list '+k)
        hashes=set()
        for i,frame in enumerate(ps):
            im=image(r/'textures/particle'/(frame.split(':')[1]+'.png'));check(im.size==(8,8),'8x8 violated: '+frame);px=list(b.pixels(im))
            check({z[3] for z in px}=={0,255} and {z[:3] for z in px if z[3]}=={b.rgb(c) for c in meta['palette']} and len(meta['palette'])==4,'particle palette failed: '+frame)
            hashes.add(hashlib.sha256(im.tobytes()).hexdigest());n+=1
            if k in ref:
                f=ref[k][i];old=[((0,0,0,0) if ch=='.' else b.rgb(f['colors'][int(ch)])+(255,)) for row in f['rows'] for ch in row]
                delta=sum(o!=v for o,v in zip(old,px)); same+=delta==0;changed+=delta;shape_edits+=sum(bool(o[-1])!=bool(v[-1]) for o,v in zip(old,px))
                if delta:frame_changes.append({'frame':frame,'different_texels':delta})
        check(len(hashes)==len(ps),'duplicated animation frame '+k)
    check(n==41 and len(bind['particles'])==12,'missing animation');check(shape_edits==2,'inherited silhouettes drifted')
    pids=[('item/'+v) for v in [b.STAFF,b.LENS,b.SCROLL,'frost_hand_material']]+['entity/'+b.SPIRIT];mat={}
    for k in pids:
        p=r/'textures'/(k+'.png');df=image(p);so=image(p.with_stem(p.stem+'_s'));no=image(p.with_stem(p.stem+'_n'))
        check(df.size==no.size==so.size==(16,16),'wrong map resolution')
        total=lit=maxlit=0
        for d,nm,sp in zip(b.pixels(df),b.pixels(no),b.pixels(so)):
            rough,metal,thick,emi=sp;check(emi!=255,'reserved LabPBR emission');check((bool(nm[3])==bool(d[3])),'height/coverage mismatch')
            if not d[3]:check(sp==(0,0,0,0),'PBR outside footprint');continue
            total+=1;lit+=bool(emi);maxlit=max(emi,maxlit);check((nm[0]/127.5-1)**2+(nm[1]/127.5-1)**2<=1.0001,'invalid tangent normal')
            check(4<=metal<=242 and 0<=thick<=180 and nm[2]>210,'bad F0/porosity/AO pack');check(emi<=140 and (not emi or metal==24),'non-crystal emission')
        check(total>0 and lit/total<=.20,'non-local bloom');mat[k]={'covered_px':total,'emissive_px':lit,'max_emission':maxlit}
    models=[b.STAFF,b.LENS,b.SCROLL,b.STAFF+'_in_hand',b.LENS+'_in_hand',b.SPIRIT,b.SPIRIT+'_body',b.SPIRIT+'_orbit'];cnt={}
    for k in models:
        mo=load(r/'models/item'/(k+'.json'));els=mo.get('elements',[]);cnt[k]=len(els)
        for val in mo['textures'].values():
            if val.startswith('convert_table:'):check((r/'textures'/(val.split(':')[1]+'.png')).exists(),'unresolved model texture '+val)
        for elem in els:
            lo,hi=elem['from'],elem['to'];check(all(-16<=x<y<=32 for x,y in zip(lo,hi)),'bad native cuboid range')
            check(set(elem['faces'])==set(b.DIR),'missing face')
            for face in elem['faces'].values():
                uv=face['uv'];check(face['texture'][1:] in mo['textures'] and all(0<=v<=16 for v in uv) and uv[0]!=uv[2] and uv[1]!=uv[3],'bad UV')
    staff=load(r/'models/item'/(b.STAFF+'_in_hand.json'))['elements'];check(max(x['to'][1] for x in staff)-min(x['from'][1] for x in staff)==24,'shaft scale lost');check(len([x for x in staff if x['name'].startswith('bell_')])>=3,'no suspended bell')
    sp=load(r/'models/item'/(b.SPIRIT+'_body.json'))['elements'];ext=[max(x['to'][i] for x in sp)-min(x['from'][i] for x in sp) for i in range(3)]
    check(ext==[6,8,1.5] and all(x['rotation']['angle']==-22.5 for x in sp),'spirit footprint or tilt invalid')
    orb=load(r/'models/item'/(b.SPIRIT+'_orbit.json'))['elements'];check(len(orb)==8,'wrong halo pieces')
    for e in orb:
        size=sorted(y-x for x,y in zip(e['from'],e['to']));check(size[1]<.212 and size[2]<4.1,'halo should be a thin, physical ring')
        uv=e['faces']['up']['uv'];px=image(r/'textures/entity'/(b.SPIRIT+'.png')).crop((math.floor(uv[0]),math.floor(uv[1]),math.ceil(uv[2]),math.ceil(uv[3])));check(0<min(px.getchannel('A').getextrema())<=max(px.getchannel('A').getextrema())<150,'opaque halo')
    for k in [b.STAFF,b.LENS]:
        de=load(a/'bindings/items'/(k+'.json'))['model'];check(de['property']=='minecraft:display_context' and 'gui' in de['cases'][0]['when'] and de['fallback']['model'].endswith('_in_hand') and de['cases'][0]['model']['model']==f'convert_table:item/{k}','wrong hand/gui routing')
    for k in (b.STAFF+'_in_hand',b.LENS+'_in_hand',b.SPIRIT):
        orig=load(r/'models/item'/(k+'.json'));bb=load(a/'blockbench'/(k+'.bbmodel'));check(len(bb['elements'])==cnt[k],'uneditable part missing')
        for e,other in zip(orig['elements'],bb['elements']):
            check(e['from']==other['from'] and e['to']==other['to'] and all(e['faces'][f]['uv']==other['faces'][f]['uv'] for f in b.DIR),'native/authoring shape drift')
    test_sizes=[(32,32),(47,24),(118,42),(206,75),(351,93),(540,170)]
    tip=r/'textures/gui/sprites/tooltip'
    for part in ('background','frame'):
        p=tip/(b.STYLE+'_'+part+'.png');im=image(p);md=load(p.with_suffix('.png.mcmeta'))['gui']['scaling'];border=md['border']
        check(md=={'type':'nine_slice','width':32,'height':32,'border':9,'stretch_inner':True},'invalid nine slice metadata')
        for w,h in test_sizes:
            t=nine(im,w,h,border)
            for x,y in [(0,0),(1,0),(0,1),(1,1)]:
                src=im.crop(((32-border)*x,(32-border)*y,(32-border)*x+border,(32-border)*y+border))
                dst=t.crop(((w-border)*x,(h-border)*y,(w-border)*x+border,(h-border)*y+border))
                check(src.tobytes()==dst.tobytes(),'corner stretch/offset')
            check(t.getpixel((w//2,h//2))==im.getpixel((16,16)),'nine-slice centre drift')
            if part=='frame':check(t.getpixel((w//2,h//2))[3]==0,'frame over content')
    optic=image(r/'textures/item/optics/intuitus_oguna_aperture.png');check(optic.getchannel('A').crop((35,35,93,93)).getextrema()==(0,0) and optic.getpixel((0,0))[-1]>=235,'scope occludes subject')
    pal=[[186,215,226],[222,225,218],[175,194,202]]
    def lumin(c):return sum(a*(v/255/12.92 if v/255<=.04045 else ((v/255+.055)/1.055)**2.4) for a,v in zip((.2126,.7152,.0722),c))
    # White scene behind the semiopaque interior is its brightest, lowest-contrast case.
    bg=image(tip/(b.STYLE+'_background.png')).getpixel((16,16));L=lumin([(v*bg[3]+255*(255-bg[3]))/255 for v in bg[:3]])
    ct=[(lumin(p)+.05)/(L+.05) for p in pal];check(min(ct)>=4.5,'poor contrast')
    return {'materials':mat,'model_parts':cnt,'spirit_body_px':ext,'orbit_segments':len(orb),'particle_sets':len(bind['particles']),'particle_frames':n,'legacy_identical_frames':same,'legacy_recolored_pixels_including_shape':changed,'legacy_added_silhouette_texels':shape_edits,'legacy_frame_changes':frame_changes,'nine_slice_sizes':test_sizes,'minimum_foreground_contrast_over_white':round(min(ct),2),'style_consumers':len(set(include))}
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--root',type=Path,default=HERE.parents[1]);p.add_argument('--no-plates',action='store_true');p.add_argument('--receipt',type=Path);args=p.parse_args();root=args.root.resolve();report=validate(root);r=root/b.BASE
    with TemporaryDirectory() as tmp:
        tmp=Path(tmp);replay=tmp/'replay';r2,a2=b.generate(replay); all_generated=[p for p in replay.rglob('*') if p.is_file()]
        for f in all_generated:
            src=root/f.relative_to(replay);check(src.is_file() and digest(src)==digest(f),'replay differs: '+str(f.relative_to(replay)))
        p0=tmp/'a.zip';p1=tmp/'b.zip';b.makepack(r,root/'art-src/items-vfx',p0);b.makepack(r2,a2,p1);check(digest(p0)==digest(p1),'pack replay differs')
        with zipfile.ZipFile(p1) as z:
            for k in [b.STAFF,b.LENS,b.SCROLL,b.SPIRIT]:check('assets/convert_table/items/'+k+'.json' in z.namelist(),'pack missing item registry')
            report['portable_pack_files']=len(z.namelist());report['portable_pack_sha256']=digest(p1)
        report['byte_identical_generated_files']=len(all_generated);report['native_resource_files']=len([f for f in all_generated if f.is_relative_to(r2)])
        bad={}
        def negative(k,path,mutate):
            saved=path.read_bytes();mutate(path)
            try:validate(replay)
            except ValueError as e:bad[k]=str(e)
            else:raise RuntimeError('negative control escaped: '+k)
            finally:path.write_bytes(saved)
        def override_png(path,texel):
            im=image(path);im.putpixel((8,8),texel);im.save(path)
        negative('reserved-emission',r2/'textures/item/frost_hand_material_s.png',lambda p:override_png(p,(200,24,0,255)))
        negative('wrong-size',r2/'textures/particle/cinder_drift_0.png',lambda p:image(p).resize((7,8)).save(p))
        negative('bad-corner-contract',r2/'textures/gui/sprites/tooltip/frost_silver_frame.png.mcmeta',lambda p:p.write_text(p.read_text().replace('"border": 9','"border": 3')))
        negative('wrong-display-fallback',a2/'bindings/items/intuitus_oguna.json',lambda p:p.write_text(p.read_text().replace('intuitus_oguna_in_hand','intuitus_oguna')))
        report['negative_controls']=bad
    if not args.no_plates:
        docs=root/'docs/frost-v05/art-previews/renders/items';ids=['01-family.webp','02-held.webp','03-escort.webp','04-hover.png','05-sequences.png','06-sight.webp','07-inventory.png']
        for k in ids:
            im=Image.open(docs/k);im.verify()
        report['plates']={k:{'dimensions':Image.open(docs/k).size,'sha256':digest(docs/k)} for k in ids}
    if args.receipt:args.receipt.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
    print(f"PASS: {report['native_resource_files']} native resources; {report['byte_identical_generated_files']} reconstructed files; 12 effects / 41 frames; 15 style consumers; {len(report['negative_controls'])} mutation controls rejected; min contrast {report['minimum_foreground_contrast_over_white']}:1")
if __name__=='__main__':main()

#!/usr/bin/env python3
"""Rebuild original hand-pixelled art, resource models and bindings from this directory.
Usage: python3 art-src/items-vfx/build.py [--root /tmp/empty-tree] [--pack art.zip]
No source images or network access required. Pillow is the only dependency."""
from __future__ import annotations
import argparse, hashlib, json, math, io, zipfile
from pathlib import Path
from PIL import Image, ImageDraw

HERE=Path(__file__).resolve().parent
DEFAULT_ROOT=HERE.parents[1]
NS="convert_table"
BASE=Path("src/main/resources/assets")/NS
STYLE="frost_silver"
STAFF="quaestio_kytiai"; LENS="intuitus_oguna"; SCROLL="arcanum_valama"; SPIRIT="adventus_faeda"
MATERIALS={
# indexed swatches: dark / body / glancing light / select highlights; height in texel fractions
'slate': (['#20262c','#30373f','#434a51','#58616a'],(100,16,20,0),.22),
'wood':  (['#3b2f2c','#534236','#775c44','#937256'],(72,10,70,0),.23),
'bronze':(['#504138','#705b43','#997d53','#b79a6f'],(185,234,0,0),.32),
'verd':  (['#3a514e','#4e6d65','#79998b','#a1b4a0'],(176,234,0,0),.27),
'silver':(['#4d5e69','#788b96','#a5b6c0','#d7e0e4'],(201,237,0,0),.24),
'ice':   (['#205668','#357e90','#62bac8','#aae4e8'],(229,24,0,82),.26),
'paper': (['#765b42','#9d8057','#c1a779','#e0c79a'],(62,9,65,0),.15),
'thread':(['#3d3440','#584650','#766169','#928083'],(59,12,61,0),.17),
}
# Eight palette blocks, illustrated at 4×8; no random speckle.
TILES={
'slate': ['1221','1112','0012','0101','2111','2211','2100','1011'],
'wood':  ['1210','1310','1210','0201','1201','1210','2210','1211'],
'bronze':['2332','2211','1112','1101','1212','0112','1222','2332'],
'verd':  ['1222','2231','2210','1100','1011','1211','1322','1221'],
'silver':['2332','1221','2110','1211','2221','3210','2111','1222'],
'ice':   ['1232','2231','2321','3221','2210','2211','1101','1001'],
'paper': ['2232','3222','2212','2223','2232','2221','3222','2122'],
'thread':['1121','2210','1210','1121','1121','2210','1210','1121']}
ORIGIN={k:((i%4)*4,(i//4)*8) for i,k in enumerate(MATERIALS)}
# Character map for hand-pixel grids.
CODES={c:(k,i) for k,chars in zip(MATERIALS,['abcd','efgh','ijkl','mnop','qrst','uvwx','ABCD','EFGH']) for i,c in enumerate(chars)}
def rgb(h): return tuple(bytes.fromhex(h.lstrip('#')))
def js(path,obj): path.parent.mkdir(parents=True,exist_ok=True); path.write_text(json.dumps(obj,indent=2,ensure_ascii=False)+'\n',encoding='utf8')
def png(path,im): path.parent.mkdir(parents=True,exist_ok=True); im.save(path,format='PNG',compress_level=9)
def pixels(im):
    return im.get_flattened_data() if hasattr(im,"get_flattened_data") else im.getdata()
def empty(): return [[None]*16 for _ in range(16)]
def imat(mat,shade,alpha=255):return (mat,int(shade),alpha)
def symbols(rows):
    assert len(rows)==16 and all(len(r)==16 for r in rows), rows
    return [[None if c=='.' else imat(*CODES[c]) for c in r] for r in rows]
def surfaces(grid):
    h,w=len(grid),len(grid[0]); D=Image.new('RGBA',(w,h)); N=Image.new('RGBA',(w,h),(128,128,255,0)); S=Image.new('RGBA',(w,h))
    def height(v): return 0 if not v else .50+MATERIALS[v[0]][2]*(v[1]-1.5)/3
    for y,row in enumerate(grid):
        for x,v in enumerate(row):
            if not v: continue
            k,i,a=v; shades,(smooth,metal,porous,emission),amp=MATERIALS[k]
            D.putpixel((x,y),rgb(shades[i])+(a,))
            H=height(v)
            def e(dx,dy):
                nei=grid[max(0,min(h-1,y+dy))][max(0,min(w-1,x+dx))]
                return height(nei) if nei and nei[0]==k else H
            nx,ny=-(e(1,0)-e(-1,0))*.8,-(e(0,1)-e(0,-1))*.8
            nz=1/math.sqrt(1+nx*nx+ny*ny)
            ao=min(255,round(230+i*8))
            N.putpixel((x,y),(round(127.5*(1+nx*nz)),round(127.5*(1+ny*nz)),ao,round(255*H)))
            S.putpixel((x,y),(max(0,min(254,smooth+(i-1)*4)),metal,porous,([0,32,68,106][i] if k=='ice' else emission)))
    return D,N,S
def putset(res,rel,grid):
    for im,suffix in zip(surfaces(grid),('','_n','_s')): png(res/'textures'/(rel+suffix+'.png'),im)
def atlas():
    a=empty()
    for mat,(ox,oy) in ORIGIN.items():
        for y,row in enumerate(TILES[mat]):
            for x,c in enumerate(row):a[oy+y][ox+x]=imat(mat,c)
    return a
def glyph(rows,size=16):
    # Diagonal silhouettes are composed at final native resolution, not downsampled.
    return symbols(rows)
ICONS={
STAFF:[
'...........mo...','..........mnpo..','..........m..pl.','.........mn.wx.l',
'.........mo.xvl.','........ij..uvk.','........jkl..ko.','.......ehjkmno..',
'.......egmjkl...','......fghme.....','.....fghf.......','....fgge........',
'...bcge.........','..badb..........','.bqca...........','.bba............'],
LENS:[
'..........ijjk..','.........jlopql.','........jlsuwxol','.......jmqvxxwok',
'......jkmoswwvoj','.....jklmnsuvmj.','....mnokklmomj..','...jmopmlkllj...',
'...ijklmmjkj....','..jkllkmnjj.....','.rqjklljk.......','.sqrjkij........',
'.qrtqlj.........','..qssq..........','...qq...........','................'],
SCROLL:[
'..........ABBBA.',
'.........ACDDDCA',
'........ABDCABDA',
'.......ABDDABACA',
'......ABDDCACBA.',
'.....ABDDDCCCCA.',
'....AkCDDDDCCA..',
'...AlklCDDCCA...',
'..ABmlklCCCA....',
'..BCknmlCCA.....',
'.ABCDkljCA......',
'.ABCDDCBA.......',
'.ADCBBCBA.......',
'..ACBDCA........',
'...ABBA.........',
'................']}
# Spirit: front and reverse have intentional, different engravings. Coordinates
# (0..5,0..7) and (7..12,0..7). Faces crop these panels consistently at bevels.
def spirit():
    a=empty()
    front=['.ccrb.','brcbsc','bcsrsb','bbuwcb','bcvsbb','bbqscb','abrrcb','.bqrc.']
    back =['.cccb.','bdcqrq','bbrbcb','bqscbb','bcrbbb','bbcqcb','abqscb','.abca.']
    for ox,rows in ((0,front),(7,back)):
        for y,r in enumerate(rows):
            for x,c in enumerate(r):
                if c!='.':a[y][ox+x]=imat(*CODES[c])
    for y in range(8,16):
        for x in range(16):
            if x<4:a[y][x]=imat('slate', int(TILES['slate'][y-8][x]))
            elif x<8:a[y][x]=imat('silver',int(TILES['silver'][y-8][x-4]))
            elif x<12:a[y][x]=imat('ice',(1,2,2,1)[x-8],(101,108,120,92)[x-8])
            else:a[y][x]=imat('verd',(0,1,2,1)[x-12])
    return a
DIR=('north','east','south','west','up','down')
def native_uv(side, lo, hi, origin, seed=0, texture='#atlas'):
    """A face spans one texel per model unit, even when geometry is subpixel.
    Turn long UV strips within the 4x8 material cell rather than stretching to fit."""
    dx,dy,dz=(round(b-a,4) for a,b in zip(lo,hi))
    w,h=(dx,dy) if side in ('north','south') else (dz,dy) if side in ('west','east') else (dx,dz)
    turn=w>4
    if turn:w,h=h,w
    if not (0<w<=4 and 0<h<=8):raise ValueError((side,w,h,lo,hi))
    u=origin[0]+seed%(math.floor(4-w+1e-6)+1);v=origin[1]+seed%(math.floor(8-h+1e-6)+1)
    face={'uv':[u,v,round(u+w,4),round(v+h,4)],'texture':texture}
    if turn:face['rotation']=90
    return face

def box(name,lo,hi,material='slate',*,tex='#atlas',faces=None,rot=None):
    if faces is None:
        faces={d:native_uv(d,lo,hi,ORIGIN[material],len(name)+j,tex) for j,d in enumerate(DIR)}
    obj={'name':name,'from':lo,'to':hi,'faces':faces}
    if rot:obj['rotation']=rot
    return obj
def prismatic(E,name,x,y,z,w,h,d,mat,clip=.6):
    # A stepped octagonal profile; three disjoint rectangles, not a square tube.
    c=min(clip,w/3,d/3)
    for key,lo,hi in [
        ('middle',[x-w/2,y,z-d/2+c],[x+w/2,y+h,z+d/2-c]),
        ('front',[x-w/2+c,y,z-d/2],[x+w/2-c,y+h,z-d/2+c]),
        ('back',[x-w/2+c,y,z+d/2-c],[x+w/2-c,y+h,z+d/2])]:
        E.append(box(name+'_'+key,[round(i,3) for i in lo],[round(i,3) for i in hi],mat))
def staff():
    e=[]
    prismatic(e,'heel',8,-4,8,2.5,1.1,2.5,'slate',.5)
    e.append(box('heel_silver_pin',[7.35,-2.9,7.35],[8.65,-2.3,8.65],'silver'))
    prismatic(e,'stone_lower',8,-2.3,8,1.9,4.3,1.9,'slate',.4)
    prismatic(e,'ferrule',8,2,8,2.2,.7,2.2,'verd',.4)
    e.append(box('driftwood_lower',[7.15,2.7,7.18],[8.85,7.4,8.82],'wood'))
    e.append(box('driftwood_upper',[7.18,7.4,7.25],[8.9,12.6,8.88],'wood'))
    for y,w,h,m in [(6.1,1.9,.5,'bronze'),(11.05,2.45,.85,'verd'),(12.2,2.75,.65,'bronze')]:prismatic(e,'collar_'+str(y),8,y,8,w,h,w,m,.4)
    e.append(box('fork_bridge',[6,12.85,7.32],[10,13.85,8.68],'bronze'))
    for coords,mat,n in [
        ((5.15,13.3,7.38,6.35,15.1,8.62),'verd','left_foot'),
        ((4.45,14.95,7.44,5.55,17.5,8.56),'verd','left_arm'),
        ((4.52,17.5,7.5,5.48,18.65,8.50),'bronze','left_lip'),
        ((5.05,18.4,7.53,6,19.5,8.47),'silver','left_prong'),
        ((9.65,13.3,7.38,10.85,15.1,8.62),'bronze','right_foot'),
        ((10.45,14.95,7.44,11.55,17.5,8.56),'bronze','right_arm'),
        ((10.52,17.5,7.5,11.48,19.15,8.5),'verd','right_lip'),
        ((10,18.95,7.52,10.95,20,8.48),'silver','right_prong'),
        ((7.7,14.55,7.70,8.3,15.12,8.30),'silver','clapper'),
        ((7.37,15.30,7.4,8.63,16,8.6),'ice','bell_lip'),
        ((6.96,16,7.13,9.04,17.25,8.87),'ice','bell_body'),
        ((7.38,17.25,7.42,8.62,18.35,8.58),'ice','bell_cap')]:
        e.append(box(n,list(coords[:3]),list(coords[3:]),mat))
    return e
def scope():
    e=[]
    for y,w,h,m,clip,n in [
      (.8,2.35,.65,'silver',.5,'eye_guard'),(1.45,2,2.05,'slate',.4,'eye_cup'),
      (3.5,2.6,.7,'bronze',.5,'eye_ring'),(4.2,2.45,2.8,'verd',.45,'draw_tube'),
      (7,3.1,.65,'silver',.55,'stop'),(7.65,3.25,3.9,'bronze',.62,'barrel'),
      (11.55,3.45,.75,'verd',.63,'patina'),(12.3,3.75,1.1,'bronze',.7,'objective'),
      (13.4,3.0,.18,'silver',.58,'glass_bezel'),(13.58,2.45,.16,'ice',.46,'glass')]:
        prismatic(e,n,8,y,8,w,h,w,m,clip)
    e.append(box('sight_ridge',[7.75,8.05,6.18],[8.25,11.18,6.42],'silver'))
    e.append(box('index_tick',[8.6,8.4,6.19],[9.05,8.72,6.4],'verd'))
    return e
def spirit_parts():
    e=[]; pivot=[8,8,8]; tilt={'origin':pivot,'axis':'z','angle':-22.5}
    for name,x0,x1,y0,y1 in [('foot',6,10,4,5),('face',5,11,5,11),('crown',6,10,11,12)]:
        # North faces are seen looking south, their UV basis runs +x as viewed (world -x).
        low,high=[x0,y0,7.25],[x1,y1,8.75]
        faces={side:native_uv(side,low,high,(0,8)) for side in ('east','west','up','down')}
        faces['north']={'texture':'#atlas','uv':[11-x1,12-y1,11-x0,12-y0]}
        faces['south']={'texture':'#atlas','uv':[7+x0-5,12-y1,7+x1-5,12-y0]}
        e.append(box('body_'+name,low,high,faces=faces,rot=tilt))
    # A physically modelled, low-alpha one-orbit octagon (.20 px wide) rather than a billboard.
    r=4.75; side=2*r*math.tan(math.pi/8); t=.205; o=[]
    for i in range(8):
        theta=i*math.pi/4
        cx=8+math.sin(theta)*r;cz=8+math.cos(theta)*r
        # diagonal faces rotate in the base plane; reverse sign because MC uses right-handed +Y.
        horizontal=i%4==0; vertical=i%4==2
        wx,wz=((side+.08,t) if horizontal or not vertical else (t,side+.08))
        lo=[round(cx-wx/2,3),7.4,round(cz-wz/2,3)];hi=[round(cx+wx/2,3),7.60,round(cz+wz/2,3)]
        faces={side_name:native_uv(side_name,lo,hi,(8,8)) for side_name in DIR}
        rot=None if horizontal or vertical else {'origin':[round(cx,3),7.5,round(cz,3)],'axis':'y','angle':45 if i%4==1 else -45}
        o.append(box('orbit_'+str(i),lo,hi,faces=faces,rot=rot))
    return e,o
STAFF_DISPLAY={'thirdperson_righthand':{'rotation':[0,-65,6],'translation':[0,2,1],'scale':[.77]*3},
               'thirdperson_lefthand':{'rotation':[0,65,-6],'translation':[0,2,1],'scale':[.77]*3},
               'firstperson_righthand':{'rotation':[5,-38,-16],'translation':[1,2,1],'scale':[.74]*3},
               'firstperson_lefthand':{'rotation':[5,38,16],'translation':[1,2,1],'scale':[.74]*3},
               'gui':{'rotation':[9,-30,-31],'scale':[.57]*3}}
LENS_DISPLAY={k:{'rotation':[0,0,0],'translation':[0,-2,0]} for k in ('thirdperson_righthand','thirdperson_lefthand')}
LENS_DISPLAY.update({'firstperson_righthand':{'rotation':[0,-12,-8],'translation':[0,-1,0]},'firstperson_lefthand':{'rotation':[0,12,8],'translation':[0,-1,0]},'head':{'rotation':[90,0,0],'translation':[0,0,-16],'scale':[1.6]*3},'gui':{'rotation':[-67.5,0,45],'scale':[1.5]*3}})
def native(res,art,manifest):
    mat=atlas();putset(res,'item/frost_hand_material',mat)
    for n,grid in ICONS.items():putset(res,'item/'+n,glyph(grid));js(res/'models/item'/(n+'.json'),{'parent':'minecraft:item/generated','textures':{'layer0':f'{NS}:item/{n}'}})
    putset(res,'entity/'+SPIRIT,spirit())
    b,orb=spirit_parts()
    for key,els,tex,display in [(STAFF+'_in_hand',staff(),'item/frost_hand_material',STAFF_DISPLAY),(LENS+'_in_hand',scope(),'item/frost_hand_material',LENS_DISPLAY),(SPIRIT,b+orb,'entity/'+SPIRIT,{}),(SPIRIT+'_body',b,'entity/'+SPIRIT,{}),(SPIRIT+'_orbit',orb,'entity/'+SPIRIT,{})]:
        js(res/'models/item'/(key+'.json'),{'textures':{'atlas':f'{NS}:{tex}','particle':'#atlas'},'gui_light':'side','elements':els,**({'display':display} if display else {})})
    models=lambda n:{'type':'minecraft:model','model':f'{NS}:item/{n}'}
    for n in (STAFF,LENS,SCROLL,SPIRIT):
        model=({'type':'minecraft:select','property':'minecraft:display_context','cases':[{'when':['gui','ground','fixed','on_shelf'],'model':models(n)}],'fallback':models(n+'_in_hand')} if n in (STAFF,LENS) else models(n))
        js(art/'bindings/items'/(n+'.json'),{'model':model})
    manifest.update({'tooltip_style':NS+':'+STYLE,'entity':{'asset':NS+':item/'+SPIRIT,'separable_parts':[NS+':item/'+SPIRIT+'_body',NS+':item/'+SPIRIT+'_orbit'],'body_local_px':[6,8,1.5],'bind_anchor_px':[8,8,8],'body_tilt_z':-22.5,'render':'entity_translucent; depth-test with ordinary scene lighting','orbit_cross_section_px':.205,'suggested_motion':{'bob_amplitude_px':.55,'bob_seconds':2.6,'orbit_nod_degrees':9,'trigger':'escorting'}},'item_overlay':'convert_table:textures/item/optics/intuitus_oguna_aperture.png','overlay_composite':'Center a square of side min(viewWidth,viewHeight); fill its exterior with the corner color; keep the optical centre alpha-zero.'})
def tooltip(res):
    # Vanilla's styling margin is 12px; frame decoration lives within it, leaving text interior clean.
    for isframe in [False,True]:
        im=Image.new('RGBA',(32,32));g=ImageDraw.Draw(im)
        if not isframe:
            g.rounded_rectangle((2,2,29,29),radius=3,fill=(21,26,33,249))
            g.rectangle((4,4,27,27),fill=(27,33,41,251))
        else:
            # Deposit only a broken silver arris; long spans tile as a 1-px even reflection.
            g.line((7,2,24,2),fill=(130,148,157,208));g.line((7,29,24,29),fill=(85,102,113,208))
            g.line((2,7,2,24),fill=(113,131,140,216));g.line((29,7,29,24),fill=(87,104,115,216))
            quarter={(2,6):(95,112,124,239),(3,5):(142,158,166,255),(4,4):(191,203,205,255),(5,3):(119,139,149,255),(6,2):(158,177,183,239),(2,3):(61,78,86,255),(3,2):(93,108,118,245),(5,5):(91,113,117,240),(6,5):(155,176,176,238),(5,6):(112,140,143,226),(7,4):(104,132,131,180),(4,7):(104,132,131,180)}
            for a in (0,1):
                for b in (0,1):
                    for (x,y),color in quarter.items(): im.putpixel((31-x if a else x,31-y if b else y),color)
        name=STYLE+('_frame' if isframe else '_background')+'.png'; p=res/'textures/gui/sprites/tooltip'/name;png(p,im);js(p.with_suffix('.png.mcmeta'),{'gui':{'scaling':{'type':'nine_slice','width':32,'height':32,'border':9,'stretch_inner':True}}})
def optic(res):
    # Pixel-aligned concentric aperture with sparse optical register marks; the usable field is transparent.
    s=128; im=Image.new('RGBA',(s,s));cx=cy=(s-1)/2
    for y in range(s):
        for x in range(s):
            r=math.hypot(x-cx,y-cy); v=None
            if r>63: v=(15,19,24,244)
            elif r>61.7:v=(38,47,55,234)
            elif r>60.5:v=(100,116,125,216)
            elif r>59.6:v=(72,98,100,183)
            elif r>57.3:v=(27,36,45,96)
            if 54<r<=58 and (x==64 or y==64):v=(176,194,200,145)
            if v:im.putpixel((x,y),v)
    png(res/'textures/item/optics/intuitus_oguna_aperture.png',im)
# Each tuple is an eight-pixel sprite cut from the same fixed origin, not unrelated variants.
# Shape deforms along motion: flakes fold, glints cross, the tail sheds cohesive beads.
NEW={
'cinder_drift':(['#373238','#615451','#8b7770','#aa9481'],[
(2,1,['.10.','2320','.210','..0.']),(1,2,['.10.','132.','.210','..0.']),(2,3,['.2..','130.','.10.']),(3,3,['.2.','130','...'])]),
'golden_ascent':(['#796344','#a38550','#c8a767','#edd59b'],[
(2,2,['..0.','.21.','231.','.10.']),(2,1,['...0','..21','.232','..10']),(2,1,['..1.','.232','..10']),(3,1,['.2.','031','.1.'])]),
'indigo_still':(['#49495e','#676784','#8c91ad','#bbc6d1'],[
(1,2,['.11...','023210','..011.']),(1,2,['..1...','.02321','...10.']),(2,2,['.21.','0321','..0.']),(2,3,['.12.','032.'])]),
'harvest_glint':(['#706d50','#95996c','#c4c79a','#e3dfb7'],[
(2,2,['..1.','.232','012.']),(1,1,['...1..','...21.','012321','...10.','...0..']),(2,2,['..1.','.232','..10']),(2,3,['..2.','.130'])]),
'silver_trail':(['#506874','#819caa','#b0c7cc','#dce5e2'],[
(1,1,['....23','...112','..01..','.0....']),(1,1,['....13','...21.','.01...','0.....']),(2,2,['...3','..12','.01.','0...']),(2,2,['..13','...2','.0..'])])}
def lumin(c):return sum(k*v for k,v in zip((.2126,.7152,.0722),rgb(c)))
def legacy_sprites(group):
    """Retain the original geometry. Promote a single duplicate shade when needed.
    Only an under-four-texel last frame has to acquire one extra silhouette pixel."""
    shades=sorted({c for f in group for c in f['colors']}, key=lumin)
    if len(shades)==3:shades.append('#acbf95') # willow's one warmer glancing facet
    assert len(shades)==4
    out=[]
    for f in group:
        coords={(x,y):shades.index(f['colors'][int(c)]) for y,row in enumerate(f['rows']) for x,c in enumerate(row) if c!='.'}
        for v in sorted(set(range(4))-set(coords.values())):
            cnt={i:list(coords.values()).count(i) for i in range(4)}
            choices=[(p,i) for p,i in coords.items() if cnt[i]>1]
            if choices:
                p,i=min(choices,key=lambda pi:(abs(pi[1]-v),-sum(q in coords for q in ((pi[0][0],pi[0][1]-1),(pi[0][0]-1,pi[0][1]),(pi[0][0]+1,pi[0][1]),(pi[0][0],pi[0][1]+1))),pi[0][1],pi[0][0]))
            else:
                x,y=max(coords,key=lambda p:(coords[p],-p[1]));p=next(q for q in ((x-1,y),(x,y+1),(x,y-1),(x+1,y)) if q not in coords and all(0<=a<8 for a in q))
            coords[p]=v
        out.append(coords)
    return shades,out
def particles(res,art,manifest):
    source=json.loads((HERE/'legacy-particles.json').read_text()); bank={k:legacy_sprites(v) for k,v in source['groups'].items()}
    for k,(shades,frames) in NEW.items():
        bank[k]=shades,[{(x+ox,y+oy):int(c) for y,row in enumerate(rows) for x,c in enumerate(row) if c!='.'} for ox,oy,rows in frames]
    m={}
    for k,(shades,frames) in bank.items():
        ids=[]
        for i,frame in enumerate(frames):
            assert set(frame.values())=={0,1,2,3} and all(0<=a<8 for xy in frame for a in xy),k
            im=Image.new('RGBA',(8,8)); name=f'{k}_{i}'
            for xy,v in frame.items():im.putpixel(xy,rgb(shades[v])+(255,))
            png(res/'textures/particle'/(name+'.png'),im);ids.append(f'{NS}:{name}')
        js(res/'particles'/(k+'.json'),{'textures':ids});m[k]={'frames':len(ids),'palette':shades,'source':('original' if k in NEW else source['commit'])}
    manifest['particles']=m
def bbmodel(res,art,n):
    import base64,uuid
    uid=lambda a:str(uuid.uuid5(uuid.NAMESPACE_URL,'https://github.com/GYPp1us/ConvertTable/items-vfx/'+n+'/'+a))
    src=json.loads((res/'models/item'/(n+'.json')).read_text());tex=src['textures']['atlas'].split(':')[1]+'.png'
    elements=[];groups={}
    for e in src['elements']:
        eid=uid(e['name']);grp=('orbit' if e['name'].startswith('orbit_') else 'body') if n==SPIRIT else 'assembly'
        groups.setdefault(grp,[]).append(eid)
        q=dict(name=e['name'],uuid=eid,**{'from':e['from'],'to':e['to']},autouv=0,box_uv=False,type='cube',origin=[8,8,8],color=4 if grp=='orbit' else 0,faces={k:dict(texture=0,uv=v['uv'],**({'rotation':v['rotation']} if 'rotation' in v else {})) for k,v in e['faces'].items()})
        if 'rotation' in e:
            rot=e['rotation'];q['origin']=rot['origin'];q['rotation']=[rot['angle'] if i==rot['axis'] else 0 for i in 'xyz']
        elements.append(q)
    name=Path(tex).name
    js(art/'blockbench'/(n+'.bbmodel'),{'meta':{'format_version':'4.10','model_format':'java_block','box_uv':False},'name':n,'model_identifier':n,'visible_box':[1,2,1], 'resolution':{'width':16,'height':16},'elements':elements,'outliner':[{'name':nm,'uuid':uid('bone/'+nm),'origin':[8,8,8],'children':children} for nm,children in groups.items()], 'textures':[{'uuid':uid('texture'),'name':name,'id':'atlas','source':'data:image/png;base64,'+base64.b64encode((res/'textures'/tex).read_bytes()).decode(),'width':16,'height':16,'uv_width':16,'uv_height':16,'mode':'bitmap','visible':True}],'display':src.get('display',{})})
def generate(root):
    res=root/BASE;art=root/'art-src/items-vfx';manifest={'format_version':1,'namespace':NS}
    native(res,art,manifest);tooltip(res);optic(res);particles(res,art,manifest)
    for n in [STAFF+'_in_hand',LENS+'_in_hand',SPIRIT]:bbmodel(res,art,n)
    # Existing registry name (unwrought_facet) differs from the natural-language proposal's label.
    manifest['tooltip_binding']={'component':'minecraft:tooltip_style','value':'convert_table:'+STYLE,'registry_ids':[
        'limen_buvega',STAFF,SPIRIT,'origo_bjorda','litura_andasa',LENS,'lux_liosa','recessus_flota',
        'vallum_herma','venatus_vidima',SCROLL,'boughbound_reverie','stillwater_palimpsest','unbroken_cognizance','unwrought_facet'],
        'legacy_title_alias':{'the_unwrought_facet':'unwrought_facet'},'legacy_registry_unchanged':True}
    js(art/'bindings'/'vfx.json',manifest)
    return res,art
def makepack(res,art,dst):
    # Only our runtime files enter the resource pack; never include source, installed mods or siblings.
    owned={}
    for n in (STAFF,LENS,SCROLL,SPIRIT):
        j=art/'bindings/items'/(n+'.json');owned[f'assets/{NS}/items/{n}.json']=j.read_bytes()
    manifest=json.loads((art/'bindings/vfx.json').read_text())
    # An explicit allowlist prevents a neighbouring pack or a future dust/GUI asset from leaking in.
    files={f'models/item/{n}.json' for n in (STAFF,LENS,SCROLL,STAFF+'_in_hand',LENS+'_in_hand',SPIRIT,SPIRIT+'_body',SPIRIT+'_orbit')}
    for layer in ['item/'+n for n in (STAFF,LENS,SCROLL,'frost_hand_material')]+['entity/'+SPIRIT]:
        files.update('textures/'+layer+s+'.png' for s in ('','_s','_n'))
    for variant in ('frame','background'):
        files.update(f'textures/gui/sprites/tooltip/{STYLE}_{variant}.png'+s for s in ('','.mcmeta'))
    files.add('textures/item/optics/intuitus_oguna_aperture.png')
    for id,meta in manifest['particles'].items():
        files.add('particles/'+id+'.json')
        files.update(f'textures/particle/{id}_{i}.png' for i in range(meta['frames']))
    for rel in sorted(files):owned[f'assets/{NS}/{rel}']=(res/rel).read_bytes()
    # 26.4 and 26.4.1 use this resource format; see evidence record.
    owned['pack.mcmeta']=json.dumps({'pack':{'description':'Frost • portable art preview','min_format':[104,0],'max_format':[104,0]}}).encode()
    dst.parent.mkdir(parents=True,exist_ok=True)
    with zipfile.ZipFile(dst,'w') as z:
        for name,b in sorted(owned.items()):
            info=zipfile.ZipInfo(name,(2026,1,1,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;info.external_attr=0o100644<<16;z.writestr(info,b)
if __name__=='__main__':
    ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('--root',type=Path,default=DEFAULT_ROOT);ap.add_argument('--pack',type=Path)
    a=ap.parse_args();res,art=generate(a.root.resolve())
    if a.pack:makepack(res,art,a.pack.resolve())

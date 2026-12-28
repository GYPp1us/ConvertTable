"""Three off-screen Minecraft-scale landscape studies for the GUI proofs.

blender -b -P art-src/ui/field_scene.py -- --blocks /checkout/of/feat/art-blocks-and-stelae --out /target
Reuses the exact public BLK face/UV/material importer, not a screenshot plate.
"""
import argparse,hashlib,math,random,runpy,sys
from pathlib import Path
import bpy
from mathutils import Vector
p=argparse.ArgumentParser();p.add_argument('--blocks',type=Path,required=True);p.add_argument('--out',type=Path,required=True);p.add_argument('--survey-only',action='store_true');p.add_argument('--client',type=Path)
a=p.parse_args(sys.argv[sys.argv.index('--')+1:]);out=a.out.resolve();out.mkdir(parents=True,exist_ok=True)
repo=Path(__file__).resolve().parents[2];sr=a.blocks.resolve();importer=sr/'art-src/blocks/render_blender.py'
if hashlib.sha256(importer.read_bytes()).hexdigest()!='b1ea2b457de728d36ced28918c4705a9800d714a61b4077e0294ead05ea1b18d':raise SystemExit('BLK face importer does not match frozen art')
sys.argv=['blender','--','--repo',str(sr),'--legacy-repo',str(repo),'--out',str(out),'--only','load-only','--threads','3']
ns=runpy.run_path(str(importer));sc=ns['sc'];cam=ns['cam'];mesh=ns['mesh'];sky=ns['sky'];track=ns['track']
ar=sr/'src/main/resources/assets/convert_table'; old=repo/'src/main/resources/assets/convert_table'
def asset(f,x,y,rotation=0):
    path=(old/'models/block/black_gold.json') if f=='legacy' else ar/'models/block/frost'/(f+'.json')
    if f=='venatus_vidima/working':
        path=repo/'docs/frost-v05/reviews/art-assets/evidence/vene-sample-display/working.json'
    ob=mesh(path,old if f=='legacy' else ar);ob.location=(x,y,0);ob.rotation_euler[2]=math.radians(rotation);return ob
asset('legacy',-2.5,-.7);asset('limen_buvega/ready',-.25,-.6);asset('origo_bjorda/stable',2.1,-.8)
asset('venatus_vidima/working',4.15,-1);asset('arcanum_valama/open',-1,1.1,-18);asset('lux_liosa/on',-3.75,1)
asset('vallum_herma/active',4.5,1.3);asset('recessus_flota/frozen',1.4,1.4)
# Chunk mesh. One atlas-free material per exposed stratum. The tiling and objects
# are wholly generated for the contact sheet, not a copied game world or shader.
mats=[]
for name,cols in [
 ('snow',[(.76,.83,.87),(.695,.765,.815),(.84,.885,.893),(.715,.78,.80)]),
 ('rock',[(.31,.34,.37),(.235,.275,.30),(.35,.37,.38),(.29,.31,.32)]),
 ('turf',[(.35,.39,.32),(.31,.35,.295),(.41,.43,.345),(.255,.29,.25)]),
 ('lichen',[(.465,.45,.36),(.40,.41,.32),(.53,.51,.42),(.43,.415,.355)]),
 ('wood',[(.255,.19,.125),(.225,.165,.105),(.31,.23,.155),(.28,.19,.13)]),
 ('needles',[(.125,.235,.19),(.14,.26,.22),(.17,.27,.23),(.15,.23,.195)])]:
    m=bpy.data.materials.new(name);m.use_nodes=True;tree=m.node_tree;bs=tree.nodes['Principled BSDF']
    im=bpy.data.images.new('field_'+name,16,16,alpha=True);rng=random.Random(name);values=[]
    for yy in range(16):
        for xx in range(16):
            v=rng.random();i=0 if v<.68 else 1 if v<.81 else 2 if v<.94 else 3
            values.extend((*cols[i],1))
    im.pixels[:]=values;im.pack();tex=tree.nodes.new('ShaderNodeTexImage');tex.image=im;tex.interpolation='Closest';tex.extension='REPEAT'
    tree.links.new(tex.outputs['Color'],bs.inputs['Base Color']);bs.inputs['Roughness'].default_value=.88;mats.append(m)
verts=[];faces=[];uvs=[];mi=[]
def face(q,k,uv=((0,0),(1,0),(1,1),(0,1))):
    n=len(verts);verts.extend(q);faces.append((n,n+1,n+2,n+3));uvs.extend(uv);mi.append(k)
def cube(x,y,z,w,d,h,k,top=None):
    a,b,c=x+w,y+d,z+h
    face([(x,y,c),(a,y,c),(a,b,c),(x,b,c)],k if top is None else top)
    face([(x,y,z),(a,y,z),(a,y,c),(x,y,c)],k)
    face([(a,y,z),(a,b,z),(a,b,c),(a,y,c)],k)
    face([(a,b,z),(x,b,z),(x,b,c),(a,b,c)],k)
    face([(x,b,z),(x,y,z),(x,y,c),(x,b,c)],k)
def height(x,y):
    if a.survey_only and -11<=x<=11 and -7<=y<=6:return 0
    if -6<=x<=6 and -3<=y<=4:return 0
    if y<-5:
        ridge=max(0,1-abs(y+16)/11)
        h=(4+4.4*(.5+.5*math.sin(.39*x))**2+.9*math.sin(.94*x+.33*y)+1.2*math.cos(.27*x+.69*y))*ridge
        return math.floor(h*2)/2
    return math.floor((.55*math.sin(x*.39+y*.21)+.5*math.sin(y*.6)-.75)*2)/2
for y in range(-29,11):
    for x in range(-23,24):
        h=height(x,y);wh=abs(x-2)<6 and -3<=y<=2
        grass=wh and (math.sin(2*x+y*1.8)>.6 or (y<0 and abs(x)<4))
        top=2 if grass else (1 if y<-6 and math.sin(x*2+y)>.68 and h>2 else 0)
        if -4<=x<=4 and y in (-1,0):top=3
        cube(x,y,h-2.2,1,1,2.2,1,top)
rng=random.Random(61)
for x,y in [(-7,2),(-9,-1),(-12,-3),(-5,-5),(6,-5),(9,1),(12,-3),(-14,-9),(12,-10),(8,-10),(-8,-9),(-17,-6),(16,-4),(-15,3)]:
    z=height(x,y);h=rng.uniform(2,4);cube(x+.39,y+.39,z,.23,.23,h*.84,4)
    for j in range(4):
        w=h*(.39-j*.075);zz=z+h*(.24+j*.20);cube(x+.5-w/2,y+.5-w/2,zz,w,w,h*.23,5,0)
me=bpy.data.meshes.new('Field terrain');me.from_pydata(verts,[],faces);me.update();uv=me.uv_layers.new(name='block')
for i,v in enumerate(uvs):uv.data[i].uv=v
for m in mats:me.materials.append(m)
for pa,mat in zip(me.polygons,mi):pa.material_index=mat
bpy.context.collection.objects.link(bpy.data.objects.new('Snow shelf',me))
sc.cycles.samples=44;sc.cycles.use_denoising=False;sc.cycles.max_bounces=3;sc.cycles.adaptive_threshold=.035
sc.render.resolution_x=880;sc.render.resolution_y=500;sc.render.film_transparent=False
sc.view_settings.view_transform='AgX'
if a.survey_only:
    sys.path.insert(0,str(Path(__file__).resolve().parent))
    from survey_scene import survey
    survey(sc,cam,track,ns,mats,out,a.client)
    raise SystemExit(0)
sun=bpy.data.lights.new('Winter sun','SUN');so=bpy.data.objects.new('Winter sun',sun);sc.collection.objects.link(so);sun.angle=math.radians(6)
for key,loc,target,energy,col,world in [
 ('day',(3.9,6.7,3.6),(.4,-1,.92),2.3,(1,.88,.7),(.49,.66,.83)),
 ('night',(-3.6,6.5,3.35),(.35,-1.15,1),.46,(.50,.67,1),(.065,.105,.21)),
 ('overlook',(6.4,4.1,5.6),(.5,-.3,.15),1.45,(1,.75,.51),(.35,.45,.59))]:
    ns['lights'](key=='night');sky.inputs[0].default_value=(*world,1);sky.inputs[1].default_value=.68 if key!='night' else .32
    sun.energy=energy;sun.color=col;so.rotation_euler=(.45,-.65,-.35) if key!='night' else (.72,.51,-.75)
    cam.data.type='PERSP';cam.data.lens=30 if key!='overlook' else 33;cam.location=Vector(target)+(Vector(loc)-Vector(target))*1.20;track(cam,target)
    sc.render.filepath=str(out/(key+'.png'));bpy.ops.render.render(write_still=True)
sys.path.insert(0,str(Path(__file__).resolve().parent))
from clean_png import clean
for n in ('day','night','overlook'):clean(out/(n+'.png'))
print('FIELD_SCENES_OK 3')

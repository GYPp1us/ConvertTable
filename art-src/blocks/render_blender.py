"""Offscreen source-faithful Java face loader for Blender 4.3 Cycles, CLI after --."""
import argparse,json,math,os,sys
from pathlib import Path
import bpy
from mathutils import Vector
P=argparse.ArgumentParser()
P.add_argument('--repo',type=Path,required=True);P.add_argument('--legacy-repo',type=Path);P.add_argument('--out',type=Path,required=True)
P.add_argument('--rotation-studies',action='store_true');P.add_argument('--quick',action='store_true');P.add_argument('--only',default='');P.add_argument('--threads',type=int,default=4)
P.add_argument('--proof-samples',type=Path);arg=P.parse_args(sys.argv[sys.argv.index('--')+1:]);arg.out.mkdir(parents=True,exist_ok=True)
assets=arg.repo/'src/main/resources/assets/convert_table'
r_old=(arg.legacy_repo or arg.repo)/'src/main/resources/assets/convert_table'
bpy.ops.wm.read_factory_settings(use_empty=True)
sc=bpy.context.scene;sc.render.engine='CYCLES';sc.cycles.device='CPU'
sc.cycles.samples=12 if arg.quick else 72;sc.cycles.use_denoising=False;sc.cycles.adaptive_threshold=.02;sc.cycles.max_bounces=4;sc.cycles.transparent_max_bounces=2
sc.render.threads_mode='FIXED';sc.render.threads=arg.threads
sc.render.resolution_x=320 if arg.quick else 520;sc.render.resolution_y=sc.render.resolution_x;sc.render.resolution_percentage=100
sc.render.film_transparent=True;sc.render.image_settings.file_format='PNG';sc.render.image_settings.color_mode='RGBA';sc.render.image_settings.color_depth='8'
sc.view_settings.view_transform='AgX'
sc.world=bpy.data.worlds.new('Sky');sc.world.use_nodes=True;sky=sc.world.node_tree.nodes.get('Background')
camera=bpy.data.cameras.new("Study camera");cam=bpy.data.objects.new("Study camera",camera);sc.collection.objects.link(cam);sc.camera=cam;camera.type='ORTHO'
def track(obj,where):obj.rotation_euler=(Vector(where)-obj.location).to_track_quat('-Z','Y').to_euler()
def area(name,pos,size):
    light=bpy.data.lights.new(name,'AREA');light.shape='DISK';light.size=size
    obj=bpy.data.objects.new(name,light);sc.collection.objects.link(obj);obj.location=pos;track(obj,(0,0,.45));return light
key=area('Window',(-2,1.6,3.6),2.4);fill=area('Bounce',(2.4,2.8,1.7),3.4);rim=area('Snow light',(1,-2.4,2.4),2.1)
def lights(night):
    if night:
        sky.inputs[0].default_value=(.31,.42,.63,1);sky.inputs[1].default_value=.37
        key.color=(.59,.74,1);key.energy=22;fill.color=(.75,.72,.74);fill.energy=11;rim.color=(.59,.76,1);rim.energy=34
    else:
        sky.inputs[0].default_value=(.77,.83,.91,1);sky.inputs[1].default_value=.38
        key.color=(1,.88,.72);key.energy=130;fill.color=(.86,.93,1);fill.energy=55;rim.color=(.87,.94,1);rim.energy=95
def rgbim(path,data=False):
    image=bpy.data.images.load(str(path),check_existing=True)
    image.alpha_mode='CHANNEL_PACKED'
    if data:image.colorspace_settings.name='Non-Color'
    return image
mats={}
def material(ref,repo):
    path=repo/'textures'/(ref.split(':',1)[-1]+'.png');k=str(path)
    if k in mats:return mats[k]
    assert path.is_file(),path
    mat=bpy.data.materials.new(ref);mat.use_nodes=True;nt=mat.node_tree;ns=nt.nodes;ln=nt.links.new;bs=ns.get('Principled BSDF')
    def tex(p,data):
        t=ns.new('ShaderNodeTexImage');t.image=rgbim(p,data);t.interpolation='Closest';t.extension='EXTEND';return t
    def op(sym,a,b):
        node=ns.new('ShaderNodeMath');node.operation=sym
        for i,v in enumerate((a,b)):
            if isinstance(v,(float,int)):node.inputs[i].default_value=v
            else:ln(v,node.inputs[i])
        return node.outputs[0]
    def separate(rgb):
        node=ns.new('ShaderNodeSeparateColor');ln(rgb,node.inputs[0]);return node.outputs
    image=tex(path,False);ln(image.outputs['Color'],bs.inputs['Base Color'])
    normal=path.with_name(path.stem+'_n.png')
    if normal.exists():
        t=tex(normal,True);r,g,b=separate(t.outputs['Color'])[:3]
        # Reconstruct Z; LabPBR B stores AO, not the blue normal component.
        x=op('SUBTRACT',op('MULTIPLY',r,2),1);y=op('SUBTRACT',op('MULTIPLY',g,2),1)
        total=op('ADD',op('MULTIPLY',x,x),op('MULTIPLY',y,y));z2=op('MAXIMUM',op('SUBTRACT',1,total),.00001)
        z=op('ADD',op('MULTIPLY',op('POWER',z2,.5),.5),.5)
        c=ns.new('ShaderNodeCombineColor');ln(r,c.inputs[0]);ln(op('SUBTRACT',1,g),c.inputs[1]);ln(z,c.inputs[2]);n=ns.new('ShaderNodeNormalMap');ln(c.outputs[0],n.inputs['Color']);n.inputs['Strength'].default_value=.66;ln(n.outputs[0],bs.inputs['Normal'])
        mix=ns.new('ShaderNodeMixRGB');mix.blend_type='MULTIPLY';mix.inputs[0].default_value=.8;ln(image.outputs['Color'],mix.inputs[1]);ln(b,mix.inputs[2]);ln(mix.outputs[0],bs.inputs['Base Color'])
    spec=path.with_name(path.stem+'_s.png')
    if spec.exists():
        t=tex(spec,True);r,g,_=separate(t.outputs['Color'])[:3]
        ln(op('SUBTRACT',1,r),bs.inputs['Roughness']);ln(op('GREATER_THAN',g,229/255),bs.inputs['Metallic'])
        ln(image.outputs['Color'],bs.inputs['Emission Color'])
        # A=255 in old compatibility maps denotes no emission under LabPBR 1.3.
        e=op('MULTIPLY',t.outputs['Alpha'],op('LESS_THAN',t.outputs['Alpha'],254.5/255));ln(op('MULTIPLY',e,1.1),bs.inputs['Emission Strength'])
    mats[k]=mat;return mat
def corners(face,lo,hi):
    x,y,z=lo;X,Y,Z=hi
    return {"north":[(X,Y,z),(x,Y,z),(x,y,z),(X,y,z)],"south":[(x,Y,Z),(X,Y,Z),(X,y,Z),(x,y,Z)],
            "east":[(X,Y,Z),(X,Y,z),(X,y,z),(X,y,Z)],"west":[(x,Y,z),(x,Y,Z),(x,y,Z),(x,y,z)],
            "up":[(x,Y,z),(X,Y,z),(X,Y,Z),(x,Y,Z)],"down":[(x,y,Z),(X,y,Z),(X,y,z),(x,y,z)]}[face]
def mesh(path,repo):
    d=json.loads(path.read_text());vertices=[];faces=[];uvs=[];mid=[];materials=[];slots={}
    tex=d['textures']
    for e in d['elements']:
        assert not e.get('rotation',{}).get('angle',0),"Renderer expected axial public models"
        lo=e['from'];hi=e['to']
        for f,face in e['faces'].items():
            ref=face['texture']
            while ref.startswith('#'):ref=tex[ref[1:]]
            if ref not in slots:
                slots[ref]=len(materials);materials.append(material(ref,repo))
            mid.append(slots[ref]);pts=corners(f,lo,hi)
            u,v,U,V=face['uv']; uv=[(u,v),(U,v),(U,V),(u,V)]
            rot=face.get('rotation',0)//90;uv=uv[(-rot)%4:]+uv[:(-rot)%4] if rot else uv
            offset=len(vertices)
            # Inputs above are UV clockwise viewed externally (inward winding). Reverse once.
            for a,b,c in reversed(pts):vertices.append(((a-8)/16,(8-c)/16,b/16))
            uvs.extend([(a/16,1-b/16) for a,b in reversed(uv)]);faces.append((offset,offset+1,offset+2,offset+3))
    me=bpy.data.meshes.new(path.stem);me.from_pydata(vertices,[],faces);me.update();uv=me.uv_layers.new(name='Atlas')
    for i,(u,v) in enumerate(uvs):uv.data[i].uv=(u,v)
    for m in materials:me.materials.append(m)
    for p,idx in zip(me.polygons,mid):p.material_index=idx
    obj=bpy.data.objects.new(path.stem,me);sc.collection.objects.link(obj);return obj
def aim(angle,mid,scale):
    a,el=angle;az=math.radians(a);e=math.radians(el);d=4
    cam.location=(mid[0]+d*math.sin(az)*math.cos(e),mid[1]+d*math.cos(az)*math.cos(e),mid[2]+d*math.sin(e));track(cam,mid);camera.ortho_scale=scale
REP={"limen_buvega":"ready","origo_bjorda":"expanding_cold","litura_andasa":"0","lux_liosa":"on","recessus_flota":"frozen","vallum_herma":"active","venatus_vidima":"working","arcanum_valama":"open"}
front=(32,27);rear=(-149,37);night_side=(-34,23)
def shot(stem,view,angle,night,mid,scale):
    path=arg.out/(stem+'--'+view+'.png')
    if path.exists():return
    lights(night);aim(angle,mid,scale);sc.render.filepath=str(path);bpy.ops.render.render(write_still=True)
root=assets/'models/block/frost'
def proof_model(path):
    path=Path(path)
    if arg.proof_samples and path.parent.name=='venatus_vidima' and path.stem in ('working','paused'):
        return arg.proof_samples.resolve()/path.name
    return path
if arg.rotation_studies:
    # Blockstate y increases clockwise viewed from above; front (-Z) turns east.
    for family,mode in (('arcanum_valama','open'),('venatus_vidima','working'),('litura_andasa','weighted')):
        for i,facing in enumerate(('north','east','south','west')):
            k=str(i) if mode=='weighted' else mode
            ob=mesh(proof_model(root/family/(k+'.json')),assets);ob.rotation_euler[2]=-i*math.pi/2
            h={'arcanum_valama':2,'venatus_vidima':20,'litura_andasa':16}[family]/16
            shot('turn--'+family,facing,(32,46) if h<.2 else front,False,(0,0,h*.5),1.75 if h>1 else 1.58)
            bpy.data.objects.remove(ob,do_unlink=True)
    raise SystemExit(0)
for name,rep in REP.items():
    if arg.only and name not in arg.only.split(','):continue
    for path in sorted((root/name).glob('*.json')):
        name2=path.stem;stem=name+'--'+name2;obj=mesh(proof_model(path),assets)
        h={'limen_buvega':14,'litura_andasa':16,'origo_bjorda':16,'lux_liosa':3,'recessus_flota':3,'vallum_herma':16,'venatus_vidima':20,'arcanum_valama':2}[name]/16
        mid=(0,0,h*.5);scale=1.66 if h>=.8 else 1.42
        if name=='venatus_vidima':scale=1.76
        angle=(31,48) if name in ('arcanum_valama','lux_liosa','recessus_flota') else front
        for v,n,a in [('day',0,angle),('night',1,angle)]:shot(stem,v,a,n,mid,scale)
        if name2==rep:
            shot(stem,'rear',rear,0,mid,scale)
            shot(stem,'rake',night_side if h>.6 else (7,76),1,mid,scale)
        bpy.data.objects.remove(obj,do_unlink=True)
if not arg.only or 'legacy' in arg.only:
    oldpath=r_old/'models/block/black_gold.json'
    if oldpath.exists():
        ob=mesh(oldpath,r_old)
        for v,n in [('day',0),('night',1)]:shot('black_gold--base',v,front,n,(0,0,.47),1.66)
        # True copresent triple at identical metre per block, camera/light and ground plane.
        left=ob;left.location=(-1.26,0,0)
        right=mesh(root/'limen_buvega/ready.json',assets);center=mesh(root/'origo_bjorda/stable.json',assets);center.location=(1.26,0,0)
        sc.render.resolution_x=1600 if not arg.quick else 800;sc.render.resolution_y=720 if not arg.quick else 360
        for v,n in [('day',0),('night',1)]:shot('three-works--study',v,(12,25),n,(0,0,.48),4.02)

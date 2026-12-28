"""Offscreen proof plates from the actual resource JSON and PNGs, using CPU Cycles.
blender -b -noaudio -t 4 --python art-src/items-vfx/render.py -- --base <checkout> --out <dir>
The old black-gold model is loaded from --base unchanged; no screenshots or prepainted props.
"""
import sys,os,argparse,math,json
from pathlib import Path
import bpy
from mathutils import Vector,Matrix
import numpy as np

P=argparse.ArgumentParser()
P.add_argument('--root',type=Path,default=Path(__file__).resolve().parents[2]);P.add_argument('--base',type=Path);P.add_argument('--out',type=Path,required=True);P.add_argument('--only',nargs='+'); P.add_argument('--width',type=int,default=1120);P.add_argument('--samples',type=int,default=20);P.add_argument('--receipt',type=Path);P.add_argument('--noise-limit',type=float,default=.045)
A=P.parse_args(sys.argv[sys.argv.index('--')+1:]);R=Path('src/main/resources/assets/convert_table');res=A.root.resolve()/R;base=(A.base or A.root).resolve()/R;out=A.out.resolve();out.mkdir(parents=True,exist_ok=True)
sources={};frames={}
def recorded(p):
    import hashlib
    sources[str(p.relative_to(res if p.is_relative_to(res) else base))]=hashlib.sha256(p.read_bytes()).hexdigest()
    return p
def lin(v):return tuple(((k/255/12.92) if k/255<.04045 else ((k/255+.055)/1.055)**2.4) for k in v)
def node(nt,kind):return nt.nodes.new(kind)
def val(nt,kind,arg,x,y=None):
    q=node(nt,'ShaderNodeMath');q.operation=kind
    for i,z in enumerate([x,y]):
        if z is None:continue
        if isinstance(z,(float,int)):q.inputs[i].default_value=z
        else:nt.links.new(z,q.inputs[i])
    return q.outputs[0]
def texture(nt,p,data=False):
    recorded(p)
    img=bpy.data.images.load(str(p),check_existing=True);img.colorspace_settings.name='Non-Color' if data else 'sRGB';img.alpha_mode='CHANNEL_PACKED' if data else 'STRAIGHT'
    n=node(nt,'ShaderNodeTexImage');n.image=img;n.interpolation='Closest';n.extension='CLIP';return n
def material(tex,folder):
    p=folder/'textures'/(tex.split(':')[-1]+'.png');key=str(p)
    if key in materials:return materials[key]
    m=bpy.data.materials.new(tex);m.use_nodes=True;nt=m.node_tree;nt.nodes.clear()
    bs=node(nt,'ShaderNodeBsdfPrincipled');bs.inputs['Roughness'].default_value=.63
    texnode=texture(nt,p);nt.links.new(texnode.outputs['Color'],bs.inputs['Base Color'])
    spec=p.with_stem(p.stem+'_s');normal=p.with_stem(p.stem+'_n')
    if spec.exists():
        s=texture(nt,spec,True)
        sep=node(nt,'ShaderNodeSeparateColor');nt.links.new(s.outputs['Color'],sep.inputs[0])
        nt.links.new(val(nt,'SUBTRACT',None,1,sep.outputs['Red']),bs.inputs['Roughness'])
        nt.links.new(val(nt,'GREATER_THAN',None,sep.outputs['Green'],.899),bs.inputs['Metallic'])
        # LabPBR alpha 255 is reserved. Assets of the older table can contain that sentinel.
        illum=val(nt,'MULTIPLY',None,s.outputs['Alpha'],val(nt,'LESS_THAN',None,s.outputs['Alpha'],.9985))
        nt.links.new(val(nt,'MULTIPLY',None,illum,.67),bs.inputs['Emission Strength']);nt.links.new(texnode.outputs['Color'],bs.inputs['Emission Color'])
    # Shader inputs use top-down LabPBR normals; Blender's tangent-space input is Y-up.
    if normal.exists():
        nn=texture(nt,normal,True);sep=node(nt,'ShaderNodeSeparateColor');nt.links.new(nn.outputs['Color'],sep.inputs[0])
        xx=val(nt,'MULTIPLY',None,val(nt,'SUBTRACT',None,sep.outputs['Red'],.5),2)
        yy=val(nt,'MULTIPLY',None,val(nt,'SUBTRACT',None,sep.outputs['Green'],.5),2)
        zz=val(nt,'SQRT',None,val(nt,'MAXIMUM',None,0,val(nt,'SUBTRACT',None,1,val(nt,'ADD',None,val(nt,'MULTIPLY',None,xx,xx),val(nt,'MULTIPLY',None,yy,yy)))))
        c=node(nt,'ShaderNodeCombineColor');nt.links.new(sep.outputs['Red'],c.inputs[0]);nt.links.new(val(nt,'SUBTRACT',None,1,sep.outputs['Green']),c.inputs[1]);nt.links.new(val(nt,'MULTIPLY',None,val(nt,'ADD',None,zz,1),.5),c.inputs[2]);nm=node(nt,'ShaderNodeNormalMap');nt.links.new(c.outputs[0],nm.inputs['Color']);nt.links.new(nm.outputs['Normal'],bs.inputs['Normal'])
    tr=node(nt,'ShaderNodeBsdfTransparent');mix=node(nt,'ShaderNodeMixShader');nt.links.new(texnode.outputs['Alpha'],mix.inputs[0]);nt.links.new(tr.outputs[0],mix.inputs[1]);nt.links.new(bs.outputs[0],mix.inputs[2]);o=node(nt,'ShaderNodeOutputMaterial');nt.links.new(mix.outputs[0],o.inputs['Surface'])
    materials[key]=m;return m
D=('north','east','south','west','up','down')
def facepts(e,k):
    x,y,z=e['from'];X,Y,Z=e['to']
    return {'north':[(X,Y,z),(X,y,z),(x,y,z),(x,Y,z)],'south':[(x,Y,Z),(x,y,Z),(X,y,Z),(X,Y,Z)],'east':[(X,Y,Z),(X,y,Z),(X,y,z),(X,Y,z)],'west':[(x,Y,z),(x,y,z),(x,y,Z),(x,Y,Z)],'up':[(x,Y,z),(x,Y,Z),(X,Y,Z),(X,Y,z)],'down':[(x,y,Z),(x,y,z),(X,y,z),(X,y,Z)]}[k]
def tobl(v):return ((v[0]-8)/16,-(v[2]-8)/16,v[1]/16)
def scene_model(path,pos=(0,0,0),rot=(0,0,0),sc=1):
    folder= res if path.is_relative_to(res) else base
    mod=json.loads(recorded(path).read_text());verts=[];faces=[];uvs=[];mats=[];indices=[];part=path.stem
    for e in mod['elements']:
        r=e.get('rotation');mx=None
        if r:
            ori=Vector(r['origin']);ang=math.radians(r['angle']);axis=r['axis'].upper();mx=Matrix.Rotation(ang,3,axis)
            if r.get('rescale'):mx=mx@Matrix.Diagonal(Vector(tuple(1 if a==axis else 1/math.cos(ang) for a in 'XYZ')))
        for side,f in e['faces'].items():
            t=f['texture']
            while t.startswith('#'):t=mod['textures'][t[1:]]
            mat=material(t,folder)
            if mat not in mats:mats.append(mat)
            pts=facepts(e,side);first=len(verts)
            if mx:pts=[ori+mx@(Vector(v)-ori) for v in pts]
            verts.extend(tobl(v) for v in pts)
            faces.append(tuple(range(first,first+4)));indices.append(mats.index(mat))
            u,v,U,V=f.get('uv',[0,0,16,16]);uv=[(u/16,1-v/16),(u/16,1-V/16),(U/16,1-V/16),(U/16,1-v/16)]
            # Rotate UVs clockwise in face-local screen coordinates.
            turns=(f.get('rotation',0)//90)%4;uv=uv[turns:]+uv[:turns];uvs.extend(uv)
    mesh=bpy.data.meshes.new(part);mesh.from_pydata(verts,[],faces);mesh.update()
    obj=bpy.data.objects.new(part,mesh);bpy.context.collection.objects.link(obj)
    for m in mats:mesh.materials.append(m)
    for poly,idx in zip(mesh.polygons,indices):poly.material_index=idx
    uv=mesh.uv_layers.new(name='Minecraft UV');uv.data.foreach_set('uv',np.asarray(uvs,dtype=np.float32).ravel())
    obj.location=pos;obj.rotation_euler=tuple(map(math.radians,rot));obj.scale=(sc,)*3;return obj
def plain(name,color,rough=.78):
    key=name
    if key in materials:return materials[key]
    m=bpy.data.materials.new(name);m.use_nodes=True;b=m.node_tree.nodes.get('Principled BSDF');b.inputs['Base Color'].default_value=lin(color)+(1,);b.inputs['Roughness'].default_value=rough;materials[key]=m;return m
def cube(name,ctr,dims,color,rot=(0,0,0)):
    bpy.ops.mesh.primitive_cube_add(size=1,location=ctr);o=bpy.context.object;o.name=name;o.dimensions=dims;o.rotation_euler=tuple(map(math.radians,rot));o.data.materials.append(plain(name+str(color),color));return o
def aim(o,pt):o.rotation_euler=(Vector(pt)-o.location).to_track_quat('-Z','Y').to_euler()
def light(name,pos,power,color,size,target):
    l=bpy.data.lights.new(name,'AREA');l.energy=power;l.color=color;l.shape='DISK';l.size=size;o=bpy.data.objects.new(name,l);bpy.context.collection.objects.link(o);o.location=pos;aim(o,target)
def camera(pos,target,span,pers=False):
    bpy.ops.object.camera_add(location=pos);o=bpy.context.object;bpy.context.scene.camera=o;aim(o,target);o.data.type='PERSP' if pers else 'ORTHO';o.data.ortho_scale=span;o.data.lens=span if pers else 50;o.data.clip_start=.015
def lights(night=False):
    t=(0,0,.55);light('softbox',(-3.2,-3.4,5.3),125 if night else 550,(.47,.65,1.) if night else (1,.88,.73),3.5,t)
    light('silver_bounce',(4.5,-1.7,2.6),74 if night else 290,(.59,.76,1),3.4,t)
    light('rim',(1.6,2.4,4.1),145 if night else 460,(.44,.75,.95) if night else (1,.97,.9),2.2,t)
    w=bpy.context.scene.world;w.use_nodes=True;n=w.node_tree.nodes.get('Background');n.inputs[0].default_value=(.13,.19,.27,1) if night else (.55,.67,.85,1);n.inputs[1].default_value= .28 if night else .46
def setup(night=False):
    global materials
    bpy.ops.object.select_all(action='SELECT');bpy.ops.object.delete();bpy.data.orphans_purge(do_recursive=True)
    materials={};s=bpy.context.scene;s.render.engine='CYCLES';s.cycles.samples=A.samples;s.cycles.use_denoising=False;s.cycles.seed=17850;s.cycles.max_bounces=7;s.cycles.use_adaptive_sampling=True;s.cycles.adaptive_threshold=A.noise_limit;s.render.resolution_x=A.width;s.render.resolution_y=A.width*3//4;s.render.resolution_percentage=100;s.render.image_settings.file_format='PNG';s.render.image_settings.color_mode='RGB';s.view_settings.view_transform='AgX';lights(night)
    plane=cube('ground',(0,0,-.06),(200,200,.12),(43,53,66) if night else (148,155,156))
def render(k):
    s=bpy.context.scene;s.render.filepath=str(out/(k+'.png'))
    bpy.ops.render.render(write_still=True);frames[k]={'pixels':[s.render.resolution_x,s.render.resolution_y],'camera':s.camera.data.type,'lens':s.camera.data.lens,'samples':A.samples,'engine':'Blender Cycles CPU','file':k+'.png'}
m=lambda n:res/'models/item'/(n+'.json')
def hand(pos,angle=0):
    # Original neutral gloved player-scale proxy, actual cuboids in the same light, only for grip scale.
    x,y,z=pos
    ha=cube('cuff',(x+.152,y+.018,z-.24),(.255,.255,.36),(70,78,82),(-12,-17,angle))
    cube('palm',(x+.092,y+.046,z-.01),(.18,.23,.243),(113,105,97),(-6,-10,angle))
    cube('fingers',(x-.005,y-.051,z-.01),(.14,.105,.165),(133,119,103),(0,-2,angle))
    cube('thumb',(x+.098,y-.093,z+.085),(.10,.115,.08),(146,130,110),(0,-12,angle))
def build_scene(k):
    night=k=='spirit_moon';setup(night)
    if k=='family':
        scene_model(base/'models/block/black_gold.json',(-.92,.15,0),(0,0,8),1.)
        scene_model(m('quaestio_kytiai_in_hand'),(.045,-.04,.283),(0,-12,-5))
        scene_model(m('intuitus_oguna_in_hand'),(.65,-.2,-.045),(0,10,-30))
        scene_model(m('adventus_faeda'),(1.06,.10,.37),(4,-9,160))
        camera((2.2,-7.2,3.1),(0,0,.67),3.58)
    elif k.startswith('spirit_'):
        tilt=(6,-6,165) if k!='spirit_return' else (12,-14,36)
        scene_model(m('adventus_faeda'),(0,0,.14),tilt)
        camera((.52,-3,1.42),(0,0,.62),1.08)
    elif k in ('staff_hand','scope_hand'):
        tall=k=='staff_hand';name='quaestio_kytiai_in_hand' if tall else 'intuitus_oguna_in_hand';ry=-13 if tall else -19;rx=5 if tall else 30
        ob=scene_model(m(name),(0,0,.48),(rx,ry,13 if tall else -18))
        # Use the transformed shaft rather than placing the hand at a fixed plate coordinate.
        bpy.context.view_layer.update();v=ob.matrix_world@Vector((0,0,.43));hand(tuple(v))
        camera((.83,-2.4,1.35),(-.015,0,.99 if tall else 1.0),38 if tall else 64,True)
    else:raise ValueError(k)
    render(k)
for k in (A.only or ['family','staff_hand','scope_hand','spirit_sun','spirit_moon','spirit_return']):build_scene(k)
if A.receipt: A.receipt.write_text(json.dumps({'renderer':bpy.app.version_string,'adaptive_noise_threshold':A.noise_limit,'denoised':False,'frames':frames,'model_inputs_and_textures':sources},indent=2)+'\n')

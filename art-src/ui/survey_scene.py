"""True paired world cameras and projected observation lines, in Blender.
Both normal and wide optical views share the exact same physical world state.
The concrete seal wall uses an accepted BIO material and the original locally
installed Minecraft texture. Nothing here registers gameplay or fake blocks.
"""
import math,json,hashlib,io,zipfile
from pathlib import Path
from mathutils import Vector
from bpy_extras.object_utils import world_to_camera_view
from PIL import Image
import bpy

def survey(sc,cam,track,ns,mats,out,client):
    out.mkdir(parents=True,exist_ok=True)
    for ob in sc.objects:
        if ob.type=='MESH' and ob.name=='stable':ob.location=(0,0,0)
        if ob.type=='MESH' and ob.name=='ready':ob.location=(-2.3,-1.1,0)
    cam.location=(.35,12.3,7.7);track(cam,(0,.15,.32));cam.data.type='PERSP'
    sc.render.resolution_x=880;sc.render.resolution_y=500
    sc.cycles.samples=72;sc.cycles.adaptive_threshold=.025;sc.cycles.seed=162
    holes={(-3,3),(2,3)}
    perimeter={(x,y) for x in range(-9,9) for y in range(-5,4) if x in (-9,8) or y in (-5,3)}
    jar_sha=hashlib.sha1(Path(client).read_bytes()).hexdigest()
    assert jar_sha=='c51ee711a01fe08367403248f57ab6be85b372ac'
    material_id='minecraft:light_gray_concrete';texture_path='assets/minecraft/textures/block/light_gray_concrete.png'
    with zipfile.ZipFile(client) as z:tex=z.read(texture_path)
    raw=Image.open(io.BytesIO(tex)).convert('RGBA')
    tile=bpy.data.images.new('Actual Minecraft light gray concrete',16,16,alpha=True)
    def srgb(n):
        n/=255
        return n/12.92 if n<=.04045 else ((n+.055)/1.055)**2.4
    tile.pixels[:]=[v for y in range(15,-1,-1) for x in range(16) for v in (*[srgb(q) for q in raw.getpixel((x,y))[:3]],1.0)]
    tile.pack()
    wallmat=bpy.data.materials.new('Light gray concrete, verified seal');wallmat.use_nodes=True
    n=wallmat.node_tree.nodes;t=n.new('ShaderNodeTexImage');t.image=tile;t.interpolation='Closest';wallmat.node_tree.links.new(t.outputs[0],n['Principled BSDF'].inputs['Base Color']);n['Principled BSDF'].inputs['Roughness'].default_value=.86
    structure=[]
    def block(x,y,z=.52,mat=None):
        bpy.ops.mesh.primitive_cube_add(size=1,location=(x+.5,y+.5,z))
        ob=bpy.context.object;ob.name=f'Concrete {x} {y} {z}';ob.scale=(1,1,1.04);ob.data.materials.append(mat or wallmat);return ob
    for x,y in sorted(perimeter):
        ob=block(x,y);bpy.ops.mesh.primitive_cube_add(size=1,location=(x+.5,y+.5,1.069))
        cap=bpy.context.object;cap.name=f'Snow cover {x} {y}';cap.scale=(1,1,.055);cap.data.materials.append(mats[0]);structure.append((x,y,ob,cap))
    landmarks=[]
    for x,y,name in [(-9,3,'west-corner'),(8,3,'east-corner'),(-9,-5,'west-rear'),(8,-5,'east-rear')]:
        block(x,y,1.56);block(x,y,2.60)
        bpy.ops.mesh.primitive_cube_add(size=1,location=(x+.5,y+.5,3.15))
        top=bpy.context.object;top.scale=(1.06,1.06,.14);top.data.materials.append(mats[0])
        landmarks.append({'id':name,'world':[x+.5,y+.5,3.15]})
    facts={}
    for state in ('leaking','sealed'):
        for x,y,obj,cap in structure:
            hidden=state=='leaking' and (x,y) in holes
            obj.hide_render=cap.hide_render=hidden;obj.hide_set(hidden);cap.hide_set(hidden)
        ns['lights'](state=='leaking')
        bg=sc.world.node_tree.nodes.get('Background')
        bg.inputs[0].default_value=(.10,.17,.30,1) if state=='leaking' else (.48,.64,.81,1)
        bg.inputs[1].default_value=.52 if state=='leaking' else .72
        facts[state]={'seal_material':material_id,'source_texture_sha256':hashlib.sha256(tex).hexdigest(),'wall_cells':len(perimeter),'omitted_cells':[list(x) for x in sorted(holes)] if state=='leaking' else [],'world_started':False,'world_generator':'Independent actual geometry with accepted white-listed concrete, not live ecology simulation','views':{}}
        for mode,lens in [('held',31.0),('raised',18.0)]:
            cam.data.lens=lens
            bpy.context.view_layer.update();deps=bpy.context.evaluated_depsgraph_get()
            def projection(point):
                v=world_to_camera_view(sc,cam,Vector(point))
                return [round(v.x*440,3),round((1-v.y)*250,3)]
            def visible(p):
                pos=Vector(p);vec=pos-cam.location
                hit,*_=sc.ray_cast(deps,cam.location,vec.normalized(),distance=max(.01,vec.length-.07))
                if hit:return False
                a,b=projection(p);return 3<a<437 and 3<b<247
            contours=[]
            for rad in (2.0,4.7,7.6):
                points=[]
                for j in range(240):
                    t=2*math.pi*j/240;cs=math.cos(t);sn=math.sin(t)
                    points.append((rad*math.copysign(abs(cs)**.48,cs),min(rad*.43,3.1)*math.copysign(abs(sn)**.48,sn),.065))
                seg=[]
                for j,a in enumerate(points):
                    b=points[(j+1)%len(points)];mid=tuple((x+y)/2 for x,y in zip(a,b))
                    if j%10 not in (8,9) and visible(a) and visible(b) and visible(mid):seg.append([projection(a),projection(b)])
                contours.append(seg)
            gaps=[]
            if state=='leaking':
                for x,y in sorted(holes):
                    corners=[(x+.10,y+1.08,.16),(x+.90,y+1.08,.16),(x+.90,y+1.08,.93),(x+.10,y+1.08,.93)]
                    assert all(visible(p) for p in corners),[(projection(p),visible(p)) for p in corners]
                    gaps.append({'cell':[x,y],'plane_y':y+1.08,'world_corners':corners,'corners':[projection(p) for p in corners]})
            marks=[{**m,'image':projection(m['world'])} for m in landmarks]
            for m in marks:m['in_frame']=all(8<v<extent-8 for v,extent in zip(m['image'],[440,250]))
            facts[state]['views'][mode]={'camera_location':list(cam.location),'camera_rotation':list(cam.rotation_euler),'lens':lens,'canvas':[440,250],'core':[0,0,0],'gaps':gaps,'frontiers':contours,'raycast_frontier_segments':[len(x) for x in contours],'landmarks':marks}
            sc.render.filepath=str(out/(f'survey-{state}-'+('world.png' if mode=='held' else 'raised-world.png')));bpy.ops.render.render(write_still=True)
        held=facts[state]['views']['held'];raised=facts[state]['views']['raised']
        facts[state]['new_landmarks']=[x['id'] for x in raised['landmarks'] if x['in_frame'] and not next(y for y in held['landmarks'] if y['id']==x['id'])['in_frame']]
        assert facts[state]['new_landmarks'],'wide lens must newly expose real perimeter landmarks'
    (out/'survey-world.json').write_text(json.dumps(facts,indent=2)+'\n')

"""Export the same-camera world, actual missing wall cells, and projected frontiers.

Called by field_scene.py after terrain/props exist, in Blender. An illustrated
test arrangement, not an automatically generated ecological simulation.
"""
import math,json
from pathlib import Path
from mathutils import Vector
from bpy_extras.object_utils import world_to_camera_view
import bpy

def survey(sc,cam,track,ns,mats,out):
    out.mkdir(parents=True,exist_ok=True)
    # The core is the origin of all three rings. Keep the adjacent altar
    # separate, and face the two apertures from a single frozen camera.
    for ob in sc.objects:
        if ob.type=='MESH' and ob.name=='stable':ob.location=(0,0,0)
        if ob.type=='MESH' and ob.name=='ready':ob.location=(-2.3,-1.1,0)
    cam.location=(.35,12.3,7.7);track(cam,(0,.15,.32));cam.data.type='PERSP';cam.data.lens=31
    sc.render.resolution_x=880;sc.render.resolution_y=500
    sc.cycles.samples=44;sc.cycles.adaptive_threshold=.035;sc.cycles.seed=162
    holes={(-3,3),(2,3)};perimeter={(x,y) for x in range(-5,5) for y in range(-3,4) if x in (-5,4) or y in (-3,3)}
    structure=[]
    def block(x,y):
        bpy.ops.mesh.primitive_cube_add(size=1,location=(x+.5,y+.5,.52));ob=bpy.context.object;ob.name=f'Study wall {x} {y}';ob.scale=(1,1,1.04);ob.data.materials.append(mats[1])
        bpy.ops.mesh.primitive_cube_add(size=1,location=(x+.5,y+.5,1.069));cap=bpy.context.object;cap.name=f'Snow cover {x} {y}';cap.scale=(1,1,.055);cap.data.materials.append(mats[0])
        structure.append((x,y,ob,cap))
    for x,y in sorted(perimeter):block(x,y)
    facts={}
    for state in ('leaking','sealed'):
        for x,y,obj,cap in structure:
            hide=state=='leaking' and (x,y) in holes
            obj.hide_render=cap.hide_render=hide;obj.hide_set(hide);cap.hide_set(hide)
        ns['lights'](state=='leaking')
        bg=sc.world.node_tree.nodes.get('Background')
        bg.inputs[0].default_value=(.10,.17,.30,1) if state=='leaking' else (.48,.64,.81,1)
        bg.inputs[1].default_value=.52 if state=='leaking' else .72
        bpy.context.view_layer.update();deps=bpy.context.evaluated_depsgraph_get()
        def projection(point):
            v=world_to_camera_view(sc,cam,Vector(point));return [round(v.x*440,3),round((1-v.y)*250,3)]
        def visible(p):
            pos=Vector(p);vec=pos-cam.location
            hit,location,*_=sc.ray_cast(deps,cam.location,vec.normalized(),distance=max(.01,vec.length-.05))
            if hit:return False
            a,b=projection(p);return 3<a<437 and 3<b<247
        # Short, world-coordinate segments; occlusion suppresses hidden ground
        # fragments. Three rounded-rectangle fronts share the core origin.
        rings=[]
        for radius in (1.10,2.05,2.8):
            points=[]
            for j in range(192):
                t=2*math.pi*j/192;cs=math.cos(t);sn=math.sin(t)
                p=(radius*math.copysign(abs(cs)**.48,cs),radius*math.copysign(abs(sn)**.48,sn),.065)
                points.append(p)
            seg=[]
            for j,a in enumerate(points):
                b=points[(j+1)%len(points)];mid=tuple((x+y)/2 for x,y in zip(a,b))
                if j%8 not in (6,7) and visible(a) and visible(b) and visible(mid):
                    seg.append([projection(a),projection(b)])
            rings.append(seg)
        gaps=[]
        if state=='leaking':
            for x,y in sorted(holes):
                # One visible wall plane. Each short corner marks the missing
                # actual cell's jamb, never a full voxel outline.
                corners=[(x+.10,y+1.08,.16),(x+1-.10,y+1.08,.16),(x+1-.10,y+1.08,.93),(x+.10,y+1.08,.93)]
                print('gap corners',x,y,[(projection(p),visible(p)) for p in corners],flush=True)
                assert all(visible(p) for p in corners)
                gaps.append({'cell':[x,y],'plane_y':y+1.08,'world_corners':corners,'corners':[projection(p) for p in corners]})
        facts[state]={'camera_location':list(cam.location),'camera_rotation':list(cam.rotation_euler),'lens':cam.data.lens,'canvas':[440,250],'core':[0,0,0],'illustrative_frontier_radii':[1.10,2.05,2.8],
            'wall_cells':len(perimeter),'omitted_cells':[x['cell'] for x in gaps],'gaps':gaps,'frontiers':rings,'raycast_frontier_segments':[len(x) for x in rings],
            'world_started':False,'world_generator':'Blender scene with actual omitted wall geometry, static illustration'}
        sc.render.filepath=str(out/f'survey-{state}-world.png');bpy.ops.render.render(write_still=True)
    (out/'survey-world.json').write_text(json.dumps(facts,indent=2)+'\n')

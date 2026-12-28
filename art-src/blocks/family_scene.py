"""All five existing structures and all eight frost structures together at one scale."""
import argparse,runpy,sys,json,math
from pathlib import Path
import bpy
from mathutils import Vector
p=argparse.ArgumentParser();p.add_argument('--root',type=Path,required=True);p.add_argument('--out',type=Path,required=True);p.add_argument('--quick',action='store_true')
a=p.parse_args(sys.argv[sys.argv.index('--')+1:]);root=a.root.resolve();out=a.out.resolve();out.mkdir(parents=True,exist_ok=True)
sys.argv=['blender','--','--repo',str(root),'--out',str(out),'--only','load-only','--threads','3']+(['--quick'] if a.quick else [])
n=runpy.run_path(str(root/'art-src/blocks/render_blender.py'));sc=n['sc'];mesh=n['mesh'];cam=n['cam'];track=n['track'];assets=root/'src/main/resources/assets/convert_table'
rows=[
    [('black_gold','Black Gold'),('end','End'),('sculk','Sculk'),('crystal_table','Crystal'),('catalyst_pedestal','Catalyst')],
    [('frost/limen_buvega/ready','Limen Buvega'),('frost/origo_bjorda/stable','Origo Bjorda'),('frost/litura_andasa/0','Litura Andasa'),('frost/arcanum_valama/open','Arcanum Valama')],
    [('frost/lux_liosa/on','Lux Liosa'),('frost/recessus_flota/frozen','Recessus Flota'),('frost/vallum_herma/active','Vallum Herma'),('frost/venatus_vidima/working','Venatus Vidima')]
]
sys.path.insert(0,str(root/'art-src/blocks'));from legacy_pose import animated
data=[];legacy=[]
for j,row in enumerate(rows):
 for i,(path,name) in enumerate(row):
    pos=((i-(len(row)-1)/2)*2.03,(j-1)*2.1,0);model=assets/'models/block'/(path+'.json')
    if path=='frost/venatus_vidima/working':model=root/'docs/frost-v05/reviews/art-assets/evidence/vene-sample-display/working.json'
    obj=mesh(model,assets);obj.location=pos
    data.append({'model':path,'caption':name,'xyz':pos,'scale':list(obj.scale)})
    if path in ('black_gold','end','sculk'):legacy.append(animated(assets,path,n['material'],pos,0.0))
bpy.ops.mesh.primitive_plane_add(size=40,location=(0,0,-.035));ground=bpy.context.object;ground.name='Shared slate floor';m=bpy.data.materials.new('Matte slate');m.diffuse_color=(.20,.22,.23,1);ground.data.materials.append(m)
sc.render.resolution_x=1450 if not a.quick else 725;sc.render.resolution_y=950 if not a.quick else 475;sc.render.film_transparent=False
sc.cycles.samples=64 if not a.quick else 12;sc.cycles.adaptive_threshold=.03
cam.location=(1.5,11,15);track(cam,(0,0,.22));cam.data.type='ORTHO';cam.data.ortho_scale=12.1
for key in ('day','night'):
 n['lights'](key=='night');sc.render.filepath=str(out/f'family-{key}.png');bpy.ops.render.render(write_still=True)
(out/'family-scene.json').write_text(json.dumps({'rows':data,'camera_location':list(cam.location),'ortho_scale':cam.data.ortho_scale,'light_and_camera_shared_within_each_frame':True,'actual_models':13,'legacy_animated_parts':legacy,'no_scale_adjustment':all(x['scale']==[1,1,1] for x in data)},indent=2)+'\n')

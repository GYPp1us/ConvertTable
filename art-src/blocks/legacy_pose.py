"""Read the frozen legacy BlockEntity mesh/track data for the actual family portrait."""
from pathlib import Path
import json,math,hashlib
import bpy

def sample(group,t):
    keys=group['keyframes'];t=t%group['duration']
    for (a,x),(b,y) in zip(keys,keys[1:]):
        if a<=t<=b:return x+(y-x)*(t-a)/(b-a)
    return keys[-1][1]
def animated(asset,variant,material,position,t=0.0):
    path=asset/'conversion_table'/(variant+'.json');d=json.loads(path.read_text())
    assert d['format']==2
    mats={};verts=[];faces=[];uvs=[];indices=[];slots=[]
    for group in d['groups']:
        value=sample(group,t);angle=math.radians(value);cs=math.cos(angle);sn=math.sin(angle);px,py,pz=group['pivot']
        for q in group['quads']:
            ref=q['texture'];em=q['light_emission'];key=(ref,em)
            if key not in mats:
                m=material(ref,asset)
                if em:
                    m=m.copy();m.name='Animated '+ref+f' light {em}'
                    bs=m.node_tree.nodes.get('Principled BSDF');base=bs.inputs['Base Color']
                    source=base.links[0].from_socket if base.links else None
                    if source:m.node_tree.links.new(source,bs.inputs['Emission Color'])
                    bs.inputs['Emission Strength'].default_value=1.4*em/15
                mats[key]=len(slots);slots.append(m)
            indices.append(mats[key]);n=len(verts)
            for x,y,z in q['vertices']:
                if group['kind']=='rotation':
                    a,b=x-px,z-pz;x=px+cs*a+sn*b;z=pz-sn*a+cs*b
                elif group['kind']=='position':y+=value
                else:raise ValueError(group['kind'])
                verts.append(((x-8)/16,(8-z)/16,y/16))
            faces.append((n,n+1,n+2,n+3));uvs.extend((u,1-v) for u,v in q['uv'])
    me=bpy.data.meshes.new('Frozen legacy moving groups '+variant);me.from_pydata(verts,[],faces);me.update()
    uv=me.uv_layers.new(name='Original quad UV')
    for i,v in enumerate(uvs):uv.data[i].uv=v
    for m in slots:me.materials.append(m)
    for poly,idx in zip(me.polygons,indices):poly.material_index=idx
    ob=bpy.data.objects.new('Animated '+variant,me);ob.location=position;bpy.context.collection.objects.link(ob)
    return {'variant':variant,'source_sha256':hashlib.sha256(path.read_bytes()).hexdigest(),'quads':len(faces),'groups':len(d['groups']),'time_seconds':t,'one_to_one_java_group_positions':True}

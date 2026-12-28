"""Read the local official item's model and actual texture; never ship original game art.

Generated item layers retain their native alpha. Solid/cutout cuboid items are
projected by the same 16px inventory study renderer as the custom assets.
"""
from pathlib import Path
import io,json,tempfile
from PIL import Image
import sys
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'blocks'))
from inventory_study import sprite

def render(z,name):
    root='assets/minecraft/'
    def read(path):
        return json.loads(z.read(root+path))
    def load(ref,seen=None):
        path=ref.split(':')[-1];seen=seen or set()
        if path in seen:raise ValueError('cyclic vanilla model '+path)
        f=root+'models/'+path+'.json'
        if f not in z.NameToInfo:return {}
        raw=json.loads(z.read(f));up=load(raw['parent'],seen|{path}) if 'parent' in raw else {}
        return {**up,**raw,'textures':{**up.get('textures',{}),**raw.get('textures',{})},'display':{**up.get('display',{}),**raw.get('display',{})}}
    model=None
    path=root+'items/'+name+'.json'
    if path in z.NameToInfo:
        definition=json.loads(z.read(path))['model']
        if definition.get('type')=='minecraft:model':model=load(definition['model'])
    if model:
        textures=model.get('textures',{})
        def resolve(ref):
            pathset=set()
            while True:
                if isinstance(ref,dict):ref=ref['sprite'];continue
                if not ref.startswith('#'):break
                if ref in pathset:raise ValueError('cyclic texture')
                pathset.add(ref);ref=textures[ref[1:]]
            return ref.split(':')[-1]
        if model.get('elements'):
            with tempfile.TemporaryDirectory(prefix='frost-vanilla-icon-') as tmp:
                t=Path(tmp);seen=set()
                for e in model['elements']:
                    for f,fd in e['faces'].items():
                        target=resolve(fd['texture']);fd['texture']='minecraft:'+target
                        if target not in seen:
                            p=t/'textures'/(target+'.png');p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(z.read(root+'textures/'+target+'.png'));seen.add(target)
                        if 'uv' not in fd:
                            x,y,zz=e['from'];X,Y,Z=e['to']
                            fd['uv']={'down':[x,16-Z,X,16-zz],'up':[x,zz,X,Z],'north':[16-X,16-Y,16-x,16-y],
                                      'south':[x,16-Y,X,16-y],'west':[zz,16-Y,Z,16-y],'east':[16-Z,16-Y,16-zz,16-y]}[f]
                m=t/'model.json';m.write_text(json.dumps(model))
                gui=model.get('display',{}).get('gui') or read('models/block/block.json')['display']['gui']
                return sprite(m,t,gui)
        if 'layer0' in textures:
            ref=root+'textures/'+resolve(textures['layer0'])+'.png'
            if ref in z.NameToInfo:return Image.open(io.BytesIO(z.read(ref))).convert('RGBA').crop((0,0,16,16))
    for folder in ('item','block'):
        f=root+'textures/'+folder+'/'+name+'.png'
        if f in z.NameToInfo:return Image.open(io.BytesIO(z.read(f))).convert('RGBA').crop((0,0,16,16))
    raise ValueError('no original vanilla item texture/model '+name)
